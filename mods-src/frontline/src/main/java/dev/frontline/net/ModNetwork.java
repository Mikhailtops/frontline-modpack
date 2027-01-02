package dev.frontline.net;

import dev.frontline.Frontline;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

public final class ModNetwork {
    private static final String PROTOCOL = "2";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Frontline.ID, "main"),
            () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
    public static final SimpleChannel UNIT_MARKERS = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Frontline.ID, "unit_markers"),
            () -> "1", ModNetwork::acceptMarkerChannel, ModNetwork::acceptMarkerChannel);
    public static final SimpleChannel MAP_ORDERS = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(Frontline.ID, "map_orders"),
            () -> "1", ModNetwork::acceptMarkerChannel, ModNetwork::acceptMarkerChannel);

    private ModNetwork() {}

    private static boolean acceptMarkerChannel(String version) {
        return "1".equals(version) || NetworkRegistry.ABSENT.version().equals(version);
    }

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
        CHANNEL.registerMessage(id++, OperationsPacket.Request.class, OperationsPacket.Request::encode,
                OperationsPacket.Request::decode, OperationsPacket.Request::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(id, OperationsPacket.State.class, OperationsPacket.State::encode,
                OperationsPacket.State::decode, OperationsPacket.State::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        UNIT_MARKERS.registerMessage(0, SyncUnitMarkersPacket.class,
                SyncUnitMarkersPacket::encode, SyncUnitMarkersPacket::decode, SyncUnitMarkersPacket::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        MAP_ORDERS.registerMessage(0, MapOrdersPacket.Request.class,
                MapOrdersPacket.Request::encode, MapOrdersPacket.Request::decode, MapOrdersPacket.Request::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        MAP_ORDERS.registerMessage(1, MapOrdersPacket.Snapshot.class,
                MapOrdersPacket.Snapshot::encode, MapOrdersPacket.Snapshot::decode, MapOrdersPacket.Snapshot::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }
}
