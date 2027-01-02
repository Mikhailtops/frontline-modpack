package dev.frontline.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.frontline.net.OperationsPacket.Panel;
import dev.frontline.net.OperationsPacket.State;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.fml.loading.FMLPaths;

public final class FrontlineHudOverlay {
    static final KeyMapping KEY = new KeyMapping("key.frontline.hud", InputConstants.UNKNOWN.getValue(), "key.categories.frontline");
    static State state;
    private static boolean enabled = true;
    private static boolean right;
    private static int ticks;

    private FrontlineHudOverlay() {}

    static void load() {
        var path = FMLPaths.CONFIGDIR.get().resolve("frontline-hud.txt");
        if (!Files.isRegularFile(path)) return;
        try {
            var lines = Files.readAllLines(path);
            enabled = lines.isEmpty() || !lines.get(0).equals("false");
            right = lines.size() > 1 && lines.get(1).equals("right");
        } catch (IOException ignored) {}
    }

    private static void save() {
        try {
            Files.writeString(FMLPaths.CONFIGDIR.get().resolve("frontline-hud.txt"), enabled + "\n" + (right ? "right" : "left"));
        } catch (IOException ignored) {}
    }

    private static void toggle() {
        enabled = !enabled;
        save();
        Minecraft.getInstance().gui.setOverlayMessage(Component.literal(enabled ? "HUD Frontline включён" : "HUD Frontline выключен"), false);
    }

    static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flhud")
                .executes(ctx -> { toggle(); return 1; })
                .then(Commands.literal("left").executes(ctx -> { right = false; save(); return 1; }))
                .then(Commands.literal("right").executes(ctx -> { right = true; save(); return 1; })));
    }

    static void tick(Minecraft minecraft) {
        while (KEY.consumeClick()) toggle();
        if (!enabled || minecraft.player == null || minecraft.getConnection() == null) return;
        if (++ticks % 40 == 0) OperationsScreen.request(Panel.HUD, BlockPos.ZERO, "", "");
    }

    static void render(RenderGuiOverlayEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!enabled || mc.options.hideGui || mc.screen != null || state == null || state.summary().isBlank()
                || !event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) return;
        int w = Math.min(216, event.getWindow().getGuiScaledWidth() / 2);
        int x = right ? event.getWindow().getGuiScaledWidth() - w - 8 : 8;
        var g = event.getGuiGraphics();
        g.fill(x, 8, x + w, 46, 0xBB101812);
        g.drawString(mc.font, mc.font.plainSubstrByWidth(state.summary(), w - 12), x + 6, 12, TacUi.ACCENT_OK, false);
        for (int i = 0; i < Math.min(2, state.rows().size()); i++) {
            var row = state.rows().get(i);
            String text = row.label() + (row.detail().isEmpty() ? "" : " · " + row.detail());
            g.drawString(mc.font, mc.font.plainSubstrByWidth(text, w - 12), x + 6, 23 + i * 10, TacUi.TEXT_MAIN, false);
        }
    }
}
