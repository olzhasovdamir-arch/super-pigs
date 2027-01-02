package ru.superpigs.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.world.entity.LivingEntity;

/** Живая 3D-модель свиньи в окне. */
final class Portrait {
    private Portrait() {}

    static void draw(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, LivingEntity pig) {
        // Последние числа: масштаб и смещение по высоте.
        EntityPortraitWidget.extractEntityInInventoryFollowsMouse(graphics, x0, y0, x1, y1, 42.0F, 0.0625F, pig);
    }
}
