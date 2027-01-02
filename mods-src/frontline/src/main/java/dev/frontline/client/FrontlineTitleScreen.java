package dev.frontline.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.ModListScreen;

public final class FrontlineTitleScreen extends Screen {
    public static final String SERVER_HOST = "74.241.247.46";
    public static final int SERVER_PORT = 25565;
    private static final String SERVER_ADDR = SERVER_HOST + ":" + SERVER_PORT;

    private final long openedAtMs = System.currentTimeMillis();

    public FrontlineTitleScreen() {
        super(Component.literal("Frontline"));
    }

    @Override
    protected void init() {
        int btnW = 248;
        int x = 36;
        int startY = Math.max(118, height / 2 - 48);

        addRenderableWidget(new TacUi.TacButton(font, x, startY, btnW, 28,
                "ИГРАТЬ: FRONTLINE СЕРВЕР", TacUi.ACCENT_OK, "LIVE", TacUi.ACCENT_OK, "EU",
                b -> connectToFrontline()));

        addRenderableWidget(new TacUi.TacButton(font, x, startY + 34, btnW, 22,
                "ОДИНОЧНАЯ ИГРА", TacUi.ACCENT_BLUE, "1P", TacUi.ACCENT_BLUE, null,
                b -> minecraft.setScreen(new SelectWorldScreen(this))));

        addRenderableWidget(new TacUi.TacButton(font, x, startY + 60, btnW, 22,
                "СЕТЕВАЯ ИГРА (СПИСОК)", TacUi.BORDER_MID, "MP", TacUi.TEXT_MUTED, null,
                b -> minecraft.setScreen(new JoinMultiplayerScreen(this))));

        addRenderableWidget(new TacUi.TacButton(font, x, startY + 86, btnW, 22,
                "ПОЛЕВОЙ СПРАВОЧНИК", TacUi.ACCENT_WARN, "F4", TacUi.ACCENT_WARN, "ГАЙД",
                b -> minecraft.setScreen(new ManualScreen(this))));

        int half = (btnW - 6) / 2;
        addRenderableWidget(new TacUi.TacButton(font, x, startY + 114, half, 20,
                "НАСТРОЙКИ", TacUi.BORDER_MID, null, 0, null,
                b -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))));

        addRenderableWidget(new TacUi.TacButton(font, x + half + 6, startY + 114, half, 20,
                "МОДЫ", TacUi.BORDER_MID, null, 0, null,
                b -> minecraft.setScreen(new ModListScreen(this))));

        int kbMainW = 172;
        addRenderableWidget(new TacUi.TacButton(font, x, startY + 139, kbMainW, 20,
                "КЛАВИШИ FRONTLINE", TacUi.ACCENT_WARN, "V2", TacUi.ACCENT_WARN, null,
                b -> KeybindPreset.apply(minecraft, true)));

        addRenderableWidget(new TacUi.TacButton(font, x + kbMainW + 6, startY + 139, btnW - kbMainW - 6, 20,
                "СБРОС", TacUi.TEXT_MUTED, null, 0, null,
                b -> KeybindPreset.resetToDefaults(minecraft, true)));

        addRenderableWidget(new TacUi.TacButton(font, x, startY + 165, btnW, 18,
                "ВЫЙТИ ИЗ ИГРЫ", TacUi.ACCENT_BAD, null, 0, null,
                b -> minecraft.stop()));
    }

    private void connectToFrontline() {
        Minecraft mc = Minecraft.getInstance();
        ServerData data = new ServerData("Frontline (EU)", SERVER_ADDR, false);
        ConnectScreen.startConnecting(this, mc, ServerAddress.parseString(SERVER_ADDR), data, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float ease = TacUi.openEase(openedAtMs);

        // Deep military gradient backdrop
        g.fillGradient(0, 0, width, height, 0xFF0A100D, 0xFF101914);

        // Tactical grid overlay
        for (int gx = 0; gx < width; gx += 28) g.fill(gx, 0, gx + 1, height, 0x0FA7F3D0);
        for (int gy = 0; gy < height; gy += 28) g.fill(0, gy, width, gy + 1, 0x0FA7F3D0);

        // Subtle CRT sweep
        long now = System.currentTimeMillis();
        int scanY = (int) ((now / 16L) % Math.max(1, height));
        g.fill(0, scanY, width, Math.min(height, scanY + 2), 0x10FFFFFF);

        // Left dark command rail
        g.fill(0, 0, 316, height, 0x99080D0A);
        g.fill(316, 0, 318, height, TacUi.withAlpha(TacUi.ACCENT_OK, 0.55f));

        // Large animated radar on the right side (if viewport is wide enough)
        if (width >= 480) {
            int r = Math.min(82, Math.max(46, (width - 360) / 3));
            int rcx = 318 + (width - 318) / 2;
            int rcy = height / 2 - 12;
            TacUi.drawRadar(g, rcx, rcy, r, TacUi.ACCENT_OK, true);
            String label = "СЕКТОР: MATTUPOLIS // SWEDEN CENTRAL";
            g.drawString(font, label, rcx - font.width(label) / 2, rcy + r + 10, TacUi.TEXT_MUTED, false);
            String ipLabel = "СЕРВЕР: " + SERVER_HOST + ":" + SERVER_PORT;
            g.drawString(font, ipLabel, rcx - font.width(ipLabel) / 2, rcy + r + 22, TacUi.ACCENT_WARN, false);
        }

        // Top faction stripe across whole window
        int seg = Math.max(1, width / 4);
        g.fill(0, 0, seg, 3, TacUi.ACCENT_BLUE);
        g.fill(seg, 0, seg * 2, 3, TacUi.ACCENT_BAD);
        g.fill(seg * 2, 0, seg * 3, 3, TacUi.ACCENT_OK);
        g.fill(seg * 3, 0, width, 3, TacUi.ACCENT_WARN);

        // Wordmark header
        int hx = 36;
        int hy = Math.max(28, height / 2 - 116);
        TacUi.drawSignalDot(g, hx + 4, hy + 4, true);
        g.drawString(font, "ОПЕРАТИВНАЯ СЕТЬ // АКТИВНА", hx + 14, hy, TacUi.ACCENT_OK, false);

        // Scaled bold title
        g.pose().pushPose();
        g.pose().translate(hx, hy + 16, 0);
        g.pose().scale(2.8f, 2.8f, 1.0f);
        g.drawString(font, "FRONTLINE", 0, 0, TacUi.withAlpha(0xFFF3F8F5, ease), true);
        g.pose().popPose();

        g.drawString(font, "ЗК  ·  ВФ  ·  СД  ·  ГАРНИЗОН-7", hx, hy + 44, TacUi.ACCENT_WARN, false);
        g.fill(hx, hy + 56, hx + 248, hy + 57, TacUi.BORDER_MID);

        // Bottom info bar
        g.fill(0, height - 20, width, height, 0xCC090E0B);
        g.fill(0, height - 20, width, height - 19, TacUi.BORDER_DIM);
        String kbStatus = KeybindPreset.recentStatus();
        String leftBar = kbStatus.isEmpty()
                ? "FRONTLINE v0.14.1  ·  MC 1.20.1 / FORGE 47.4.10"
                : kbStatus;
        int leftCol = kbStatus.isEmpty() ? TacUi.TEXT_MUTED : TacUi.ACCENT_OK;
        g.drawString(font, leftBar, 12, height - 14, leftCol, false);
        String hint = "[M] Карта  ·  [MMB] Пинг  ·  [F4] Справочник  ·  [Z/X] Наклон";
        if (width > 560) {
            g.drawString(font, hint, width - font.width(hint) - 12, height - 14, TacUi.TEXT_MUTED, false);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }
}
