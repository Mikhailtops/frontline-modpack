package dev.frontline.net;

import dev.frontline.client.ClientTerminal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public record SyncTerminalPacket(boolean openScreen, String factionName, boolean signalActive,
                                 long treasury, long controlPoints, long walletCredits,
                                 int techTier, String nextTechLabel, List<Entry> entries) {
    public record Entry(String id, String label, int cost, boolean vehicle, int minTier, int cooldownSec, int remainingSec, double trend) {}

    public static void encode(SyncTerminalPacket p, FriendlyByteBuf buf) {
        buf.writeBoolean(p.openScreen);
        buf.writeUtf(p.factionName, 64);
        buf.writeBoolean(p.signalActive);
        buf.writeLong(p.treasury);
        buf.writeLong(p.controlPoints);
        buf.writeLong(p.walletCredits);
        buf.writeVarInt(p.techTier);
        buf.writeUtf(p.nextTechLabel == null ? "" : p.nextTechLabel, 96);
        buf.writeVarInt(p.entries.size());
        for (Entry e : p.entries) {
            buf.writeUtf(e.id, 64);
            buf.writeUtf(e.label, 96);
            buf.writeVarInt(e.cost);
            buf.writeBoolean(e.vehicle);
            buf.writeVarInt(e.minTier).writeVarInt(e.cooldownSec).writeVarInt(e.remainingSec).writeDouble(e.trend);
        }
    }

    public static SyncTerminalPacket decode(FriendlyByteBuf buf) {
        boolean open = buf.readBoolean();
        String fname = buf.readUtf(64);
        boolean sig = buf.readBoolean();
        long tr = buf.readLong();
        long cp = buf.readLong();
        long wc = buf.readLong();
        int tier = buf.readVarInt();
        String next = buf.readUtf(96);
        int n = buf.readVarInt();
        List<Entry> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new Entry(buf.readUtf(64), buf.readUtf(96), buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readDouble()));
        }
        return new SyncTerminalPacket(open, fname, sig, tr, cp, wc, tier, next, list);
    }

    public static void handle(SyncTerminalPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientTerminal.receive(pkt)));
        ctx.get().setPacketHandled(true);
    }
}
