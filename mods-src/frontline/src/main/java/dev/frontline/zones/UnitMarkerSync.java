package dev.frontline.zones;

import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncUnitMarkersPacket;
import dev.frontline.net.SyncUnitMarkersPacket.Kind;
import dev.frontline.net.SyncUnitMarkersPacket.Marker;
import dev.frontline.squads.CombinedArmsManager;
import dev.frontline.squads.MapOrders;
import dev.frontline.squads.SquadCommandManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.network.PacketDistributor;

public final class UnitMarkerSync {
    private static final int INTERVAL_TICKS = 30;
    private static final String VEHICLE_FACTION = "fl_vehicle_faction";
    private static final Set<String> AIRCRAFT = Set.of(
            "superbwarfare:ah_6", "superbwarfare:mi_28", "superbwarfare:a_10a", "superbwarfare:ac_130h",
            "superbwarfare:ju_87", "superbwarfare:kirov", "superbwarfare:drone",
            "ashvehicle:f-22", "ashvehicle:f-35a", "ashvehicle:su-34",
            "skyfront:drone", "skyfront:fpv_drone", "skyfront:thermal_drone", "skyfront:shahed", "skyfront:bayraktar");
    private static final Set<String> HEAVY_VEHICLES = Set.of(
            "superbwarfare:t_90a", "superbwarfare:m_1a_2", "superbwarfare:ztz_99a", "superbwarfare:yx_100",
            "superbwarfare:prism_tank", "superbwarfare:plz_05", "superbwarfare:fh_77bw",
            "ashvehicle:tos", "ashvehicle:pa_pantsir");

    private UnitMarkerSync() {}

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.getServer().getTickCount() % INTERVAL_TICKS != 0) return;
        MinecraftServer server = event.getServer();
        List<ServerPlayer> recipients = server.getPlayerList().getPlayers().stream()
                .filter(UnitMarkerSync::supportsMarkers).toList();
        if (recipients.isEmpty()) return;

        FactionData factions = FactionData.get(server);
        Set<String> activeFactions = new HashSet<>();
        for (ServerPlayer player : recipients) {
            String faction = factions.factionOf(player.getUUID());
            if (faction != null) activeFactions.add(faction);
        }
        Map<String, SyncUnitMarkersPacket> snapshots = collect(server, activeFactions);
        for (ServerPlayer player : recipients) send(player, packetFor(player, snapshots));
    }

    private static boolean supportsMarkers(ServerPlayer player) {
        if (player.connection == null) return false;
        var connection = player.connection.connection;
        return connection.channel() != null && ModNetwork.UNIT_MARKERS.isRemotePresent(connection);
    }

    public static void membershipChanged(ServerPlayer player) {
        if (supportsMarkers(player)) send(player, SyncUnitMarkersPacket.EMPTY);
        MapOrders.membershipChanged(player);
    }

    private static void send(ServerPlayer player, SyncUnitMarkersPacket packet) {
        ModNetwork.UNIT_MARKERS.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    static SyncUnitMarkersPacket packetFor(ServerPlayer player, Map<String, SyncUnitMarkersPacket> snapshots) {
        String faction = FactionData.get(player.serverLevel().getServer()).factionOf(player.getUUID());
        return faction == null ? SyncUnitMarkersPacket.EMPTY : snapshots.getOrDefault(faction, SyncUnitMarkersPacket.EMPTY);
    }

    static Map<String, SyncUnitMarkersPacket> collect(MinecraftServer server, Set<String> activeFactions) {
        if (activeFactions.isEmpty()) return Map.of();
        Map<String, List<Marker>> markers = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            ResourceLocation dimension = level.dimension().location();
            for (Entity entity : level.getAllEntities()) {
                if (!entity.isAlive()) continue;
                Set<String> tags = entity.getTags();
                ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                String faction = taggedFaction(tags, SquadCommandManager.VEH_TAG_PREFIX);
                Kind kind;
                if (faction != null) {
                    String assigned = entity.getPersistentData().getString(VEHICLE_FACTION);
                    if (!assigned.isEmpty() && !faction.equals(assigned)) continue;
                    kind = vehicleKind(type.toString());
                } else if (entity instanceof Mob) {
                    faction = taggedFaction(tags, HqBuildingsManager.GUARD_TAG_PREFIX);
                    if (faction == null) faction = taggedFaction(tags, SquadCommandManager.INFANTRY_TAG_PREFIX);
                    if (faction != null || type.getNamespace().equals("sbwnpc")) {
                        String assigned = CombinedArmsManager.factionOf(entity);
                        if (faction != null && assigned != null && !faction.equals(assigned)) continue;
                        if (faction == null) faction = assigned;
                    }
                    kind = Kind.INF;
                } else {
                    continue;
                }
                if (faction == null || !activeFactions.contains(faction)) continue;
                BlockPos pos = entity.blockPosition();
                markers.computeIfAbsent(faction, ignored -> new ArrayList<>())
                        .add(new Marker(dimension, pos.getX(), pos.getZ(), kind));
            }
        }
        Map<String, SyncUnitMarkersPacket> snapshots = new HashMap<>();
        markers.forEach((faction, entries) -> {
            var def = FactionConfig.def(faction);
            if (def != null) snapshots.put(faction, new SyncUnitMarkersPacket(def.rgb(), entries));
        });
        return snapshots;
    }

    private static String taggedFaction(Set<String> tags, String prefix) {
        String faction = null;
        for (String tag : tags) {
            if (!tag.startsWith(prefix)) continue;
            if (faction != null) return null;
            faction = tag.substring(prefix.length());
        }
        return faction;
    }

    private static Kind vehicleKind(String id) {
        if (AIRCRAFT.contains(id)) return Kind.AIR;
        if (HEAVY_VEHICLES.contains(id)) return Kind.TANK;
        return Kind.APC;
    }
}
