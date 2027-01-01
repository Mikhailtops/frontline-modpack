package dev.frontline.net;

import dev.frontline.client.ClientZones;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record SyncZonesPacket(List<Zone> zones) {
    public static final byte KIND_HQ = 0;
    public static final byte KIND_POINT = 1;
    public static final byte KIND_RADIO = 2;
    public static final byte KIND_EVENT = 3;

    public record Zone(String id, String label, String dimension, int chunkX, int chunkZ,
                       int radiusChunks, int rgb, byte kind) {}

    public static void encode(SyncZonesPacket pkt, FriendlyByteBuf buf) {
        buf.writeVarInt(pkt.zones.size());
        for (Zone z : pkt.zones) {
            buf.writeUtf(z.id, 128);
            buf.writeUtf(z.label, 128);
            buf.writeUtf(z.dimension, 128);
            buf.writeVarInt(z.chunkX);
            buf.writeVarInt(z.chunkZ);
            buf.writeVarInt(z.radiusChunks);
            buf.writeInt(z.rgb);
            buf.writeByte(z.kind);
        }
    }

    public static SyncZonesPacket decode(FriendlyByteBuf buf) {
        int n = buf.readVarInt();
        List<Zone> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new Zone(
                    buf.readUtf(128), buf.readUtf(128), buf.readUtf(128),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readInt(), buf.readByte()));
        }
        return new SyncZonesPacket(list);
    }

    public static void handle(SyncZonesPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientZones.update(pkt.zones)));
        ctx.get().setPacketHandled(true);
    }
}
