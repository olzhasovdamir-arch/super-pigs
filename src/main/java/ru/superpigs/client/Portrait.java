package ru.superpigs.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Живая 3D-модель свиньи. В 26.4 ванильный метод переехал, и его точная сигнатура не проверена,
 * поэтому он ищется во время игры. Если не найден, рисуется плоская мордочка, а причина идёт в лог.
 */
final class Portrait {
    private static final Logger LOG = LoggerFactory.getLogger("superpigs");
    private static final String METHOD = "extractEntityInInventoryFollowsMouse";
    private static final String[] CLASSES = {
            "net.minecraft.client.gui.components.EntityPortraitWidget",
            "net.minecraft.client.gui.screens.inventory.EntityPortraitWidget",
            "net.minecraft.client.gui.components.inventory.EntityPortraitWidget",
            "net.minecraft.client.gui.screens.inventory.widget.EntityPortraitWidget",
            "net.minecraft.client.gui.EntityPortraitWidget",
            "net.minecraft.client.gui.screens.inventory.InventoryScreen"
    };
    private static Method method;
    private static boolean searched;

    private Portrait() {}

    static void draw(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, LivingEntity pig) {
        if (!searched) search();
        if (method != null) {
            try {
                method.invoke(null, arguments(graphics, x0, y0, x1, y1, pig));
                return;
            } catch (ReflectiveOperationException | IllegalArgumentException e) {
                LOG.error("Super Pigs: не удалось нарисовать 3D-модель через {}", method, e);
                method = null;
            }
        }
        flatFace(graphics, (x0 + x1) / 2, (y0 + y1) / 2);
    }

    private static void search() {
        searched = true;
        for (String name : CLASSES) {
            try {
                for (Method candidate : Class.forName(name).getMethods()) {
                    if (candidate.getName().equals(METHOD) && Modifier.isStatic(candidate.getModifiers())) {
                        method = candidate;
                        LOG.info("Super Pigs: портрет рисует {}", candidate);
                        return;
                    }
                }
            } catch (ClassNotFoundException ignored) {
                // пробуем следующее имя
            }
        }
        LOG.warn("Super Pigs: метод {} не найден, показываю плоскую мордочку", METHOD);
    }

    /** Заполняет параметры по типам: int это рамка и размер, float это смещение и мышь. */
    private static Object[] arguments(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1,
                                      LivingEntity pig) {
        int[] ints = {x0, y0, x1, y1, 42};
        float[] floats = {0.0625F, graphics.mouseX(), graphics.mouseY()};
        int nextInt = 0;
        int nextFloat = 0;
        Class<?>[] types = method.getParameterTypes();
        Object[] result = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            if (types[i] == int.class && nextInt < ints.length) result[i] = ints[nextInt++];
            else if (types[i] == float.class && nextFloat < floats.length) result[i] = floats[nextFloat++];
            else if (types[i].isInstance(graphics)) result[i] = graphics;
            else if (types[i].isInstance(pig)) result[i] = pig;
            else throw new IllegalArgumentException("Неизвестный параметр " + types[i]);
        }
        return result;
    }

    private static void flatFace(GuiGraphicsExtractor graphics, int cx, int cy) {
        graphics.fill(cx - 24, cy - 24, cx + 24, cy + 24, 0xFFF0A5A2);
        graphics.fill(cx - 24, cy - 6, cx - 18, cy + 0, 0xFFFFFFFF);
        graphics.fill(cx - 18, cy - 6, cx - 12, cy + 0, 0xFF000000);
        graphics.fill(cx + 12, cy - 6, cx + 18, cy + 0, 0xFF000000);
        graphics.fill(cx + 18, cy - 6, cx + 24, cy + 0, 0xFFFFFFFF);
        graphics.fill(cx - 12, cy + 0, cx + 12, cy + 18, 0xFFDB7F80);
        graphics.fill(cx - 9, cy + 6, cx - 3, cy + 12, 0xFF8F4B4E);
        graphics.fill(cx + 3, cy + 6, cx + 9, cy + 12, 0xFF8F4B4E);
    }
}
