package ru.superpigs;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.pig.Pig;

import java.util.List;

/** Всё, что принадлежит самой свинье: здоровье, имя, характер и метки состояния. */
public final class PigTraits {
    public static final String INITIALIZED = "sp_initialized";
    public static final String WAITING = "sp_waiting";
    public static final String COMBAT = "sp_combat";
    public static final String FAINTED = "sp_fainted";
    public static final String CARRIED = "sp_carried";
    public static final String PERSONALITY = "sp_personality_";
    public static final String FACE = "sp_face_";
    /** Время окончания отдыха (game time). */
    public static final String REST_UNTIL = "sp_rest_";
    /** Позиция кровати. */
    public static final String BED = "sp_bed_";
    /** Место, где велено ждать. */
    public static final String POST = "sp_post_";
    /** Усиление от золотого яблока (game time). */
    public static final String BUFF_UNTIL = "sp_buff_";
    /** Когда дикая свинья без сознания придёт в себя. */
    public static final String WILD_UNTIL = "sp_wild_";
    public static final int FACE_VARIANTS = 8;

    private PigTraits() {}

    public static void initialize(Pig pig) {
        AttributeInstance health = pig.getAttribute(Attributes.MAX_HEALTH);
        if (health != null && health.getBaseValue() != maxHealth(pig)) health.setBaseValue(maxHealth(pig));
        if (pig.entityTags().contains(INITIALIZED)) return;

        pig.addTag(INITIALIZED);
        pig.setHealth(40.0F);
        if (!pig.hasCustomName()) pig.setCustomName(Component.literal(PigNames.randomName()));
        pig.addTag(PERSONALITY + PigPersonality.random().name());
        pig.addTag(FACE + pig.getRandom().nextInt(FACE_VARIANTS));
    }

    /** 40 HP, по 8 за уровень шлема и по 4 за уровень дружбы. */
    public static double maxHealth(Pig pig) {
        return 40.0 + Helmet.tier(pig) * 8.0 + (Friendship.level(pig) - 1) * 4.0;
    }

    public static boolean has(Pig pig, String tag) {
        return pig.entityTags().contains(tag);
    }

    public static String name(Pig pig) {
        return pig.getCustomName() == null ? "Поросёнок" : pig.getCustomName().getString();
    }

    public static PigPersonality personality(Pig pig) {
        String id = value(pig, PERSONALITY);
        return id == null ? PigPersonality.PHILOSOPHER : PigPersonality.byId(id);
    }

    public static String value(Pig pig, String prefix) {
        for (String tag : pig.entityTags()) {
            if (tag.startsWith(prefix)) return tag.substring(prefix.length());
        }
        return null;
    }

    public static Long number(Pig pig, String prefix) {
        String value = value(pig, prefix);
        if (value == null) return null;
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    public static BlockPos position(Pig pig, String prefix) {
        Long packed = number(pig, prefix);
        return packed == null ? null : BlockPos.of(packed);
    }

    public static void set(Pig pig, String prefix, Object value) {
        clear(pig, prefix);
        pig.addTag(prefix + value);
    }

    public static void clear(Pig pig, String prefix) {
        for (String tag : List.copyOf(pig.entityTags())) {
            if (tag.startsWith(prefix)) pig.removeTag(tag);
        }
    }
}
