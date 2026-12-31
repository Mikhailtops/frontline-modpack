package dev.frontline.net;

import dev.frontline.terminal.TerminalManager;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public record TerminalOrderPacket(String offerId) {
    public static void encode(TerminalOrderPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.offerId, 64);
    }

    public static TerminalOrderPacket decode(FriendlyByteBuf buf) {
        return new TerminalOrderPacket(buf.readUtf(64));
    }

    public static void handle(TerminalOrderPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender != null) {
                TerminalManager.processOrder(sender, pkt.offerId);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
