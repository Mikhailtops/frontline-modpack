package dev.frontline.squads;

import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.net.MapOrdersPacket;
import dev.frontline.net.MapOrdersPacket.Action;
import dev.frontline.net.MapOrdersPacket.Request;
import dev.frontline.net.MapOrdersPacket.Snapshot;
import dev.frontline.net.ModNetwork;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.network.PacketDistributor;

public final class MapOrders {
    private static final WeakHashMap<ServerPlayer, Integer> nextSnapshot = new WeakHashMap<>();
    private static final WeakHashMap<ServerPlayer, Integer> nextOrder = new WeakHashMap<>();

    private MapOrders() {}

    public static void handle(ServerPlayer player, Request request) {
        if (!supports(player)) return;
        boolean updating = request.action() == Action.SNAPSHOT;
        int now = player.getServer().getTickCount();
        var cooldown = updating ? nextSnapshot : nextOrder;
        if (now < cooldown.getOrDefault(player, 0)) return;
        cooldown.put(player, now + (updating ? 12 : 4));

        String faction = player.isSpectator() || !player.isAlive() ? null
                : FactionData.get(player.getServer()).factionOf(player.getUUID());
        String failure = updating ? null : submit(player, faction, request);
        String feedback = updating ? "" : failure != null ? failure : "Приказ принят.";
        ModNetwork.MAP_ORDERS.send(PacketDistributor.PLAYER.with(() -> player),
                snapshot(player, faction, feedback, failure == null));
    }

    public static void membershipChanged(ServerPlayer player) {
        if (supports(player)) {
            ModNetwork.MAP_ORDERS.send(PacketDistributor.PLAYER.with(() -> player), snapshot(player, null, "", true));
        }
    }

    private static boolean supports(ServerPlayer player) {
        return player.connection != null && player.connection.connection.channel() != null
                && ModNetwork.MAP_ORDERS.isRemotePresent(player.connection.connection);
    }

    static Snapshot snapshot(ServerPlayer player, String faction, String feedback, boolean accepted) {
        var level = player.serverLevel();
        if (faction == null) return new Snapshot(level.dimension().location(), 0, List.of(), feedback, accepted);
        var groups = new ArrayList<MapOrdersPacket.Group>();
        var infantry = SquadCommandManager.mapGroup(level, faction);
        if (infantry != null) groups.add(infantry);
        CombinedArmsManager.appendMapGroups(player, faction, groups);
        var definition = FactionConfig.def(faction);
        int color = definition == null ? 0 : definition.rgb();
        return new Snapshot(level.dimension().location(), color, groups, feedback, accepted);
    }

    static String submit(ServerPlayer player, String faction, Request request) {
        if (faction == null) return "Для приказа вступите во фракцию и вернитесь в бой.";
        var level = player.serverLevel();
        if (!level.dimension().location().equals(request.dimension())) return "Откройте карту текущего измерения.";
        BlockPos column = new BlockPos(request.x(), level.getMinBuildHeight(), request.z());
        if (Math.abs((long) request.x()) > 30_000_000 || Math.abs((long) request.z()) > 30_000_000
                || !level.getWorldBorder().isWithinBounds(column) || !level.hasChunkAt(column)) {
            return "Эта точка за границей или её чанк пока не загружен.";
        }
        BlockPos surface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
        if (level.isOutsideBuildHeight(surface) || surface.getY() <= level.getMinBuildHeight()) {
            return "На выбранной точке нет поверхности для приказа.";
        }
        boolean issued = MapOrdersPacket.INFANTRY.equals(request.group())
                ? SquadCommandManager.issueMapOrder(player, faction, surface, request.action())
                : CombinedArmsManager.issueMapOrder(player, faction, request.group(), surface, request.action());
        return issued ? null : "Отряд недоступен для приказа или выгружен.";
    }
}
