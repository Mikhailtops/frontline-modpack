package dev.frontline.client;

import dev.frontline.net.ModNetwork;
import dev.frontline.net.OperationsPacket.Panel;
import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.net.OperationsPacket.State;
import dev.frontline.net.SyncTerminalPacket;
import dev.frontline.net.TerminalOrderPacket;
import dev.frontline.terminal.TerminalManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class TerminalScreen extends Screen {
    private static final List<String> TABS = List.of("Снабжение", "Оружие и тактика", "Дроны", "Техника", "Резерв базы", "Скупка");
    private static final int SALES = 5;
    private static final int LIST_TOP = 105;
    private final List<AbstractWidget> rowWidgets = new ArrayList<>();
    private SyncTerminalPacket state;
    private State sales;
    private String search = "";
    private int tab;
    private int scroll;
    private int ticks;
    private int panelWidth;
    private int panelHeight;
    private int left;
    private int top;

    public TerminalScreen(SyncTerminalPacket state) {
        super(Component.literal("Терминал Frontline"));
        this.state = state;
    }

    public void refresh(SyncTerminalPacket next) {
        state = next;
        refreshRows();
    }

    void updateSales(State next) {
        if (next.equals(sales)) return;
        sales = next;
        if (tab == SALES) refreshRows();
    }

    @Override protected void init() {
        panelWidth = Math.min(470, width - 16);
        panelHeight = LIST_TOP + 29 + visible() * 24;
        left = (width - panelWidth) / 2;
        top = Math.max(4, (height - panelHeight) / 2);
        rowWidgets.clear();
        int tabWidth = (panelWidth - 22) / 3;
        for (int i = 0; i < TABS.size(); i++) {
            int index = i;
            var widget = new TacUi.TacButton(font, left + 11 + (i % 3) * tabWidth, top + 35 + (i / 3) * 22, tabWidth - 2, 20,
                    font.plainSubstrByWidth(TABS.get(i), tabWidth - 16), i == tab ? TacUi.ACCENT_BLUE : TacUi.TEXT_MUTED, null, 0, null, b -> {
                tab = index; scroll = 0; rebuildWidgets();
                if (tab == SALES) refreshSaleList();
            });
            if (i == 1) widget.setTooltip(Tooltip.create(Component.literal("Оружие и тактика")));
            addRenderableWidget(widget);
        }
        var box = new EditBox(font, left + 12, top + 83, panelWidth - 24, 18, Component.literal("Поиск по названию"));
        box.setMaxLength(54);
        box.setHint(Component.literal("Поиск по названию"));
        box.setValue(search);
        box.setResponder(value -> {
            search = value;
            scroll = 0;
            refreshRows();
        });
        addRenderableWidget(box);
        int footer = top + panelHeight - 24;
        addRenderableWidget(new TacUi.TacButton(font, left + panelWidth - 86, footer, 74, 19,
                "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
        if (!state.nextTechLabel().isBlank()) {
            addRenderableWidget(new TacUi.TacButton(font, left + 12, footer, Math.min(218, panelWidth - 100), 19,
                    state.nextTechLabel(), TacUi.ACCENT_BLUE, null, 0, null, b -> confirm("Повысить уровень", state.nextTechLabel(),
                    () -> buy(TerminalManager.UPGRADE_TECH_ID))));
        }
        refreshRows();
    }

    private int visible() { return Math.max(1, Math.min(8, (height - LIST_TOP - 38) / 24)); }
    private boolean creative() { return minecraft.player != null && minecraft.player.isCreative(); }

    private List<SyncTerminalPacket.Entry> purchases() {
        return state.entries().stream().filter(entry -> isTab(entry) && matches(entry.label())).toList();
    }

    private boolean isTab(SyncTerminalPacket.Entry entry) {
        String id = entry.id();
        if (!TerminalManager.requiresSignal(id)) return tab == 4;
        if (TerminalManager.isDrone(id)) return tab == 2;
        if (entry.vehicle()) return tab == 3;
        return TerminalManager.isSupply(id) ? tab == 0 : tab == 1;
    }

    private boolean matches(String label) { return label.toLowerCase(Locale.ROOT).contains(search.strip().toLowerCase(Locale.ROOT)); }

    private List<Row> sales() {
        if (sales == null) return List.of();
        return sales.rows().stream().filter(r -> matches(saleLabel(r.label()))).toList();
    }

    private static String saleLabel(String label) {
        int suffix = label.lastIndexOf(" ×");
        if (suffix < 0) return label;
        String key = label.substring(0, suffix);
        var language = net.minecraft.locale.Language.getInstance();
        return language.has(key) ? language.getOrDefault(key) + label.substring(suffix) : label;
    }

    private void refreshRows() {
        for (var widget : rowWidgets) removeWidget(widget);
        rowWidgets.clear();
        List<Row> filtered = tab == SALES ? sales() : List.of();
        var offers = tab == SALES ? List.<SyncTerminalPacket.Entry>of() : purchases();
        int count = tab == SALES ? filtered.size() : offers.size();
        scroll = Math.min(scroll, Math.max(0, count - visible()));
        for (int i = 0; i < visible() && i + scroll < count; i++) {
            int y = top + LIST_TOP + i * 24;
            if (tab == SALES) {
                Row row = filtered.get(scroll + i);
                String destination = row.action().equals("sell_wallet") ? "В кошелёк" : "В казну";
                String name = saleLabel(row.label());
                addRow(y, name, row.detail() + " · " + destination, row.enabled(),
                        () -> confirm(destination, name + " · " + row.detail(),
                                () -> OperationsScreen.request(Panel.SELL, BlockPos.ZERO, row.action(), row.argument())));
            } else {
                var e = offers.get(scroll + i);
                String status = String.format(Locale.ROOT, "T%d · x%.2f · %s", e.minTier(), e.trend(),
                        e.remainingSec() > 0 ? e.remainingSec() + " c" : (creative() ? "бесплатно" : e.cost() + " кр."));
                boolean canOrder = (state.signalActive() || !TerminalManager.requiresSignal(e.id()))
                        && (creative() || (state.techTier() >= e.minTier() && state.treasury() >= e.cost() && e.remainingSec() == 0));
                addRow(y, e.label(), status, canOrder, () -> {
                    if (!creative() && e.cost() > 2000) confirm("Подтвердить покупку", e.label() + " · " + e.cost() + " кр.", () -> buy(e.id()));
                    else buy(e.id());
                });
            }
        }
    }

    private void addRow(int y, String name, String detail, boolean enabled, Runnable action) {
        int maxRight = Math.min(panelWidth / 2 + 12, font.width(detail));
        var widget = new TacUi.TacButton(font, left + 12, y, panelWidth - 24, 22,
                font.plainSubstrByWidth(name, panelWidth - maxRight - 40), TacUi.ACCENT_OK, null, 0,
                font.plainSubstrByWidth(detail, maxRight), b -> action.run());
        widget.setTooltip(Tooltip.create(Component.literal(name + " · " + detail)));
        widget.active = enabled;
        rowWidgets.add(addRenderableWidget(widget));
    }

    private void confirm(String title, String detail, Runnable action) {
        minecraft.setScreen(new ConfirmScreen(ok -> {
            minecraft.setScreen(this);
            if (ok) action.run();
        }, Component.literal(title), Component.literal(detail)));
    }

    private void buy(String id) { ModNetwork.CHANNEL.sendToServer(new TerminalOrderPacket(id)); }
    private void refreshSaleList() { OperationsScreen.request(Panel.SELL, BlockPos.ZERO, "", ""); }

    @Override public void tick() {
        if (++ticks % 20 != 0) return;
        if (tab == SALES) refreshSaleList();
        else buy(TerminalManager.REFRESH_ID);
    }

    @Override public boolean mouseScrolled(double x, double y, double delta) {
        int count = tab == SALES ? sales().size() : purchases().size();
        int next = Math.max(0, Math.min(Math.max(0, count - visible()), scroll + (delta > 0 ? -1 : 1)));
        if (next == scroll) return super.mouseScrolled(x, y, delta);
        scroll = next;
        refreshRows();
        return true;
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        TacUi.drawBackdrop(g, width, height, 1);
        TacUi.drawFrame(g, left, top, panelWidth, panelHeight, TacUi.ACCENT_BLUE, 1);
        g.drawString(font, font.plainSubstrByWidth(state.factionName() + " · " + state.treasury() + " кр. · T"
                + state.techTier() + " · " + state.controlPoints() + " очк.", panelWidth - 24), left + 12, top + 9, TacUi.TEXT_MAIN, false);
        String sub = tab == SALES && sales != null ? sales.summary() + " · кошелёк " + state.walletCredits() + " кр."
                : state.signalActive() ? "Связь активна · заказы техники доставляются в ангар" : "Связь потеряна · доступны резервные модули";
        g.drawString(font, font.plainSubstrByWidth(sub, panelWidth - 24), left + 12, top + 22,
                state.signalActive() ? TacUi.ACCENT_OK : TacUi.ACCENT_WARN, false);
        if (rowWidgets.isEmpty()) {
            g.drawString(font, tab == SALES && sales == null ? "Обновление предложений…" : "Подходящих позиций нет",
                    left + 12, top + LIST_TOP + 7, TacUi.TEXT_MUTED, false);
        }
        super.render(g, mouseX, mouseY, delta);
    }

    @Override public boolean isPauseScreen() { return false; }
}
