package ru.superpigs.client;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * Живая 3D-модель свиньи. В 26.4 ванильный метод переехал, и его точная сигнатура не проверена,
 * поэтому он ищется во время игры. Если не найден, рисуется плоская мордочка, а причина идёт в лог.
 */
final class Portrait {
    private static final Logger LOG = LoggerFactory.getLogger("superpigs");
    private static final String METHOD = "extractEntityInInventoryFollowsMouse";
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

    /** Обходит классы интерфейса в самом jar игры: неважно, в каком пакете лежит метод. */
    private static void search() {
        searched = true;
        Path gui = FabricLoader.getInstance().getModContainer("minecraft")
                .flatMap(game -> game.findPath("net/minecraft/client/gui"))
                .orElse(null);
        if (gui == null) {
            LOG.warn("Super Pigs: не нашёл классы интерфейса в jar игры");
            return;
        }
        try (Stream<Path> files = Files.walk(gui)) {
            files.forEach(file -> inspect(gui.relativize(file).toString()));
        } catch (IOException e) {
            LOG.warn("Super Pigs: не удалось прочитать jar игры", e);
        }
        if (method == null) LOG.warn("Super Pigs: метод портрета не найден, показываю плоскую мордочку");
        else LOG.info("Super Pigs: портрет рисует {}", method);
    }

    private static void inspect(String file) {
        boolean portrait = file.contains("Portrait");
        if (!file.endsWith(".class") || !(portrait || file.contains("InventoryScreen"))) return;
        String name = "net.minecraft.client.gui."
                + file.substring(0, file.length() - ".class".length()).replace('/', '.').replace('\\', '.');
        try {
            Class<?> type = Class.forName(name, false, Portrait.class.getClassLoader());
            for (Method candidate : type.getDeclaredMethods()) {
                // Полный список в лог: если что-то не сойдётся, по нему видно настоящую сигнатуру.
                if (portrait) LOG.info("Super Pigs: найден {}", candidate);
                if (method == null && Modifier.isStatic(candidate.getModifiers()) && fits(candidate)) {
                    candidate.setAccessible(true);
                    method = candidate;
                }
            }
        } catch (ClassNotFoundException | LinkageError e) {
            LOG.warn("Super Pigs: не удалось изучить {}", name, e);
        }
    }

    private static boolean fits(Method candidate) {
        if (candidate.getName().equals(METHOD)) return true;
        boolean graphics = false;
        boolean entity = false;
        for (Class<?> type : candidate.getParameterTypes()) {
            graphics |= type == GuiGraphicsExtractor.class;
            entity |= type == LivingEntity.class;
        }
        return graphics && entity;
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
