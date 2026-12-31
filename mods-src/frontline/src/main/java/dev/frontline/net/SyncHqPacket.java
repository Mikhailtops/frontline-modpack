package dev.frontline.net;

import dev.frontline.client.ClientHq;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record SyncHqPacket(boolean openScreen, BlockPos consolePos, String factionId, String factionName,
                           boolean signalActive, long treasury, long controlPoints, int techTier,
                           int garageLevel, int barracksLevel, int commsLevel,
                           int activeGuards, int maxGuards, boolean hasHq) {
    public static void encode(SyncHqPacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.openScreen);
        b.writeBlockPos(p.consolePos);
        b.writeUtf(p.factionId == null ? "" : p.factionId, 32);
        b.writeUtf(p.factionName == null ? "" : p.factionName, 64);
        b.writeBoolean(p.signalActive);
        b.writeLong(p.treasury);
        b.writeLong(p.controlPoints);
        b.writeVarInt(p.techTier);
        b.writeVarInt(p.garageLevel);
        b.writeVarInt(p.barracksLevel);
        b.writeVarInt(p.commsLevel);
        b.writeVarInt(p.activeGuards);
        b.writeVarInt(p.maxGuards);
        b.writeBoolean(p.hasHq);
    }

    public static SyncHqPacket decode(FriendlyByteBuf b) {
        return new SyncHqPacket(
                b.readBoolean(), b.readBlockPos(), b.readUtf(32), b.readUtf(64),
                b.readBoolean(), b.readLong(), b.readLong(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readBoolean());
    }

    public static void handle(SyncHqPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientHq.receive(pkt)));
        ctx.get().setPacketHandled(true);
    }
}
