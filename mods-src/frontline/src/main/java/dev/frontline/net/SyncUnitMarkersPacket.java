package dev.frontline.net;

import dev.frontline.client.ClientUnitMarkers;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record SyncUnitMarkersPacket(int rgb, List<Marker> markers) {
    public static final SyncUnitMarkersPacket EMPTY = new SyncUnitMarkersPacket(0, List.of());

    public enum Kind { INF, APC, TANK, AIR }

    public record Marker(ResourceLocation dimension, int x, int z, Kind kind) {}

    public SyncUnitMarkersPacket {
        markers = List.copyOf(markers);
    }

    public static void encode(SyncUnitMarkersPacket packet, FriendlyByteBuf buffer) {
        buffer.writeInt(packet.rgb);
        buffer.writeCollection(packet.markers, (out, marker) -> {
            out.writeResourceLocation(marker.dimension());
            out.writeVarInt(marker.x());
            out.writeVarInt(marker.z());
            out.writeEnum(marker.kind());
        });
    }

    public static SyncUnitMarkersPacket decode(FriendlyByteBuf buffer) {
        int rgb = buffer.readInt();
        List<Marker> markers = buffer.readCollection(ArrayList::new, in ->
                new Marker(in.readResourceLocation(), in.readVarInt(), in.readVarInt(), in.readEnum(Kind.class)));
        return new SyncUnitMarkersPacket(rgb, markers);
    }

    public static void handle(SyncUnitMarkersPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientUnitMarkers.update(packet)));
        ctx.setPacketHandled(true);
    }
}
