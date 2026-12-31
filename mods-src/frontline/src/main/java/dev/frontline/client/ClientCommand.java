package dev.frontline.client;

import dev.frontline.net.SyncCommandPacket;
import net.minecraft.client.Minecraft;

public final class ClientCommand {
    private static SyncCommandPacket last;

    private ClientCommand() {}

    public static void receive(SyncCommandPacket pkt) {
        last = pkt;
        Minecraft mc = Minecraft.getInstance();
        if (pkt.openScreen()) {
            mc.setScreen(new CommandScreen(pkt));
        } else if (mc.screen instanceof CommandScreen screen) {
            screen.refresh(pkt);
        }
    }

    public static void clear() { last = null; }
    public static SyncCommandPacket last() { return last; }
}
