package ru.superpigs.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import ru.superpigs.OpenDialoguePayload;

import java.util.List;

/** Окно разговора в стиле инвентаря: серая панель и обычные кнопки Minecraft. */
public final class PigScreen extends Screen {
    private static final int W = 276;
    private static final int BUTTON_W = 128;
    private static final int TEXT = 0xFF404040;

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
        rebuildWidgets();
    }

    private int height0() {
        return 122 + ((data.options().size() + 1) / 2) * 22 + 4;
    }

    private int left() {
        return (width - W) / 2;
    }

    private int top() {
        return (height - height0()) / 2;
    }

    @Override
    protected void init() {
        for (int i = 0; i < data.options().size(); i++) {
            OpenDialoguePayload.Option option = data.options().get(i);
            int x = left() + 7 + (i % 2) * (BUTTON_W + 6);
            int y = top() + 120 + (i / 2) * 22;
            addRenderableWidget(Button.builder(Component.literal(option.label()), button -> press(option.command()))
                    .bounds(x, y, BUTTON_W, 20).build());
        }
    }

    private void press(String command) {
        if (minecraft.player == null) return;
        // Сервер сам проверит права и расстояние.
        minecraft.player.connection.sendCommand("superpigs " + command);
        if (command.equals("carry") || command.equals("backpack")) onClose();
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

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        int x = left();
        int y = top();
        int h = height0();

        // Панель как в ванильном инвентаре: чёрный контур, светлый верх, тёмный низ.
        graphics.fill(x - 1, y - 1, x + W + 1, y + h + 1, 0xFF000000);
        graphics.fill(x, y, x + W, y + h, 0xFF555555);
        graphics.fill(x, y, x + W - 2, y + h - 2, 0xFFFFFFFF);
        graphics.fill(x + 2, y + 2, x + W - 2, y + h - 2, 0xFFC6C6C6);

        graphics.text(font, data.name(), x + 8, y + 7, TEXT, false);
        graphics.text(font, data.personality(), x + W - 8 - font.width(data.personality()), y + 7, TEXT, false);

        inset(graphics, x + 7, y + 20, 80, 94, 0xFF000000);
        if (pig() instanceof LivingEntity living) {
            Portrait.draw(graphics, x + 8, y + 21, x + 86, y + 113, living);
        }

        inset(graphics, x + 93, y + 20, W - 100, 94, 0xFF8B8B8B);
        List<FormattedCharSequence> lines = font.split(Component.literal(data.line()), W - 112);
        for (int i = 0; i < Math.min(lines.size(), 9); i++) {
            graphics.text(font, lines.get(i), x + 99, y + 25 + i * 10, 0xFFFFFFFF, true);
        }

        super.extractRenderState(graphics);
    }

    /** Вдавленная ячейка, как слот инвентаря. */
    private static void inset(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int inside) {
        graphics.fill(x, y, x + w, y + h, 0xFF373737);
        graphics.fill(x + 1, y + 1, x + w, y + h, 0xFFFFFFFF);
        graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, inside);
    }
}
