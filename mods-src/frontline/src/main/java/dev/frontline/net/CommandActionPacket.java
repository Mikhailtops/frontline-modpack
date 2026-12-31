package dev.frontline.net;

import dev.frontline.squads.SquadCommandManager;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

public record CommandActionPacket(String action) {
    public static void encode(CommandActionPacket p, FriendlyByteBuf b) {
        b.writeUtf(p.action, 24);
    }

    public static CommandActionPacket decode(FriendlyByteBuf b) {
        return new CommandActionPacket(b.readUtf(24));
    }

    public static void handle(CommandActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp != null) SquadCommandManager.handleAction(sp, pkt.action);
        });
        ctx.get().setPacketHandled(true);
    }
}
