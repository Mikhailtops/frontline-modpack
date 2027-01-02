package dev.frontline.client;

import dev.frontline.net.ModNetwork;
import dev.frontline.net.OperationsPacket;
import dev.frontline.net.OperationsPacket.Panel;
import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.net.OperationsPacket.State;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public abstract class OperationsScreen extends Screen {
    protected State state;
    protected int selectedTab;
    protected int panelWidth;
    protected int left;
    protected int top;
    private final Screen parent;
    private int scroll;
    private int ticks;

    protected OperationsScreen(String title, State state, Screen parent) {
        super(Component.literal(title));
        this.state = state;
        this.parent = parent;
    }

    public static void request(Panel panel, BlockPos pos, String action, String argument) {
        ModNetwork.CHANNEL.sendToServer(new OperationsPacket.Request(panel, pos, action, argument));
    }

    public static void receive(State next) {
        var mc = Minecraft.getInstance();
        if (next.panel() == Panel.HUD) { FrontlineHudOverlay.state = next; return; }
        if (next.panel() == Panel.COMMAND) {
            if (mc.screen instanceof CommandScreen screen) screen.updateDetails(next);
            return;
        }
        if (next.panel() == Panel.SELL) {
            if (mc.screen instanceof TerminalScreen screen) screen.updateSales(next);
            return;
        }
        if (mc.screen instanceof OperationsScreen screen && screen.state.panel() == next.panel()
                && screen.state.pos().equals(next.pos())) {
            screen.refresh(next);
        } else if (next.open()) {
            Screen parent = mc.screen instanceof HqScreen ? mc.screen : null;
            mc.setScreen(switch (next.panel()) {
                case RADIO -> new RadioTowerScreen(next);
                case BARRACKS -> new BarracksScreen(next);
                case GARAGE -> new GarageScreen(next);
                case POINT -> new ControlPointScreen(next);
                case CONTRACTS -> new ContractsScreen(next, parent);
                case FIELD -> new FieldOpsScreen(next, parent);
                default -> throw new IllegalArgumentException("Unexpected screen " + next.panel());
            });
        }
    }

    private void refresh(State next) {
        if (state.equals(next)) return;
        state = next;
        rebuildWidgets();
    }

    protected List<String> tabs() { return List.of(); }
    protected List<Row> rows() { return state.rows(); }

    private int rowY() { return tabs().isEmpty() ? 50 : 72; }
    private int visible() { return Math.max(1, Math.min(8, (height - rowY() - 46) / 26)); }
    private int panelHeight() { return rowY() + visible() * 26 + 31; }

    @Override
    protected void init() {
        panelWidth = Math.min(408, width - 16);
        left = (width - panelWidth) / 2;
        top = Math.max(4, (height - panelHeight()) / 2);
        int tabW = (panelWidth - 24) / Math.max(1, tabs().size());
        for (int i = 0; i < tabs().size(); i++) {
            int tab = i;
            addRenderableWidget(new TacUi.TacButton(font, left + 12 + i * tabW, top + 48, tabW - 3, 20, tabs().get(i),
                    tab == selectedTab ? TacUi.ACCENT_BLUE : TacUi.TEXT_MUTED,
                    null, 0, null, b -> { selectedTab = tab; scroll = 0; rebuildWidgets(); }));
        }

        List<Row> rows = rows();
        scroll = Math.min(scroll, Math.max(0, rows.size() - visible()));
        for (int i = 0; i < visible() && i + scroll < rows.size(); i++) {
            Row row = rows.get(i + scroll);
            if (row.action().isEmpty()) continue;
            int y = top + rowY() + i * 26;
            var widget = new TacUi.TacButton(font, left + 12, y, panelWidth - 24, 24,
                    font.plainSubstrByWidth(row.label(), (panelWidth - 45) / 2),
                    row.enabled() ? TacUi.ACCENT_OK : TacUi.TEXT_MUTED, null, 0,
                    font.plainSubstrByWidth(row.detail(), (panelWidth - 45) / 2), b -> submit(row));
            if (font.width(row.label()) > (panelWidth - 45) / 2 || font.width(row.detail()) > (panelWidth - 45) / 2) {
                widget.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(row.label() + "\n" + row.detail())));
            }
            widget.active = row.enabled();
            addRenderableWidget(widget);
        }
        addRenderableWidget(new TacUi.TacButton(font, left + panelWidth - 88, top + panelHeight() - 25, 76, 20,
                parent == null ? "ЗАКРЫТЬ" : "НАЗАД", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
    }

    private void submit(Row row) {
        if (state.panel() == Panel.GARAGE && row.action().equals("order") && row.detail().contains(" кр.")) {
            minecraft.setScreen(new ConfirmScreen(ok -> {
                minecraft.setScreen(this);
                if (ok) send(row);
            }, Component.literal("Подтвердить заказ"), Component.literal(row.label() + " · " + row.detail())));
            return;
        }
        send(row);
    }

    private void send(Row row) { request(state.panel(), state.pos(), row.action(), row.argument()); }

    @Override
    public void tick() {
        if (++ticks % 20 == 0) request(state.panel(), state.pos(), "", "");
    }

    @Override
    public boolean mouseScrolled(double x, double y, double delta) {
        int next = Math.max(0, Math.min(Math.max(0, rows().size() - visible()), scroll + (delta > 0 ? -1 : 1)));
        if (next == scroll) return super.mouseScrolled(x, y, delta);
        scroll = next;
        rebuildWidgets();
        return true;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        TacUi.drawBackdrop(graphics, width, height, 1);
        TacUi.drawFrame(graphics, left, top, panelWidth, panelHeight(), TacUi.ACCENT_BLUE, 1);
        graphics.drawString(font, getTitle(), left + 12, top + 12, TacUi.TEXT_MAIN, false);
        var summary = font.split(Component.literal(state.summary()), panelWidth - 24);
        for (int i = 0; i < Math.min(2, summary.size()); i++) {
            graphics.drawString(font, summary.get(i), left + 12, top + 28 + i * 10, TacUi.TEXT_MUTED, false);
        }
        List<Row> rows = rows();
        for (int i = 0; i < visible() && i + scroll < rows.size(); i++) {
            Row row = rows.get(i + scroll);
            if (!row.action().isEmpty()) continue;
            int y = top + rowY() + i * 26;
            graphics.drawString(font, font.plainSubstrByWidth(row.label(), panelWidth - 24),
                    left + 12, y, TacUi.TEXT_MAIN, false);
            graphics.drawString(font, font.plainSubstrByWidth(row.detail(), panelWidth - 24),
                    left + 12, y + 11, TacUi.TEXT_MUTED, false);
        }
        if (rows.size() > visible()) {
            graphics.drawString(font, (scroll + 1) + "–" + Math.min(scroll + visible(), rows.size()) + " / " + rows.size(),
                    left + 12, top + panelHeight() - 18, TacUi.TEXT_MUTED, false);
        }
        super.render(graphics, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
}
