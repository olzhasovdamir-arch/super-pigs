package ru.superpigs;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.pig.Pig;

/**
 * Дружба копится от времени вместе, боёв и угощений. До максимума около 1500 очков:
 * это 10-20 часов игры рядом со свиньёй. Всё хранится метками на самой свинье.
 */
public final class Friendship {
    private static final int[] NEED = {0, 90, 300, 750, 1500};
    private static final String[] TITLES = {"Знакомые", "Приятели", "Друзья", "Боевые товарищи", "Не разлей вода"};
    private static final String[] UNLOCKS = {
            "рюкзак на 9 слотов и езда без удочки",
            "визг-удар по боссам и езда быстрее",
            "рюкзак на 18 слотов и защита хозяину у босса",
            "у босса ещё регенерация и плавное падение",
            "рюкзак на 27 слотов и двойной визг-удар"};
    private static final String XP = "sp_xp_";
    private static final String BOND = "sp_bond_";

    private Friendship() {}

    public static int xp(Pig pig) {
        Long value = PigTraits.number(pig, XP);
        return value == null ? 0 : value.intValue();
    }

    public static int level(Pig pig) {
        int xp = xp(pig);
        int level = 1;
        while (level < NEED.length && xp >= NEED[level]) level++;
        return level;
    }

    public static String describe(Pig pig) {
        int level = level(pig);
        String progress = level < NEED.length ? xp(pig) + "/" + NEED[level] : "максимум";
        return "Дружба: уровень " + level + " «" + TITLES[level - 1] + "», " + progress;
    }

    public static int bagRows(Pig pig) {
        int level = level(pig);
        return level >= 5 ? 3 : level >= 3 ? 2 : 1;
    }

    /** Тот же хозяин, вернувшийся к отпущенной свинье, сохраняет прогресс. */
    public static void bond(Pig pig, ServerPlayer owner) {
        String previous = PigTraits.value(pig, BOND);
        if (previous != null && !previous.equals(owner.getUUID().toString())) {
            PigTraits.clear(pig, XP);
            PigTraits.clear(pig, "sp_mem_");
        }
        PigTraits.set(pig, BOND, owner.getUUID());
    }

    public static void add(Pig pig, ServerPlayer owner, int points) {
        double scaled = points * Config.friendshipSpeed;
        int gain = (int) scaled;
        if (pig.getRandom().nextDouble() < scaled - gain) gain++;
        if (gain <= 0) return;
        int before = level(pig);
        PigTraits.set(pig, XP, Math.min(NEED[NEED.length - 1], xp(pig) + gain));
        int after = level(pig);
        if (after > before && owner != null) {
            owner.sendSystemMessage(Component.literal(PigTraits.name(pig) + ": " + describe(pig)
                    + ". Открыто: " + UNLOCKS[after - 1] + ".").withStyle(ChatFormatting.LIGHT_PURPLE));
            Attachments.say(pig, "Мы стали ближе!");
            pig.playAmbientSound();
        }
    }

    /** Первое общее воспоминание даёт очки и потом всплывает в разговорах. */
    public static void remember(Pig pig, ServerPlayer owner, String what, int points) {
        String tag = "sp_mem_" + what;
        if (PigTraits.has(pig, tag)) return;
        pig.addTag(tag);
        add(pig, owner, points);
    }
}
