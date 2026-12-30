package ru.superpigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Следование, ожидание и бой. Вызывается раз в {@link #PERIOD} тиков на компаньона. */
public final class CompanionAI {
    public static final int PERIOD = 5;
    private static final Map<UUID, Long> NEXT_BITE = new HashMap<>();
    private static final Map<UUID, Long> NEXT_CHARGE = new HashMap<>();

    private CompanionAI() {}

    /** Сбросить при остановке сервера: game time другого мира начинается со своего значения. */
    public static void reset() {
        NEXT_BITE.clear();
        NEXT_CHARGE.clear();
    }

    public static void tick(ServerLevel level, Pig pig, ServerPlayer owner) {
        // Если на свинье кто-то едет или она на поводке, управление принадлежит игроку.
        if (pig.isVehicle() || pig.isPassenger() || pig.isLeashed()) return;

        boolean waiting = PigTraits.has(pig, PigTraits.WAITING);
        boolean ownerHere = owner != null && owner.isAlive() && !owner.isSpectator() && owner.level() == level;

        if (ownerHere) {
            LivingEntity enemy = findEnemy(level, pig, owner, waiting);
            if (enemy != null) {
                fight(level, pig, enemy);
                return;
            }
        }

        if (waiting) {
            BlockPos post = PigTraits.position(pig, PigTraits.POST);
            if (post == null) return;
            if (pig.blockPosition().distSqr(post) > 4.0) {
                pig.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 1.0);
            } else {
                pig.getNavigation().stop();
            }
        } else if (ownerHere) {
            follow(level, pig, owner);
        }
    }

    private static void follow(ServerLevel level, Pig pig, ServerPlayer owner) {
        double distance = pig.distanceTo(owner);
        if (distance > 20.0) {
            teleportNear(level, pig, owner);
        } else if (distance > 5.0) {
            pig.getNavigation().moveTo(owner, 1.25);
        } else if (distance < 3.0) {
            pig.getNavigation().stop();
        }
    }

    /** Ищет твёрдый пол и свободное сухое место. Если его нет, свинья остаётся где была. */
    private static void teleportNear(ServerLevel level, Pig pig, ServerPlayer owner) {
        BlockPos center = owner.blockPosition();
        for (int attempt = 0; attempt < 16; attempt++) {
            int dx = pig.getRandom().nextInt(7) - 3;
            int dz = pig.getRandom().nextInt(7) - 3;
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;
            for (int dy = 1; dy >= -2; dy--) {
                BlockPos pos = center.offset(dx, dy, dz);
                BlockPos floor = pos.below();
                if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
                if (!level.getFluidState(pos).isEmpty() || !level.getFluidState(pos.above()).isEmpty()) continue;
                Vec3 target = new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
                if (!level.noCollision(pig, pig.getBoundingBox().move(target.subtract(pig.position())))) continue;
                pig.teleportTo(target.x, target.y, target.z);
                pig.getNavigation().stop();
                return;
            }
        }
    }

    private static boolean mayAttack(ServerPlayer owner, LivingEntity target) {
        return target != null && target.isAlive()
                && !(target instanceof Player) && !(target instanceof Pig)
                && !target.isAlliedTo(owner)
                && target.distanceToSqr(owner) < 24.0 * 24.0;
    }

    private static LivingEntity findEnemy(ServerLevel level, Pig pig, ServerPlayer owner, boolean waiting) {
        boolean combat = PigTraits.has(pig, PigTraits.COMBAT);
        double radius = waiting ? 8.0 : combat ? 16.0 : 12.0;
        List<LivingEntity> candidates = new ArrayList<>();

        // Защита: кто бил хозяина или саму свинью, включая нейтральных мобов.
        candidates.add(owner.getLastHurtByMob());
        candidates.add(pig.getLastHurtByMob());
        // «Помоги мне сражаться»: добиваем враждебную цель хозяина.
        if (combat && owner.getLastHurtMob() instanceof Enemy) candidates.add(owner.getLastHurtMob());

        candidates.addAll(level.getEntitiesOfClass(Mob.class, pig.getBoundingBox().inflate(radius), mob ->
                mob.getTarget() == owner || mob.getTarget() == pig
                        // Эндерменов и зомби-пиглинов первыми не трогаем.
                        || (!waiting && mob instanceof Enemy && !(mob instanceof NeutralMob))));

        return candidates.stream()
                .filter(target -> mayAttack(owner, target) && pig.distanceToSqr(target) < 24.0 * 24.0)
                .min(Comparator.comparingDouble(pig::distanceToSqr))
                .orElse(null);
    }

    private static void fight(ServerLevel level, Pig pig, LivingEntity enemy) {
        long now = level.getGameTime();
        double distanceSqr = pig.distanceToSqr(enemy);
        double reach = 1.4 + enemy.getBbWidth() * 0.5;
        Vec3 toward = enemy.position().subtract(pig.position()).multiply(1.0, 0.0, 1.0).normalize();

        pig.getLookControl().setLookAt(enemy, 30.0F, 30.0F);
        pig.getNavigation().moveTo(enemy, 1.4);

        if (distanceSqr <= reach * reach) {
            if (now < NEXT_BITE.getOrDefault(pig.getUUID(), 0L)) return;
            NEXT_BITE.put(pig.getUUID(), now + 20);
            boolean charged = now < NEXT_CHARGE.getOrDefault(pig.getUUID(), 0L) - 80;
            if (enemy.hurtServer(level, pig.damageSources().mobAttack(pig), charged ? 7.0F : 5.0F)) {
                double force = charged ? 0.9 : 0.35;
                enemy.push(toward.x * force, 0.2, toward.z * force);
            }
            pig.playAmbientSound();
        } else if (distanceSqr > 12.0 && distanceSqr < 49.0 && pig.onGround()
                && now >= NEXT_CHARGE.getOrDefault(pig.getUUID(), 0L) && pig.hasLineOfSight(enemy)) {
            NEXT_CHARGE.put(pig.getUUID(), now + 100);
            pig.setDeltaMovement(toward.x * 0.9, 0.25, toward.z * 0.9);
        }
    }
}
