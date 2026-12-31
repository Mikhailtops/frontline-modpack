package dev.frontline.client;

import dev.frontline.net.SyncHqPacket;
import net.minecraft.client.Minecraft;

public final class ClientHq {
    private static SyncHqPacket last;

    private ClientHq() {}

    public static void receive(SyncHqPacket pkt) {
        last = pkt;
        Minecraft mc = Minecraft.getInstance();
        if (pkt.openScreen()) {
            mc.setScreen(new HqScreen(pkt));
        } else if (mc.screen instanceof HqScreen screen) {
            screen.refresh(pkt);
        }
    }

    public static void clear() {
        last = null;
    }

    public static SyncHqPacket last() {
        return last;
    }
}
