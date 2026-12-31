package dev.frontline.client;

import dev.frontline.net.SyncTerminalPacket;
import net.minecraft.client.Minecraft;

public final class ClientTerminal {
    private static SyncTerminalPacket last;

    private ClientTerminal() {}

    public static void receive(SyncTerminalPacket pkt) {
        last = pkt;
        Minecraft mc = Minecraft.getInstance();
        if (pkt.openScreen()) {
            mc.setScreen(new TerminalScreen(pkt));
        } else if (mc.screen instanceof TerminalScreen screen) {
            screen.refresh(pkt);
        }
    }

    public static SyncTerminalPacket last() {
        return last;
    }

    public static void clear() {
        last = null;
    }
}
