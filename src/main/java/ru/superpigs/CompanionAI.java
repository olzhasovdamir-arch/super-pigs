package ru.superpigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Следование, ожидание и бой. Вызывается раз в {@link #PERIOD} тиков на компаньона. */
public final class CompanionAI {
    public static final int PERIOD = 5;
    private static final Map<UUID, Long> NEXT_BITE = new HashMap<>();
    private static final Map<UUID, Long> NEXT_SPECIAL = new HashMap<>();
    private static final Map<UUID, Long> CHARGING_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> FLEE_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> NEXT_SHOUT = new HashMap<>();
    private static final Set<UUID> LAST_WAS_CHARGE = new HashSet<>();
    private static final Map<UUID, Pounce> POUNCES = new HashMap<>();
    private static final Map<UUID, Alarm> ALARMS = new HashMap<>();

    private record Pounce(Pig pig, LivingEntity target, long start) {}
    private record Alarm(Pig pig, LivingEntity attacker, long until) {}

    private CompanionAI() {}

    /** Сбросить при остановке сервера: game time другого мира начинается со своего значения. */
    public static void reset() {
        NEXT_BITE.clear();
        NEXT_SPECIAL.clear();
        CHARGING_UNTIL.clear();
        FLEE_UNTIL.clear();
        NEXT_SHOUT.clear();
        LAST_WAS_CHARGE.clear();
        POUNCES.clear();
        ALARMS.clear();
    }

    public static void tick(ServerLevel level, Pig pig, ServerPlayer owner) {
        // Если на свинье кто-то едет или она на поводке, управление принадлежит игроку.
        if (pig.isVehicle() || pig.isPassenger() || pig.isLeashed()) return;

        boolean waiting = PigTraits.has(pig, PigTraits.WAITING);
        boolean ownerHere = owner != null && owner.isAlive() && !owner.isSpectator() && owner.level() == level;

        LivingEntity enemy = alarmTarget(pig);
        if (enemy == null && ownerHere) enemy = findEnemy(level, pig, owner, waiting);
        if (enemy != null) {
            fight(level, pig, enemy);
            return;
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
                // Под драконом пустота: его достаёт только визг-удар.
                && !target.getType().getDescriptionId().equals("entity.minecraft.ender_dragon")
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

    /** Полный бросок: укус вблизи, на дистанции по очереди таран и прыжок сверху. */
    static void fight(ServerLevel level, Pig pig, LivingEntity enemy) {
        long now = level.getGameTime();
        UUID id = pig.getUUID();
        if (POUNCES.containsKey(id)) return;

        boolean creeper = enemy.getType().getDescriptionId().contains("creeper");
        Vec3 toward = enemy.position().subtract(pig.position()).multiply(1.0, 0.0, 1.0);
        double flat = toward.length();
        toward = toward.normalize();

        // От крипера после удара отбегаем.
        if (creeper && now < FLEE_UNTIL.getOrDefault(id, 0L)) {
            pig.getNavigation().moveTo(pig.getX() - toward.x * 8.0, pig.getY(), pig.getZ() - toward.z * 8.0, 1.6);
            return;
        }

        double distanceSqr = pig.distanceToSqr(enemy);
        double reach = 1.4 + enemy.getBbWidth() * 0.5;
        pig.getLookControl().setLookAt(enemy, 30.0F, 30.0F);
        pig.getNavigation().moveTo(enemy, 1.4);

        if (distanceSqr <= reach * reach) {
            if (now < NEXT_BITE.getOrDefault(id, 0L)) return;
            NEXT_BITE.put(id, now + 20);
            boolean charged = now < CHARGING_UNTIL.getOrDefault(id, 0L);
            if (enemy.hurtServer(level, pig.damageSources().mobAttack(pig), damage(pig, charged ? 7.0F : 5.0F))) {
                double force = charged ? 0.9 : 0.35;
                enemy.push(toward.x * force, 0.2, toward.z * force);
                if (creeper) FLEE_UNTIL.put(id, now + 30);
            }
            pig.playAmbientSound();
        } else if (distanceSqr > 9.0 && distanceSqr < 64.0 && pig.onGround()
                && now >= NEXT_SPECIAL.getOrDefault(id, 0L) && pig.hasLineOfSight(enemy)) {
            NEXT_SPECIAL.put(id, now + 80);
            if (!creeper && LAST_WAS_CHARGE.remove(id)) {
                pig.getNavigation().stop();
                pig.setDeltaMovement(toward.x * flat / 9.0, 0.8, toward.z * flat / 9.0);
                POUNCES.put(id, new Pounce(pig, enemy, now));
            } else {
                LAST_WAS_CHARGE.add(id);
                CHARGING_UNTIL.put(id, now + 20);
                pig.setDeltaMovement(toward.x * 0.9, 0.25, toward.z * 0.9);
            }
        }
    }

    static float damage(Pig pig, float base) {
        Long buff = PigTraits.number(pig, PigTraits.BUFF_UNTIL);
        double boost = buff != null && pig.level().getGameTime() < buff ? 1.5 : 1.0;
        return (float) ((base + Helmet.tier(pig) + Friendship.level(pig) - 1) * Config.damageMultiplier * boost);
    }

    public static boolean isPouncing(Pig pig) {
        return POUNCES.containsKey(pig.getUUID());
    }

    /** Каждый тик: ловим момент приземления после прыжка. */
    public static void tickPounces(MinecraftServer server) {
        POUNCES.values().removeIf(pounce -> {
            Pig pig = pounce.pig();
            if (pig.isRemoved() || !pig.isAlive() || PigTraits.has(pig, PigTraits.FAINTED)
                    || !(pig.level() instanceof ServerLevel level)) return true;
            long age = level.getGameTime() - pounce.start();
            if (age < 60 && (age < 6 || !pig.onGround())) return false;
            shockwave(server, level, pig, pounce.target());
            return true;
        });
    }

    private static void shockwave(MinecraftServer server, ServerLevel level, Pig pig, LivingEntity target) {
        int tier = Helmet.tier(pig);
        double radius = 2.5 + tier * 0.4;
        List<Mob> hit = level.getEntitiesOfClass(Mob.class, pig.getBoundingBox().inflate(radius), mob ->
                mob != pig && mob.isAlive() && !(mob instanceof Pig)
                        && (mob == target || mob.getTarget() instanceof Player
                        || (mob instanceof Enemy && !(mob instanceof NeutralMob))));
        for (Mob mob : hit) {
            Vec3 away = mob.position().subtract(pig.position()).multiply(1.0, 0.0, 1.0).normalize();
            if (mob.hurtServer(level, pig.damageSources().mobAttack(pig), damage(pig, 6.0F))) {
                mob.push(away.x * 0.9, 0.45, away.z * 0.9);
            }
        }
        String at = String.format(Locale.ROOT, "%.2f %.2f %.2f", pig.getX(), pig.getY() + 0.2, pig.getZ());
        Vanilla.run(server, level, "particle minecraft:explosion " + at);
        Vanilla.run(server, level, "playsound minecraft:entity.generic.big_fall neutral @a " + at + " 1 0.7");
    }

    /** Нападение на игрока замечают все свиньи поблизости, дружба не нужна. */
    public static void alarm(ServerPlayer player, LivingEntity attacker) {
        if (Config.defendRadius == 0 || attacker instanceof Player || attacker instanceof Pig
                || !(player.level() instanceof ServerLevel level)) return;
        long now = level.getGameTime();
        List<Pig> witnesses = level.getEntitiesOfClass(Pig.class,
                player.getBoundingBox().inflate(Config.defendRadius), pig -> pig.isAlive()
                        && !PigTraits.has(pig, PigTraits.FAINTED) && !PigTraits.has(pig, PigTraits.CARRIED)
                        && pig.distanceTo(player) <= Config.defendRadius
                        && (pig.hasLineOfSight(player) || pig.hasLineOfSight(attacker)));
        for (Pig pig : witnesses) ALARMS.put(pig.getUUID(), new Alarm(pig, attacker, now + 400));
        if (!witnesses.isEmpty() && now >= NEXT_SHOUT.getOrDefault(player.getUUID(), 0L)) {
            NEXT_SHOUT.put(player.getUUID(), now + 300);
            Pig speaker = witnesses.get(player.getRandom().nextInt(witnesses.size()));
            Attachments.say(speaker, Phrases.pick(Phrases.BATTLE));
            speaker.playAmbientSound();
        }
    }

    private static LivingEntity alarmTarget(Pig pig) {
        Alarm alarm = ALARMS.get(pig.getUUID());
        if (alarm == null) return null;
        LivingEntity target = alarm.attacker();
        if (alarm.pig() != pig || !target.isAlive() || target.isRemoved() || target.level() != pig.level()
                || pig.level().getGameTime() > alarm.until() || pig.distanceToSqr(target) > 32.0 * 32.0) {
            ALARMS.remove(pig.getUUID());
            return null;
        }
        return target;
    }

    /** Свиньи без хозяина участвуют только в тревоге; компаньонов ведёт {@link #tick}. */
    public static void tickAlarmed(CompanionData data) {
        for (Alarm alarm : List.copyOf(ALARMS.values())) {
            Pig pig = alarm.pig();
            if (pig.isRemoved() || !pig.isAlive()) {
                ALARMS.remove(pig.getUUID());
                continue;
            }
            if (data.ownerOf(pig.getUUID()) != null || pig.isVehicle() || pig.isPassenger() || pig.isLeashed()
                    || PigTraits.has(pig, PigTraits.FAINTED) || !(pig.level() instanceof ServerLevel level)) continue;
            LivingEntity target = alarmTarget(pig);
            if (target != null) fight(level, pig, target);
        }
    }
}
