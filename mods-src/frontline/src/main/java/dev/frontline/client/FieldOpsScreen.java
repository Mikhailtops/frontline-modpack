package dev.frontline.client;

import dev.frontline.net.HqActionPacket;
import dev.frontline.net.ModNetwork;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

final class FieldOpsScreen extends Screen {
    private static final int PANEL_WIDTH = 268;
    private static final int PANEL_HEIGHT = 184;
    private final Screen parent;
    private final BlockPos console;
    private final int accent;

    FieldOpsScreen(Screen parent, BlockPos console, int accent) {
        super(Component.literal("Вылазка"));
        this.parent = parent;
        this.console = console;
        this.accent = accent;
    }

    @Override
    protected void init() {
        action(39, "Взять базовый комплект", "field_kit");
        action(64, "Внести кредиты в казну", "field_deposit");
        action(89, "Назначить точку сбора здесь", "field_rally");
        action(114, "Вызвать аирдроп", "field_airdrop");
        action(139, "Запустить конвой Гарнизона-7", "field_convoy");
        addRenderableWidget(new TacUi.TacButton(font, left() + PANEL_WIDTH - 74, top() + 11, 62, 19,
                "НАЗАД", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
    }

    private void action(int y, String label, String action) {
        addRenderableWidget(new TacUi.TacButton(font, left() + 12, top() + y, PANEL_WIDTH - 24, 22,
                label, accent, null, 0, null, button -> {
                    ModNetwork.CHANNEL.sendToServer(new HqActionPacket(action, console));
                    minecraft.setScreen(null);
                }));
    }

    private int left() { return (width - PANEL_WIDTH) / 2; }
    private int top() { return Math.max(4, (height - PANEL_HEIGHT) / 2); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        TacUi.drawBackdrop(graphics, width, height, 1);
        TacUi.drawFrame(graphics, left(), top(), PANEL_WIDTH, PANEL_HEIGHT, accent, 1);
        graphics.drawString(font, getTitle(), left() + 12, top() + 16, TacUi.TEXT_MAIN, false);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
