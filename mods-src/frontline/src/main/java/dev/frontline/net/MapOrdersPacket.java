package dev.frontline.net;

import dev.frontline.client.ClientMapOrders;
import dev.frontline.squads.MapOrders;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

public final class MapOrdersPacket {
    public static final int MAX_GROUPS = 48;
    public static final UUID INFANTRY = new UUID(0, 0);

    private MapOrdersPacket() {}

    public enum Action { SNAPSHOT, MOVE, ATTACK_MOVE, HOLD }

    public record Group(UUID id, SyncUnitMarkersPacket.Kind kind, BlockPos position, int size, BlockPos target) {}

    public record Request(Action action, UUID group, ResourceLocation dimension, int x, int z) {
        public static Request snapshot() { return new Request(Action.SNAPSHOT, null, null, 0, 0); }

        public static void encode(Request packet, FriendlyByteBuf buffer) {
            buffer.writeEnum(packet.action);
            if (packet.action != Action.SNAPSHOT) {
                buffer.writeUUID(packet.group);
                buffer.writeResourceLocation(packet.dimension);
                buffer.writeVarInt(packet.x);
                buffer.writeVarInt(packet.z);
            }
        }

        public static Request decode(FriendlyByteBuf buffer) {
            Action action = buffer.readEnum(Action.class);
            return action == Action.SNAPSHOT ? snapshot() : new Request(action, buffer.readUUID(),
                    buffer.readResourceLocation(), buffer.readVarInt(), buffer.readVarInt());
        }

        public static void handle(Request packet, Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> {
                if (ctx.getSender() != null) MapOrders.handle(ctx.getSender(), packet);
            });
            ctx.setPacketHandled(true);
        }
    }

    public record Snapshot(ResourceLocation dimension, int color, List<Group> groups, String feedback, boolean accepted) {
        public Snapshot { groups = List.copyOf(groups); }

        public static void encode(Snapshot packet, FriendlyByteBuf buffer) {
            buffer.writeResourceLocation(packet.dimension);
            buffer.writeInt(packet.color);
            buffer.writeUtf(packet.feedback, 160);
            buffer.writeBoolean(packet.accepted);
            buffer.writeCollection(packet.groups, (out, group) -> {
                out.writeUUID(group.id());
                out.writeEnum(group.kind());
                out.writeBlockPos(group.position());
                out.writeVarInt(group.size());
                out.writeBoolean(group.target() != null);
                if (group.target() != null) out.writeBlockPos(group.target());
            });
        }

        public static Snapshot decode(FriendlyByteBuf buffer) {
            var dimension = buffer.readResourceLocation();
            int color = buffer.readInt();
            String feedback = buffer.readUtf(160);
            boolean accepted = buffer.readBoolean();
            var groups = buffer.readCollection(FriendlyByteBuf.limitValue(ArrayList<Group>::new, MAX_GROUPS), in ->
                    new Group(in.readUUID(), in.readEnum(SyncUnitMarkersPacket.Kind.class), in.readBlockPos(),
                            in.readVarInt(), in.readBoolean() ? in.readBlockPos() : null));
            return new Snapshot(dimension, color, groups, feedback, accepted);
        }

        public static void handle(Snapshot packet, Supplier<NetworkEvent.Context> context) {
            var ctx = context.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientMapOrders.update(packet)));
            ctx.setPacketHandled(true);
        }
    }
}
