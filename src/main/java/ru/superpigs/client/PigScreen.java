package ru.superpigs.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import ru.superpigs.OpenDialoguePayload;

import java.util.List;

/** Деревянное окно разговора по центру экрана. Всё рисуется прямоугольниками, без текстур. */
public final class PigScreen extends Screen {
    private static final int W = 300;
    private static final int H = 194;
    private static final int BUTTON_W = 137;
    private static final int BUTTON_H = 20;

    private static final int DARK = 0xFF3B2614;
    private static final int WOOD = 0xFF9C6B3C;
    private static final int SEAM = 0xFF7A5029;
    private static final int LIGHT = 0xFFB4844F;
    private static final int PINK = 0xFFF29BB2;
    private static final int PINK_HOVER = 0xFFFFC7D6;
    private static final int PINK_DARK = 0xFF7A2E45;
    private static final int PAPER = 0xFFF6E3C5;
    private static final int INK = 0xFF3B1420;

    private OpenDialoguePayload data;

    public PigScreen(OpenDialoguePayload data) {
        super(Component.literal(data.name()));
        this.data = data;
    }

    public int entityId() {
        return data.entityId();
    }

    public void update(OpenDialoguePayload payload) {
        this.data = payload;
    }

    /** Без этого одиночная игра встала бы на паузу и сервер не отвечал бы на кнопки. */
    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void tick() {
        Entity pig = pig();
        if (pig == null || !pig.isAlive() || minecraft.player == null || minecraft.player.distanceToSqr(pig) > 64.0) {
            onClose();
        }
    }

    private Entity pig() {
        return minecraft.level == null ? null : minecraft.level.getEntity(data.entityId());
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - H) / 2;
    }

    private int buttonX(int index) {
        return left() + 10 + (index % 2) * (BUTTON_W + 6);
    }

    private int buttonY(int index) {
        return top() + 122 + (index / 2) * (BUTTON_H + 3);
    }

    private boolean over(int index, double x, double y) {
        return x >= buttonX(index) && x < buttonX(index) + BUTTON_W
                && y >= buttonY(index) && y < buttonY(index) + BUTTON_H;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int x = left();
        int y = top();

        // Доски, швы и розовый кант.
        box(graphics, x, y, W, H, DARK, WOOD);
        for (int row = y + 24; row < y + H - 4; row += 24) {
            graphics.fill(x + 4, row, x + W - 4, row + 1, SEAM);
            graphics.fill(x + 4, row + 1, x + W - 4, row + 2, LIGHT);
        }
        box(graphics, x + 6, y + 5, W - 12, 16, PINK_DARK, PINK);

        graphics.text(font, data.name(), x + 12, y + 9, INK, false);
        graphics.text(font, data.personality(), x + W - 12 - font.width(data.personality()), y + 9, PINK_DARK, false);

        // Портрет.
        box(graphics, x + 10, y + 26, 82, 90, DARK, 0xFF5A3A22);
        if (pig() instanceof LivingEntity living) {
            Portrait.draw(graphics, x + 12, y + 28, x + 90, y + 114, living);
        }

        // Реплика.
        box(graphics, x + 98, y + 26, W - 108, 90, DARK, PAPER);
        List<FormattedCharSequence> lines = font.split(Component.literal(data.line()), W - 122);
        for (int i = 0; i < Math.min(lines.size(), 8); i++) {
            graphics.text(font, lines.get(i), x + 105, y + 32 + i * 10, INK, false);
        }

        for (int i = 0; i < data.options().size(); i++) {
            String label = data.options().get(i).label();
            boolean hover = over(i, graphics.mouseX(), graphics.mouseY());
            box(graphics, buttonX(i), buttonY(i), BUTTON_W, BUTTON_H, PINK_DARK, hover ? PINK_HOVER : PINK);
            graphics.text(font, label, buttonX(i) + (BUTTON_W - font.width(label)) / 2, buttonY(i) + 6, INK, false);
        }

        super.extractRenderState(graphics);
    }

    private static void box(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int border, int inside) {
        graphics.fill(x, y, x + w, y + h, border);
        graphics.fill(x + 2, y + 2, x + w - 2, y + h - 2, inside);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        for (int i = 0; i < data.options().size(); i++) {
            if (!over(i, event.x(), event.y()) || minecraft.player == null) continue;
            String command = data.options().get(i).command();
            // Сервер сам проверит права и расстояние.
            minecraft.player.connection.sendCommand("superpigs " + command);
            if (command.equals("carry")) onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }
}
