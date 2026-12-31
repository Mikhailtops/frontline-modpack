package dev.frontline.net;

import dev.frontline.Frontline;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Frontline.ID, "main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);

    private ModNetwork() {}

    public static void init() {
        int id = 0;
        CHANNEL.registerMessage(id++, SyncZonesPacket.class,
                SyncZonesPacket::encode, SyncZonesPacket::decode, SyncZonesPacket::handle);
        CHANNEL.registerMessage(id++, SyncTerminalPacket.class,
                SyncTerminalPacket::encode, SyncTerminalPacket::decode, SyncTerminalPacket::handle);
        CHANNEL.registerMessage(id++, TerminalOrderPacket.class,
                TerminalOrderPacket::encode, TerminalOrderPacket::decode, TerminalOrderPacket::handle);
        CHANNEL.registerMessage(id++, SyncHqPacket.class,
                SyncHqPacket::encode, SyncHqPacket::decode, SyncHqPacket::handle);
        CHANNEL.registerMessage(id++, HqActionPacket.class,
                HqActionPacket::encode, HqActionPacket::decode, HqActionPacket::handle);
        CHANNEL.registerMessage(id++, SyncCommandPacket.class,
                SyncCommandPacket::encode, SyncCommandPacket::decode, SyncCommandPacket::handle);
        CHANNEL.registerMessage(id++, CommandActionPacket.class,
                CommandActionPacket::encode, CommandActionPacket::decode, CommandActionPacket::handle);
    }
}
