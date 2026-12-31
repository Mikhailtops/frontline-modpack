package dev.frontline.net;

import dev.frontline.client.ClientCommand;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record SyncCommandPacket(boolean openScreen, String factionId, String factionName,
                                String currentOrder, int mySquad,
                                int zkCount, int vfCount, int sdCount, int g7Count,
                                int zkVeh, int vfVeh, int sdVeh, int g7Veh) {
    public static void encode(SyncCommandPacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.openScreen);
        b.writeUtf(p.factionId == null ? "" : p.factionId, 32);
        b.writeUtf(p.factionName == null ? "" : p.factionName, 64);
        b.writeUtf(p.currentOrder == null ? "—" : p.currentOrder, 24);
        b.writeVarInt(p.mySquad);
        b.writeVarInt(p.zkCount); b.writeVarInt(p.vfCount); b.writeVarInt(p.sdCount); b.writeVarInt(p.g7Count);
        b.writeVarInt(p.zkVeh); b.writeVarInt(p.vfVeh); b.writeVarInt(p.sdVeh); b.writeVarInt(p.g7Veh);
    }

    public static SyncCommandPacket decode(FriendlyByteBuf b) {
        return new SyncCommandPacket(
                b.readBoolean(), b.readUtf(32), b.readUtf(64), b.readUtf(24), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                b.readVarInt(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }

    public static void handle(SyncCommandPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientCommand.receive(pkt)));
        ctx.get().setPacketHandled(true);
    }
}
