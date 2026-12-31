package dev.frontline.client;

import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncTerminalPacket;
import dev.frontline.net.TerminalOrderPacket;
import dev.frontline.terminal.TerminalManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class TerminalScreen extends Screen {
    private SyncTerminalPacket state;

    public TerminalScreen(SyncTerminalPacket state) {
        super(Component.literal("Тактический терминал Frontline"));
        this.state = state;
    }

    public void refresh(SyncTerminalPacket next) {
        this.state = next;
        this.rebuildWidgets();
    }

    private int scrollOffset = 0;
    private static final int MAX_VISIBLE = 9;

    @Override
    protected void init() {
        int panelW = 330;
        int visible = Math.min(MAX_VISIBLE, state.entries().size());
        int panelH = 128 + visible * 21;
        int x = (width - panelW) / 2;
        int y = Math.max(12, (height - panelH) / 2);

        int maxScroll = Math.max(0, state.entries().size() - MAX_VISIBLE);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;
        if (scrollOffset < 0) scrollOffset = 0;

        for (int i = 0; i < visible; i++) {
            SyncTerminalPacket.Entry e = state.entries().get(scrollOffset + i);
            int btnY = y + 66 + i * 21;
            boolean unlocked = state.techTier() >= e.minTier();
            String tag = e.vehicle() ? "[ТЕХ] " : "[СНАБ] ";
            String lock = unlocked ? "" : ("[T" + e.minTier() + "] ");
            Button btn = Button.builder(
                    Component.literal(lock + tag + e.label() + " — " + e.cost() + " кр."),
                    b -> ModNetwork.CHANNEL.sendToServer(new TerminalOrderPacket(e.id())))
                    .bounds(x + 12, btnY, panelW - 44, 19)
                    .build();
            btn.active = state.signalActive() && unlocked;
            addRenderableWidget(btn);
        }

        if (maxScroll > 0) {
            Button up = Button.builder(Component.literal("▲"), b -> { scrollOffset--; rebuildWidgets(); })
                    .bounds(x + panelW - 28, y + 66, 18, 19).build();
            up.active = scrollOffset > 0;
            addRenderableWidget(up);
            Button down = Button.builder(Component.literal("▼"), b -> { scrollOffset++; rebuildWidgets(); })
                    .bounds(x + panelW - 28, y + 66 + (visible - 1) * 21, 18, 19).build();
            down.active = scrollOffset < maxScroll;
            addRenderableWidget(down);
        }

        int footerY = y + 66 + visible * 21 + 8;
        if (state.nextTechLabel() != null && !state.nextTechLabel().isBlank()) {
            addRenderableWidget(Button.builder(
                    Component.literal("▲ " + state.nextTechLabel()),
                    b -> ModNetwork.CHANNEL.sendToServer(new TerminalOrderPacket(TerminalManager.UPGRADE_TECH_ID)))
                    .bounds(x + 12, footerY, panelW - 106, 20)
                    .build());
        }

        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(x + panelW - 86, footerY, 74, 20)
                .build());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int maxScroll = Math.max(0, state.entries().size() - MAX_VISIBLE);
        if (maxScroll > 0) {
            scrollOffset = Math.max(0, Math.min(maxScroll, scrollOffset + (delta > 0 ? -1 : 1)));
            rebuildWidgets();
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int panelW = 330;
        int visible = Math.min(MAX_VISIBLE, state.entries().size());
        int panelH = 104 + visible * 21;
        int x = (width - panelW) / 2;
        int y = Math.max(12, (height - (panelH + 24)) / 2);

        g.fill(x, y, x + panelW, y + panelH, 0xE6141A21);
        g.fill(x, y, x + panelW, y + 2, state.signalActive() ? 0xFF10B981 : 0xFFEF4444);

        g.drawString(font, "§lFRONTLINE §r— " + state.factionName() + " §b[T" + state.techTier() + "]", x + 12, y + 10, 0xFFFFFF);
        String sig = state.signalActive() ? "§a● СВЯЗЬ АКТИВНА" : "§c● НЕТ СВЯЗИ (вышка заглушена)";
        g.drawString(font, sig, x + 12, y + 24, 0xFFFFFF);
        g.drawString(font, "Казна: §a" + state.treasury() + "§r | Очки: §b" + state.controlPoints()
                + "§r | Личн.: §e" + state.walletCredits(), x + 12, y + 38, 0xD1D5DB);
        g.drawString(font, "§7Каталог (" + (scrollOffset + 1) + "-" + Math.min(state.entries().size(), scrollOffset + visible)
                + "/" + state.entries().size() + "):", x + 12, y + 52, 0x9CA3AF);

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
