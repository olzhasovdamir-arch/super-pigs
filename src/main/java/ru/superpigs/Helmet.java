package ru.superpigs;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.item.ItemStack;

/** Уровни шлемов. Защиту даёт сама ваниль, остальное добавляет мод. */
public enum Helmet {
    LEATHER("leather_helmet", "кожаный", 1, "leather"),
    GOLDEN("golden_helmet", "золотой", 2, "gold"),
    COPPER("copper_helmet", "медный", 2, "copper"),
    CHAINMAIL("chainmail_helmet", "кольчужный", 2, "chainmail"),
    IRON("iron_helmet", "железный", 3, "iron"),
    TURTLE("turtle_helmet", "черепаший", 3, "turtle_scute"),
    DIAMOND("diamond_helmet", "алмазный", 4, "diamond"),
    NETHERITE("netherite_helmet", "незеритовый", 5, "netherite");

    private final String item;
    public final String title;
    public final int tier;
    public final String texture;

    Helmet(String item, String title, int tier, String texture) {
        this.item = "item.minecraft." + item;
        this.title = title;
        this.tier = tier;
        this.texture = texture;
    }

    public static Helmet of(ItemStack stack) {
        if (stack.isEmpty()) return null;
        String id = stack.getItem().getDescriptionId();
        for (Helmet helmet : values()) {
            if (helmet.item.equals(id)) return helmet;
        }
        return null;
    }

    public static Helmet on(Pig pig) {
        return of(pig.getItemBySlot(EquipmentSlot.HEAD));
    }

    public static int tier(Pig pig) {
        Helmet helmet = on(pig);
        return helmet == null ? 0 : helmet.tier;
    }
}
