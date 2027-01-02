package ru.superpigs;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Бой верхом и помощь против боссов. */
public final class Battle {
    private static final Map<UUID, Vec3> LAST_POSITION = new HashMap<>();
    private static final Map<UUID, Long> NEXT_RAM = new HashMap<>();
    private static final Map<UUID, Long> NEXT_STRIKE = new HashMap<>();

    private Battle() {}

    public static void reset() {
        LAST_POSITION.clear();
        NEXT_RAM.clear();
        NEXT_STRIKE.clear();
    }

    public static boolean isBoss(Mob mob) {
        String id = mob.getType().getDescriptionId();
        return id.equals("entity.minecraft.ender_dragon") || id.equals("entity.minecraft.wither");
    }

    /** Раз в 5 тиков: если хозяин скачет на свинье, она сбивает врагов на пути. */
    public static void ride(ServerLevel level, Pig pig, ServerPlayer owner) {
        Vec3 now = pig.position();
        Vec3 before = LAST_POSITION.put(pig.getUUID(), now);
        if (pig.getFirstPassenger() != owner || before == null || now.distanceToSqr(before) < 0.25) return;
        long time = level.getGameTime();
        if (time < NEXT_RAM.getOrDefault(pig.getUUID(), 0L)) return;

        Vec3 direction = now.subtract(before).multiply(1.0, 0.0, 1.0).normalize();
        List<Mob> hit = level.getEntitiesOfClass(Mob.class, pig.getBoundingBox().inflate(1.4),
                mob -> mob.isAlive() && !(mob instanceof Pig) && (mob instanceof Enemy || mob.getTarget() == owner));
        for (Mob mob : hit) {
            if (mob.hurtServer(level, pig.damageSources().mobAttack(pig), CompanionAI.damage(pig, 6.0F))) {
                mob.push(direction.x * 1.3, 0.4, direction.z * 1.3);
            }
        }
        if (!hit.isEmpty()) {
            NEXT_RAM.put(pig.getUUID(), time + 15);
            pig.playAmbientSound();
        }
    }

    /** Раз в секунду: у дракона и иссушителя свинья поддерживает хозяина и бьёт визгом издалека. */
    public static void bosses(MinecraftServer server, ServerLevel level, Pig pig, ServerPlayer owner) {
        if (PigTraits.has(pig, PigTraits.WAITING) || pig.distanceTo(owner) > 32.0) return;
        List<Mob> bosses = level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(64.0),
                mob -> mob.isAlive() && isBoss(mob));
        if (bosses.isEmpty()) return;
        Mob boss = bosses.get(0);
        int friendship = Friendship.level(pig);
        String what = boss.getType().getDescriptionId().endsWith("wither") ? "wither" : "dragon";
        if (!PigTraits.has(pig, "sp_mem_" + what)) {
            Attachments.say(pig, "Ого, какой большой. Ничего, вдвоём справимся!");
            Friendship.remember(pig, owner, what, 100);
        }

        if (friendship >= 3) effect(server, level, owner, "resistance");
        if (friendship >= 4) {
            // Регенерацию обновляем раз в 3 секунды: частое обновление лечит заметно быстрее.
            if (level.getGameTime() % 60 < 20) effect(server, level, owner, "regeneration");
            effect(server, level, owner, "slow_falling");
        }

        long time = level.getGameTime();
        if (friendship < 2 || time < NEXT_STRIKE.getOrDefault(pig.getUUID(), 0L) || pig.distanceTo(boss) > 48.0) return;
        NEXT_STRIKE.put(pig.getUUID(), time + 100);
        // Дракон принимает урон только от игроков, поэтому удар засчитывается хозяину.
        float power = CompanionAI.damage(pig, 4.0F + friendship) * (friendship >= 5 ? 2 : 1);
        if (!boss.hurtServer(level, pig.damageSources().playerAttack(owner), power)) return;
        if (pig.onGround() && !pig.isVehicle()) pig.setDeltaMovement(0.0, 0.6, 0.0);
        Vec3 from = pig.position().add(0.0, 0.8, 0.0);
        Vec3 path = boss.position().add(0.0, boss.getBbHeight() * 0.5, 0.0).subtract(from);
        for (int i = 1; i <= 10; i++) {
            Vec3 point = from.add(path.scale(i / 10.0));
            Vanilla.run(server, level, String.format(Locale.ROOT,
                    "particle minecraft:crit %.2f %.2f %.2f 0.2 0.2 0.2 0.1 6 force", point.x, point.y, point.z));
        }
        pig.playAmbientSound();
    }

    private static void effect(MinecraftServer server, ServerLevel level, ServerPlayer owner, String effect) {
        Vanilla.run(server, level, "effect give " + owner.getUUID() + " minecraft:" + effect + " 3 0 true");
    }
}
