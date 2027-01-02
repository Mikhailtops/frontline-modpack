package dev.frontline.net;

import dev.frontline.client.OperationsScreen;
import dev.frontline.field.Operations;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public final class OperationsPacket {
    private OperationsPacket() {}

    public enum Panel { RADIO, BARRACKS, GARAGE, POINT, CONTRACTS, FIELD, COMMAND, HUD, SELL }

    public record Row(String label, String detail, String action, String argument, boolean enabled) {
        public Row(String label, String detail) { this(label, detail, "", "", false); }
    }

    public record Request(Panel panel, BlockPos pos, String action, String argument) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeEnum(panel).writeBlockPos(pos).writeUtf(action, 32).writeUtf(argument, 128);
        }

        public static Request decode(FriendlyByteBuf buf) {
            return new Request(buf.readEnum(Panel.class), buf.readBlockPos(), buf.readUtf(32), buf.readUtf(128));
        }

        public void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                if (ctx.getSender() != null) Operations.handle(ctx.getSender(), this);
            });
            ctx.setPacketHandled(true);
        }
    }

    public record State(Panel panel, BlockPos pos, boolean open, String summary, List<Row> rows) {
        public void encode(FriendlyByteBuf buf) {
            buf.writeEnum(panel).writeBlockPos(pos);
            buf.writeBoolean(open);
            buf.writeUtf(summary, 512);
            buf.writeCollection(rows, (b, r) -> b.writeUtf(r.label, 160).writeUtf(r.detail, 256)
                    .writeUtf(r.action, 32).writeUtf(r.argument, 128).writeBoolean(r.enabled));
        }

        public static State decode(FriendlyByteBuf buf) {
            return new State(buf.readEnum(Panel.class), buf.readBlockPos(), buf.readBoolean(), buf.readUtf(512),
                    buf.readList(b -> new Row(b.readUtf(160), b.readUtf(256), b.readUtf(32), b.readUtf(128), b.readBoolean())));
        }

        public void handle(Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> OperationsScreen.receive(this)));
            ctx.setPacketHandled(true);
        }
    }
}
