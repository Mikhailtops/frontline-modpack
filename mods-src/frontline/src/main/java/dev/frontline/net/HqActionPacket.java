package dev.frontline.net;

import dev.frontline.hq.HqBuildingsManager;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public record HqActionPacket(String action, BlockPos consolePos) {
    public static void encode(HqActionPacket p, FriendlyByteBuf b) {
        b.writeUtf(p.action, 64);
        b.writeBlockPos(p.consolePos);
    }

    public static HqActionPacket decode(FriendlyByteBuf b) {
        return new HqActionPacket(b.readUtf(64), b.readBlockPos());
    }

    public static void handle(HqActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                HqBuildingsManager.handleAction(sender, pkt.action, pkt.consolePos);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
