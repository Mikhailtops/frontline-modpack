package dev.frontline.client;

import dev.frontline.net.HqActionPacket;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncHqPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HqScreen extends Screen {
    private SyncHqPacket state;
    private final long openedAtMs = System.currentTimeMillis();

    public HqScreen(SyncHqPacket state) {
        super(Component.literal("Штабной терминал (КП)"));
        this.state = state;
    }

    public void refresh(SyncHqPacket next) {
        this.state = next;
        this.rebuildWidgets();
    }

    private void send(String action) {
        ModNetwork.CHANNEL.sendToServer(new HqActionPacket(action, state.consolePos()));
    }

    private int panelW() { return 356; }
    private int panelH() {
        return (state.factionId() == null || state.factionId().isBlank()) ? 196 : 244;
    }

    @Override
    protected void init() {
        int w = panelW();
        int h = panelH();
        int x = (width - w) / 2;
        int y = Math.max(14, (height - h) / 2);

        if (state.factionId() == null || state.factionId().isBlank()) {
            addRenderableWidget(new TacUi.TacButton(font, x + 16, y + 66, w - 32, 26,
                    "Западный Корпус", TacUi.ACCENT_BLUE, "ЗК", TacUi.ACCENT_BLUE, "ВЫБРАТЬ",
                    b -> send("join_zk")));
            addRenderableWidget(new TacUi.TacButton(font, x + 16, y + 98, w - 32, 26,
                    "Восточный Фронт", TacUi.ACCENT_BAD, "ВФ", TacUi.ACCENT_BAD, "ВЫБРАТЬ",
                    b -> send("join_vf")));
            addRenderableWidget(new TacUi.TacButton(font, x + 16, y + 130, w - 32, 26,
                    "Свободный Дивизион", TacUi.ACCENT_OK, "СД", TacUi.ACCENT_OK, "ВЫБРАТЬ",
                    b -> send("join_sd")));
            addRenderableWidget(new TacUi.TacButton(font, x + w - 96, y + h - 30, 80, 20,
                    "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
            return;
        }

        int accent = TacUi.factionAccent(state.factionId());

        // Move / Set HQ core
        addRenderableWidget(new TacUi.TacButton(font, x + 14, y + 68, w - 28, 22,
                state.hasHq() ? "Перенести ядро штаба сюда" : "Установить ядро штаба здесь",
                accent, "HQ", accent, "R=64м", b -> send("set_hq")));

        // 3 Building Upgrade Cards (positioned under stat bars drawn in render())
        addUpgradeBtn(x + 14, y + 114, w - 28, "Ангар (спавн / скидка тех.)", state.garageLevel(), "АНГ", accent, "up_garage");
        addUpgradeBtn(x + 14, y + 140, w - 28, "Казарма (охрана " + state.activeGuards() + "/" + state.maxGuards() + ")", state.barracksLevel(), "КАЗ", accent, "up_barracks");
        addUpgradeBtn(x + 14, y + 166, w - 28, "Узел связи (HP / топливо)", state.commsLevel(), "РЛС", accent, "up_comms");

        // Action row
        int half = (w - 34) / 2;
        var hire = new TacUi.TacButton(font, x + 14, y + 194, half, 21,
                "Нанять охрану", TacUi.ACCENT_OK, "+", TacUi.ACCENT_OK, "350 кр.", b -> send("hire_guard"));
        hire.active = state.activeGuards() < state.maxGuards();
        addRenderableWidget(hire);

        var tech = new TacUi.TacButton(font, x + 20 + half, y + 194, half, 21,
                state.techTier() >= 4 ? "Технологии MAX" : ("Апгрейд Tech T" + (state.techTier() + 1)),
                TacUi.tierColor(Math.min(4, state.techTier() + 1)), "T" + state.techTier(),
                TacUi.tierColor(state.techTier()), state.techTier() >= 4 ? "MAX" : "▲",
                b -> send("up_tech"));
        tech.active = state.techTier() < 4;
        addRenderableWidget(tech);

        // Footer bar
        addRenderableWidget(new TacUi.TacButton(font, x + 14, y + 219, 109, 19,
                "ПЕРВЫЙ КОНТРАКТ", accent, null, 0, null, b -> {
                    send("starter_contract");
                    onClose();
                }));
        addRenderableWidget(new TacUi.TacButton(font, x + 127, y + 219, 67, 19,
                "ЗАКУПКИ", accent, null, 0, null,
                b -> send("open_terminal")));
        addRenderableWidget(new TacUi.TacButton(font, x + 198, y + 219, 74, 19,
                "ВЫЛАЗКА", accent, null, 0, null,
                b -> minecraft.setScreen(new FieldOpsScreen(this, state.consolePos(), accent))));
        addRenderableWidget(new TacUi.TacButton(font, x + 276, y + 219, 62, 19,
                "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
    }

    private void addUpgradeBtn(int x, int y, int w, String label, int lvl, String badge, int accent, String action) {
        String right = lvl >= 3 ? "MAX" : ("Lv" + lvl + "→" + (lvl + 1) + " · " + (lvl == 1 ? 1200 : 2600));
        var btn = new TacUi.TacButton(font, x, y, w, 22, label, accent, badge, accent, right, b -> send(action));
        btn.active = lvl < 3;
        addRenderableWidget(btn);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float ease = TacUi.openEase(openedAtMs);
        TacUi.drawBackdrop(g, width, height, ease);

        int w = panelW();
        int h = panelH();
        int x = (width - w) / 2;
        int y = Math.max(14, (height - h) / 2) + Math.round((1.0f - ease) * 10.0f);
        int accent = TacUi.factionAccent(state.factionId());

        TacUi.drawFrame(g, x, y, w, h, accent, ease);

        // Header bar
        g.fill(x + 1, y + 2, x + w - 1, y + 58, TacUi.withAlpha(TacUi.BG_HEADER, ease));
        g.fill(x + 1, y + 58, x + w - 1, y + 59, TacUi.withAlpha(TacUi.BORDER_MID, ease));

        if (state.factionId() == null || state.factionId().isBlank()) {
            g.drawString(font, "FRONTLINE // ВЫБОР КОМАНДЫ", x + 16, y + 14, TacUi.TEXT_MAIN, false);
            g.drawString(font, "ОПЕРАТИВНЫЙ ТЕРМИНАЛ · ПОДКЛЮЧЕНИЕ К ШТАБУ", x + 16, y + 28, TacUi.TEXT_MUTED, false);
            TacUi.drawRadar(g, x + w - 34, y + 30, 20, TacUi.ACCENT_WARN, true);
        } else {
            // Animated mini-radar on top right
            TacUi.drawRadar(g, x + w - 34, y + 30, 22, accent, state.signalActive());

            g.drawString(font, "КП // " + state.factionName().toUpperCase(), x + 14, y + 11, TacUi.TEXT_MAIN, false);
            TacUi.drawSignalDot(g, x + 18, y + 29, state.signalActive());
            g.drawString(font, state.signalActive() ? "СВЯЗЬ: АКТИВНА" : "СВЯЗЬ: ПОТЕРЯНА (ВЫШКА)",
                    x + 28, y + 25, state.signalActive() ? TacUi.ACCENT_OK : TacUi.ACCENT_BAD, false);

            // Economy & Control Points readout
            g.drawString(font, "КАЗНА: " + state.treasury() + " КР.", x + 14, y + 42, TacUi.ACCENT_WARN, false);
            g.drawString(font, "ОЧКИ: " + state.controlPoints(), x + 134, y + 42, 0xFF38BDF8, false);
            g.drawString(font, "T" + state.techTier(), x + 216, y + 42, TacUi.tierColor(state.techTier()), false);
            TacUi.drawPips(g, x + 234, y + 44, state.techTier(), 4, TacUi.tierColor(state.techTier()));

            // Section header + compact module level pips (G / B / C)
            g.drawString(font, "МОДУЛИ ШТАБА И ОБОРОНА:", x + 14, y + 99, TacUi.TEXT_MUTED, false);
            g.drawString(font, "АНГ", x + w - 134, y + 99, TacUi.TEXT_MUTED, false);
            TacUi.drawPips(g, x + w - 114, y + 101, state.garageLevel(), 3, accent);
            g.drawString(font, "КАЗ", x + w - 82, y + 99, TacUi.TEXT_MUTED, false);
            TacUi.drawPips(g, x + w - 62, y + 101, state.barracksLevel(), 3, accent);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
