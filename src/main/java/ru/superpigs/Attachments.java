package ru.superpigs;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Облачка с репликами: ванильные text_display, которые сервер двигает за свиньёй.
 * Старые «блочные» шлемы из 0.4 удаляются здесь же, как неиспользуемые части.
 */
public final class Attachments {
    public static final String PART = "sp_part";
    private static final Logger LOG = LoggerFactory.getLogger(SuperPigs.MOD_ID);
    private static final int BUBBLE_TICKS = 100;

    private record Bubble(Pig pig, Entity display, long until) {}

    private static final Map<UUID, Bubble> BUBBLES = new HashMap<>();
    private static final Map<Pig, String> PENDING_TEXT = new LinkedHashMap<>();
    private static final List<Entity> SEEN = new ArrayList<>();
    private static long ticks;

    private Attachments() {}

    public static void reset() {
        BUBBLES.clear();
        PENDING_TEXT.clear();
        SEEN.clear();
    }

    /** Все загрузившиеся части, включая оставшиеся от прошлого запуска. */
    public static void seen(Entity part) {
        SEEN.add(part);
    }

    /** Команды нельзя надёжно выполнять посреди другой команды, поэтому всё делается в конце тика. */
    public static void say(Pig pig, String text) {
        PENDING_TEXT.put(pig, text);
    }

    public static void tick(MinecraftServer server) {
        ticks++;
        for (Map.Entry<Pig, String> entry : PENDING_TEXT.entrySet()) spawnBubble(server, entry.getKey(), entry.getValue());
        PENDING_TEXT.clear();

        BUBBLES.values().removeIf(bubble -> {
            boolean gone = bubble.pig().isRemoved() || bubble.display().isRemoved() || ticks >= bubble.until();
            if (gone) bubble.display().discard();
            else follow(bubble.display(), bubble.pig());
            return gone;
        });

        if (!SEEN.isEmpty()) {
            Set<Entity> used = new HashSet<>();
            BUBBLES.values().forEach(bubble -> used.add(bubble.display()));
            for (Entity part : SEEN) {
                if (!used.contains(part)) part.discard();
            }
            SEEN.clear();
        }
    }

    private static void follow(Entity part, Pig pig) {
        part.setYRot(pig.yBodyRot);
        part.teleportTo(pig.getX(), pig.getY(), pig.getZ());
    }

    private static void spawnBubble(MinecraftServer server, Pig pig, String text) {
        Bubble old = BUBBLES.remove(pig.getUUID());
        if (old != null) old.display().discard();
        if (pig.isRemoved() || !(pig.level() instanceof ServerLevel level)) return;
        String safe = text.replace("\\", "\\\\").replace("\"", "\\\"");
        Entity display = spawn(server, level, pig, "text_display", "text:\"" + safe
                + "\",billboard:\"center\",line_width:150," + transform(0, 1.65, 0, 1, 1, 1));
        if (display != null) BUBBLES.put(pig.getUUID(), new Bubble(pig, display, ticks + BUBBLE_TICKS));
    }

    private static String transform(double x, double y, double z, double sx, double sy, double sz) {
        return String.format(Locale.ROOT, "transformation:{left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f],"
                + "translation:[%.3ff,%.3ff,%.3ff],scale:[%.3ff,%.3ff,%.3ff]}", x, y, z, sx, sy, sz);
    }

    private static Entity spawn(MinecraftServer server, ServerLevel level, Pig pig, String type, String data) {
        String tag = "sp_id_" + UUID.randomUUID().toString().replace("-", "");
        String command = String.format(Locale.ROOT,
                "summon minecraft:%s %.3f %.3f %.3f {Tags:[\"%s\",\"%s\"],teleport_duration:2,%s}",
                type, pig.getX(), pig.getY(), pig.getZ(), PART, tag, data);
        Vanilla.run(server, level, command);
        // ENTITY_LOAD срабатывает прямо во время summon, поэтому новая сущность уже в списке.
        for (Entity entity : SEEN) {
            if (entity.entityTags().contains(tag)) return entity;
        }
        LOG.warn("Super Pigs: команда не создала сущность: {}", command);
        return null;
    }
}
