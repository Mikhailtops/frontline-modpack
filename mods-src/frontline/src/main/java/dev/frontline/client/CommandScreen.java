package dev.frontline.client;

import dev.frontline.net.CommandActionPacket;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncCommandPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class CommandScreen extends Screen {
    private static final int PANEL_WIDTH = 368;
    private static final int PANEL_HEIGHT = 236;
    private SyncCommandPacket state;
    private dev.frontline.net.OperationsPacket.State details;
    private int ticks;
    private int rosterOffset;

    void updateDetails(dev.frontline.net.OperationsPacket.State value) {
        if (value.equals(details)) return;
        details = value;
        rebuildWidgets();
    }

    @Override public void tick() {
        if (++ticks % 20 == 1) OperationsScreen.request(dev.frontline.net.OperationsPacket.Panel.COMMAND,
                net.minecraft.core.BlockPos.ZERO, "", "");
    }

    private java.util.List<dev.frontline.net.OperationsPacket.Row> roster() {
        return details == null ? java.util.List.of() : details.rows().stream().filter(row -> row.action().isEmpty()).toList();
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        int next = Math.max(0, Math.min(Math.max(0, roster().size() - 3), rosterOffset + (delta > 0 ? -1 : 1)));
        if (next == rosterOffset) return super.mouseScrolled(x, y, delta);
        rosterOffset = next;
        return true;
    }
    private final long openedAtMs = System.currentTimeMillis();

    public CommandScreen(SyncCommandPacket state) {
        super(Component.literal("Планшет приказов отрядам"));
        this.state = state;
    }

    public void refresh(SyncCommandPacket next) {
        this.state = next;
        this.rebuildWidgets();
    }

    private void send(String action) {
        ModNetwork.CHANNEL.sendToServer(new CommandActionPacket(action));
    }

    @Override
    protected void init() {
        int w = PANEL_WIDTH, h = PANEL_HEIGHT;
        int x = (width - w) / 2;
        int y = Math.max(2, (height - h) / 2);
        int accent = TacUi.factionAccent(state.factionId());
        boolean hasFac = state.factionId() != null && !state.factionId().isBlank();

        int half = (w - 34) / 2;
        var bFollow = new TacUi.TacButton(font, x + 14, y + 94, half, 24,
                "КО МНЕ", TacUi.ACCENT_OK, "1", TacUi.ACCENT_OK, "FOLLOW", b -> send("FOLLOW"));
        bFollow.active = hasFac;
        addRenderableWidget(bFollow);

        var bMove = new TacUi.TacButton(font, x + 20 + half, y + 94, half, 24,
                "В ТОЧКУ ПРИЦЕЛА", TacUi.ACCENT_BLUE, "2", TacUi.ACCENT_BLUE, "MOVE", b -> send("MOVE"));
        bMove.active = hasFac;
        addRenderableWidget(bMove);

        var bHold = new TacUi.TacButton(font, x + 14, y + 121, half, 24,
                "СТОП / ДЕРЖАТЬ", TacUi.ACCENT_WARN, "3", TacUi.ACCENT_WARN, "HOLD", b -> send("HOLD"));
        bHold.active = hasFac;
        addRenderableWidget(bHold);

        var bAtk = new TacUi.TacButton(font, x + 20 + half, y + 121, half, 24,
                "АТАКОВАТЬ ЦЕЛЬ", TacUi.ACCENT_BAD, "4", TacUi.ACCENT_BAD, "ATK", b -> send("ATTACK"));
        bAtk.active = hasFac;
        addRenderableWidget(bAtk);

        var bAir = new TacUi.TacButton(font, x + 14, y + 148, half, 22,
                "ВОЗДУШНЫЙ ДЕСАНТ", 0xFF38BDF8, "5", 0xFF38BDF8, "900 кр.",
                b -> send("AIRBORNE"));
        bAir.active = hasFac;
        addRenderableWidget(bAir);

        var bHire = new TacUi.TacButton(font, x + 20 + half, y + 148, half, 22,
                "Охрана в казарму", TacUi.ACCENT_OK, "+", TacUi.ACCENT_OK, "350 кр.", b -> send("HIRE"));
        bHire.active = hasFac;
        addRenderableWidget(bHire);

        int third = (w - 40) / 3;
        addArmsButton(x + 14, y + 173, third, "БМП-ОТРЯД", "ARMS_APC", accent, hasFac);
        addArmsButton(x + 20 + third, y + 173, third, "ТАНК. ВЗВОД", "ARMS_TANK", accent, hasFac);
        addArmsButton(x + 26 + third * 2, y + 173, third, "АВИАЗВЕНО", "ARMS_AIR", accent, hasFac);

        var bTag = new TacUi.TacButton(font, x + 14, y + 205, half, 20,
                "Пометить технику", accent, "6", accent, "IFF", b -> send("TAG_VEH"));
        bTag.active = hasFac;
        addRenderableWidget(bTag);
        addRenderableWidget(new TacUi.TacButton(font, x + w - 92, y + 205, 78, 20,
                "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
    }

    private void addArmsButton(int x, int y, int width, String label, String action, int color, boolean active) {
        String type = action.substring("ARMS_".length()).toLowerCase(java.util.Locale.ROOT);
        var offer = details == null ? null : details.rows().stream().filter(row -> type.equals(row.argument())).findFirst().orElse(null);
        var button = new TacUi.TacButton(font, x, y, width, 24, label, color, null, 0,
                offer == null ? "" : offer.detail(), b -> send(action));
        button.active = active && offer != null && offer.enabled();
        if (offer != null) button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(offer.detail())));
        addRenderableWidget(button);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float ease = TacUi.openEase(openedAtMs);
        TacUi.drawBackdrop(g, width, height, ease);

        int w = PANEL_WIDTH, h = PANEL_HEIGHT;
        int x = (width - w) / 2;
        int y = Math.max(2, (height - h) / 2) + Math.round((1.0f - ease) * 10.0f);
        int accent = TacUi.factionAccent(state.factionId());

        TacUi.drawFrame(g, x, y, w, h, accent, ease);
        g.fill(x + 1, y + 2, x + w - 1, y + 54, TacUi.withAlpha(TacUi.BG_HEADER, ease));
        g.fill(x + 1, y + 54, x + w - 1, y + 55, TacUi.withAlpha(TacUi.BORDER_MID, ease));
        TacUi.drawRadar(g, x + w - 32, y + 28, 19, accent, true);

        g.drawString(font, "ПЛАНШЕТ ПРИКАЗОВ // " + state.factionName().toUpperCase(), x + 14, y + 11, TacUi.TEXT_MAIN, false);
        g.drawString(font, "ПЕХОТА: " + state.mySquad() + "  ·  ПРИКАЗ: " + state.currentOrder() + "  ·  ТЕХНИКА: F6",
                x + 14, y + 26, TacUi.ACCENT_WARN, false);
        var roster = roster();
        g.drawString(font, "СВОИ ВЗВОДЫ · " + roster.size(), x + 14, y + 42, TacUi.TEXT_MUTED, false);
        int start = Math.min(rosterOffset, Math.max(0, roster.size() - 3));
        for (int i = 0; i < 3 && start + i < roster.size(); i++) {
            var row = roster.get(start + i);
            g.drawString(font, font.plainSubstrByWidth(row.label() + " · " + row.detail(), w - 28),
                    x + 14, y + 56 + 11 * i, TacUi.TEXT_MAIN, false);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
