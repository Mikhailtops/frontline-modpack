package dev.frontline.client;

import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncTerminalPacket;
import dev.frontline.net.TerminalOrderPacket;
import dev.frontline.terminal.TerminalManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class TerminalScreen extends Screen {
    private SyncTerminalPacket state;
    private int scrollOffset = 0;
    private static final int MAX_VISIBLE = 8;
    private final long openedAtMs = System.currentTimeMillis();

    public TerminalScreen(SyncTerminalPacket state) {
        super(Component.literal("Тактический терминал Frontline"));
        this.state = state;
    }

    public void refresh(SyncTerminalPacket next) {
        this.state = next;
        this.rebuildWidgets();
    }

    private int accentColor() {
        String n = state.factionName() == null ? "" : state.factionName().toLowerCase();
        if (n.contains("запад") || n.contains("zk")) return TacUi.ACCENT_BLUE;
        if (n.contains("восточ") || n.contains("vf")) return TacUi.ACCENT_BAD;
        if (n.contains("свобод") || n.contains("sd")) return TacUi.ACCENT_OK;
        return TacUi.ACCENT_WARN;
    }

    @Override
    protected void init() {
        int panelW = 376;
        int visible = Math.min(MAX_VISIBLE, state.entries().size());
        int panelH = 114 + visible * 23;
        int x = (width - panelW) / 2;
        int y = Math.max(12, (height - panelH) / 2);
        int accent = accentColor();

        int maxScroll = Math.max(0, state.entries().size() - MAX_VISIBLE);
        if (scrollOffset > maxScroll) scrollOffset = maxScroll;
        if (scrollOffset < 0) scrollOffset = 0;

        for (int i = 0; i < visible; i++) {
            SyncTerminalPacket.Entry e = state.entries().get(scrollOffset + i);
            int btnY = y + 66 + i * 23;
            boolean unlocked = state.techTier() >= e.minTier();
            boolean recovery = !state.signalActive() && !TerminalManager.requiresSignal(e.id());
            int tCol = TacUi.tierColor(e.minTier());
            String badge = recovery ? "РЕЗЕРВ" : unlocked ? (e.vehicle() ? "ТЕХ" : "СНАБ") : ("T" + e.minTier());
            int bCol = unlocked ? (e.vehicle() ? TacUi.ACCENT_WARN : accent) : TacUi.ACCENT_BAD;
            String right = unlocked ? (e.cost() + " кр.") : ("LOCK T" + e.minTier());

            var btn = new TacUi.TacButton(font, x + 14, btnY, panelW - 44, 21,
                    e.label(), unlocked ? tCol : TacUi.ACCENT_BAD, badge, bCol, right,
                    b -> ModNetwork.CHANNEL.sendToServer(new TerminalOrderPacket(e.id())));
            btn.active = unlocked && (state.signalActive() || recovery);
            addRenderableWidget(btn);
        }

        if (maxScroll > 0) {
            var up = new TacUi.TacButton(font, x + panelW - 26, y + 66, 16, 21,
                    "▲", accent, null, 0, null, b -> { scrollOffset--; rebuildWidgets(); });
            up.active = scrollOffset > 0;
            addRenderableWidget(up);

            var down = new TacUi.TacButton(font, x + panelW - 26, y + 66 + (visible - 1) * 23, 16, 21,
                    "▼", accent, null, 0, null, b -> { scrollOffset++; rebuildWidgets(); });
            down.active = scrollOffset < maxScroll;
            addRenderableWidget(down);
        }

        int footerY = y + 66 + visible * 23 + 8;
        if (state.nextTechLabel() != null && !state.nextTechLabel().isBlank()) {
            addRenderableWidget(new TacUi.TacButton(font, x + 14, footerY, panelW - 110, 21,
                    state.nextTechLabel(), TacUi.tierColor(Math.min(4, state.techTier() + 1)),
                    "▲", TacUi.tierColor(Math.min(4, state.techTier() + 1)), null,
                    b -> ModNetwork.CHANNEL.sendToServer(new TerminalOrderPacket(TerminalManager.UPGRADE_TECH_ID))));
        }

        addRenderableWidget(new TacUi.TacButton(font, x + panelW - 90, footerY, 76, 21,
                "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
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
        float ease = TacUi.openEase(openedAtMs);
        TacUi.drawBackdrop(g, width, height, ease);

        int panelW = 376;
        int visible = Math.min(MAX_VISIBLE, state.entries().size());
        int panelH = 114 + visible * 23;
        int x = (width - panelW) / 2;
        int y = Math.max(12, (height - panelH) / 2) + Math.round((1.0f - ease) * 10.0f);
        int accent = accentColor();

        TacUi.drawFrame(g, x, y, panelW, panelH, accent, ease);

        // Header
        g.fill(x + 1, y + 2, x + panelW - 1, y + 58, TacUi.withAlpha(TacUi.BG_HEADER, ease));
        g.fill(x + 1, y + 58, x + panelW - 1, y + 59, TacUi.withAlpha(TacUi.BORDER_MID, ease));
        TacUi.drawRadar(g, x + panelW - 32, y + 30, 20, accent, state.signalActive());

        g.drawString(font, "ТЕРМИНАЛ ЗАКУПОК // " + state.factionName().toUpperCase(), x + 14, y + 11, TacUi.TEXT_MAIN, false);
        TacUi.drawSignalDot(g, x + 18, y + 29, state.signalActive());
        g.drawString(font, state.signalActive() ? "СВЯЗЬ: АКТИВНА · ДОСТАВКА В АНГАР" : "СВЯЗЬ: НЕАКТИВНА",
                x + 28, y + 25, state.signalActive() ? TacUi.ACCENT_OK : TacUi.ACCENT_BAD, false);

        g.drawString(font, "КАЗНА: " + state.treasury() + " КР.", x + 14, y + 42, TacUi.ACCENT_WARN, false);
        g.drawString(font, "ОЧКИ: " + state.controlPoints(), x + 128, y + 42, 0xFF38BDF8, false);
        g.drawString(font, "ЛИЧН.: " + state.walletCredits(), x + 206, y + 42, TacUi.TEXT_MUTED, false);

        // Scrollbar track between up/down buttons
        int maxScroll = Math.max(0, state.entries().size() - MAX_VISIBLE);
        if (maxScroll > 0) {
            int trackTop = y + 90;
            int trackBot = y + 66 + (visible - 1) * 23 - 3;
            int trackH = Math.max(10, trackBot - trackTop);
            g.fill(x + panelW - 20, trackTop, x + panelW - 16, trackBot, 0xFF1B2620);
            int thumbH = Math.max(12, trackH * visible / state.entries().size());
            int thumbY = trackTop + Math.round((trackH - thumbH) * (scrollOffset / (float) maxScroll));
            g.fill(x + panelW - 20, thumbY, x + panelW - 16, thumbY + thumbH, accent);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
