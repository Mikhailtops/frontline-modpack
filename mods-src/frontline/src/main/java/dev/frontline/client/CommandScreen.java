package dev.frontline.client;

import dev.frontline.net.CommandActionPacket;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncCommandPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class CommandScreen extends Screen {
    private SyncCommandPacket state;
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
        int w = 360, h = 228;
        int x = (width - w) / 2;
        int y = Math.max(16, (height - h) / 2);
        int accent = TacUi.factionAccent(state.factionId());
        boolean hasFac = state.factionId() != null && !state.factionId().isBlank();

        int half = (w - 34) / 2;
        var bFollow = new TacUi.TacButton(font, x + 14, y + 104, half, 26,
                "КО МНЕ", TacUi.ACCENT_OK, "1", TacUi.ACCENT_OK, "FOLLOW", b -> send("FOLLOW"));
        bFollow.active = hasFac;
        addRenderableWidget(bFollow);

        var bMove = new TacUi.TacButton(font, x + 20 + half, y + 104, half, 26,
                "В ТОЧКУ", TacUi.ACCENT_BLUE, "2", TacUi.ACCENT_BLUE, "MOVE", b -> send("MOVE"));
        bMove.active = hasFac;
        addRenderableWidget(bMove);

        var bHold = new TacUi.TacButton(font, x + 14, y + 136, half, 26,
                "СТОП / ДЕРЖАТЬ", TacUi.ACCENT_WARN, "3", TacUi.ACCENT_WARN, "HOLD", b -> send("HOLD"));
        bHold.active = hasFac;
        addRenderableWidget(bHold);

        var bAtk = new TacUi.TacButton(font, x + 20 + half, y + 136, half, 26,
                "АТАКОВАТЬ ЦЕЛЬ", TacUi.ACCENT_BAD, "4", TacUi.ACCENT_BAD, "ATK", b -> send("ATTACK"));
        bAtk.active = hasFac;
        addRenderableWidget(bAtk);

        var bHire = new TacUi.TacButton(font, x + 14, y + 170, w - 28, 22,
                "Вызвать подкрепление в казарму", accent, "+", accent, "350 кр.", b -> send("HIRE"));
        bHire.active = hasFac;
        addRenderableWidget(bHire);

        addRenderableWidget(new TacUi.TacButton(font, x + w - 92, y + 198, 78, 20,
                "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float ease = TacUi.openEase(openedAtMs);
        TacUi.drawBackdrop(g, width, height, ease);

        int w = 360, h = 228;
        int x = (width - w) / 2;
        int y = Math.max(16, (height - h) / 2) + Math.round((1.0f - ease) * 10.0f);
        int accent = TacUi.factionAccent(state.factionId());

        TacUi.drawFrame(g, x, y, w, h, accent, ease);
        g.fill(x + 1, y + 2, x + w - 1, y + 54, TacUi.withAlpha(TacUi.BG_HEADER, ease));
        g.fill(x + 1, y + 54, x + w - 1, y + 55, TacUi.withAlpha(TacUi.BORDER_MID, ease));
        TacUi.drawRadar(g, x + w - 32, y + 28, 19, accent, true);

        g.drawString(font, "ПЛАНШЕТ ПРИКАЗОВ // " + state.factionName().toUpperCase(), x + 14, y + 11, TacUi.TEXT_MAIN, false);
        g.drawString(font, "ОТРЯД: " + state.mySquad() + " БОЙЦОВ  ·  ПРИКАЗ: " + state.currentOrder(),
                x + 14, y + 26, TacUi.ACCENT_WARN, false);
        g.drawString(font, "СВОДКА СИЛ (ПО МЕТКАМ [ЗК]/[ВФ]/[СД]/[Г-7]):", x + 14, y + 40, TacUi.TEXT_MUTED, false);

        // 4 Faction Counter Tiles
        int tileW = (w - 40) / 4;
        drawTile(g, x + 14, y + 62, tileW, "ЗК", state.zkCount(), TacUi.ACCENT_BLUE);
        drawTile(g, x + 14 + (tileW + 4), y + 62, tileW, "ВФ", state.vfCount(), TacUi.ACCENT_BAD);
        drawTile(g, x + 14 + (tileW + 4) * 2, y + 62, tileW, "СД", state.sdCount(), TacUi.ACCENT_OK);
        drawTile(g, x + 14 + (tileW + 4) * 3, y + 62, tileW, "Г-7", state.g7Count(), TacUi.ACCENT_WARN);

        g.drawString(font, "Наведите прицел на точку / врага перед приказом 2 или 4", x + 14, y + 203, TacUi.TEXT_MUTED, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawTile(GuiGraphics g, int x, int y, int w, String tag, int count, int col) {
        g.fill(x, y, x + w, y + 32, TacUi.BG_CARD);
        TacUi.drawBorder(g, x, y, w, 32, TacUi.withAlpha(col, 0.75f));
        g.fill(x, y, x + w, y + 2, col);
        g.drawString(font, "[" + tag + "]", x + 6, y + 7, col, false);
        String n = String.valueOf(count);
        g.drawString(font, n, x + w - font.width(n) - 7, y + 18, TacUi.TEXT_MAIN, false);
        g.drawString(font, "ед.", x + 6, y + 18, TacUi.TEXT_MUTED, false);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
