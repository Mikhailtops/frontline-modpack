package dev.frontline.zones;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.contracts.ContractManager;
import dev.frontline.events.EventManager;
import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.garrison.GarrisonConfig;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncZonesPacket;
import dev.frontline.radio.RadioTowerData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import org.joml.Vector3f;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.network.PacketDistributor;

public final class ControlPointManager extends SavedData {
    private static final String NAME = "frontline_control_points";

    public static final class PointState {
        public String id;
        public ResourceLocation dimension;
        public BlockPos pos;
        public String ownerFaction = "";
        public String capturingFaction = "";
        public int progressTicks = 0;
    }

    private final Map<String, PointState> points = new HashMap<>();
    private int secondTick = 0;
    private int incomeCounter = 0;

    public static ControlPointManager get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(ControlPointManager::load, ControlPointManager::new, NAME);
    }

    public Map<String, PointState> allStates() {
        return points;
    }

    public static void started(ServerStartedEvent event) {
        ControlPointConfig.load();
    }

    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncTo(player);
        }
    }

    public static void syncAll(MinecraftServer server) {
        SyncZonesPacket pkt = buildPacket(server);
        ModNetwork.CHANNEL.send(PacketDistributor.ALL.noArg(), pkt);
    }

    public static void syncTo(ServerPlayer player) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), buildPacket(player.getServer()));
    }

    private static SyncZonesPacket buildPacket(MinecraftServer server) {
        List<SyncZonesPacket.Zone> out = new ArrayList<>();
        FactionData fdata = FactionData.get(server);
        // 1. HQ cores
        for (FactionData.FactionState st : fdata.allStates().values()) {
            if (st.hqCenter != null && st.hqDimension != null) {
                FactionConfig.FactionDef def = FactionConfig.def(st.id);
                int rgb = def != null ? def.rgb() : 0x3B82F6;
                out.add(new SyncZonesPacket.Zone(
                        "hq:" + st.id, "Штаб: " + fdata.displayName(st.id), st.hqDimension.toString(),
                        st.hqCenter.getX() >> 4, st.hqCenter.getZ() >> 4,
                        Math.max(1, (st.hqRadius + 15) >> 4), rgb, SyncZonesPacket.KIND_HQ));
            }
        }
        // 2. Control points
        ControlPointManager mgr = get(server);
        for (PointState ps : mgr.points.values()) {
            if (ps.pos == null || ps.dimension == null) continue;
            ControlPointConfig.PointDef def = ControlPointConfig.def(ps.id);
            FactionConfig.FactionDef ownerDef = FactionConfig.def(ps.ownerFaction);
            int rgb = ownerDef != null ? ownerDef.rgb() : 0xF59E0B;
            int radiusBlocks = ControlPointConfig.get().captureRadiusBlocks;
            out.add(new SyncZonesPacket.Zone(
                    "cp:" + ps.id,
                    (def != null ? def.displayName : ps.id) + (ps.ownerFaction.isBlank() ? " (нейтральная)" : " [" + fdata.displayName(ps.ownerFaction) + "]"),
                    ps.dimension.toString(),
                    ps.pos.getX() >> 4, ps.pos.getZ() >> 4,
                    Math.max(1, (radiusBlocks + 15) >> 4), rgb, SyncZonesPacket.KIND_POINT));
        }
        // 3. Active radio towers
        for (ServerLevel level : server.getAllLevels()) {
            String dim = level.dimension().location().toString();
            for (var e : RadioTowerData.raw(level).entrySet()) {
                RadioTowerData.Tower t = e.getValue();
                if (!t.active()) continue;
                BlockPos p = BlockPos.of(e.getKey());
                int r = RadioTowerData.radiusAt(p);
                FactionConfig.FactionDef fdef = FactionConfig.def(t.factionId);
                int rgb = fdef != null ? fdef.rgb() : 0x06B6D4;
                out.add(new SyncZonesPacket.Zone(
                        "rt:" + p.asLong(), "Радиопокрытие", dim,
                        p.getX() >> 4, p.getZ() >> 4,
                        Math.max(1, (r + 15) >> 4), rgb, SyncZonesPacket.KIND_RADIO));
            }
        }
        var event = EventManager.zone(server);
        if (event != null) out.add(event);
        return new SyncZonesPacket(out);
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        ControlPointManager mgr = get(server);
        if (++mgr.secondTick < 20) return;
        mgr.secondTick = 0;

        int captureRadius = ControlPointConfig.get().captureRadiusBlocks;
        int captureNeedSec = Math.max(5, ControlPointConfig.get().captureTimeSeconds);
        int incomeInterval = Math.max(10, ControlPointConfig.get().tickIncomeIntervalSeconds);
        FactionData fdata = FactionData.get(server);
        boolean sync = false;

        for (PointState ps : mgr.points.values()) {
            if (ps.pos == null || ps.dimension == null) continue;
            // Tall colored smoke flare beacon on every placed control point!
            ServerLevel pLvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, ps.dimension));
            if (pLvl != null && pLvl.hasChunkAt(ps.pos)) {
                FactionConfig.FactionDef oDef = FactionConfig.def(ps.ownerFaction);
                int rgb = oDef != null ? oDef.rgb() : 0xD1D5DB;
                var dust = new DustParticleOptions(new Vector3f(
                        ((rgb >> 16) & 0xFF) / 255.0f, ((rgb >> 8) & 0xFF) / 255.0f, (rgb & 0xFF) / 255.0f), 2.4f);
                pLvl.sendParticles(dust, ps.pos.getX() + 0.5, ps.pos.getY() + 2.0, ps.pos.getZ() + 0.5,
                        6, 0.35, 8.0, 0.35, 0.02);
            }
            String present = findSoleFactionInRadius(server, fdata, ps, captureRadius);
            if (present == null || present.equals(ps.ownerFaction)) {
                if (ps.progressTicks > 0) {
                    ps.progressTicks = Math.max(0, ps.progressTicks - 1);
                    mgr.setDirty();
                }
                continue;
            }
            if (!present.equals(ps.capturingFaction)) {
                ps.capturingFaction = present;
                ps.progressTicks = 1;
                if (pLvl != null) {
                    pLvl.playSound(null, ps.pos, SoundEvents.RAID_HORN.value(), SoundSource.BLOCKS, 2.5f, 1.0f);
                }
                ControlPointConfig.PointDef cdef = ControlPointConfig.def(ps.id);
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("§6[ТРЕВОГА] Начался захват точки «" + (cdef != null ? cdef.displayName : ps.id)
                                + "» фракцией «" + fdata.displayName(present) + "»!"), false);
            } else {
                ps.progressTicks++;
            }
            mgr.setDirty();
            if (ps.progressTicks >= captureNeedSec) {
                ps.ownerFaction = present;
                ps.capturingFaction = "";
                ps.progressTicks = 0;
                ControlPointConfig.PointDef def = ControlPointConfig.def(ps.id);
                String pName = def != null ? def.displayName : ps.id;
                ContractManager.controlPointCaptured(server, present);
                server.getPlayerList().broadcastSystemMessage(
                        Component.literal("§e[ТОЧКА] Фракция «" + fdata.displayName(present) + "» захватила: §f" + pName),
                        false);
                sync = true;
            }
        }

        if (++mgr.incomeCounter >= incomeInterval) {
            mgr.incomeCounter = 0;
            var online = fdata.onlineFactions(server);
            for (PointState ps : mgr.points.values()) {
                if (!online.contains(ps.ownerFaction)) continue;
                ControlPointConfig.PointDef def = ControlPointConfig.def(ps.id);
                if (def == null) continue;
                if (def.incomeCredits > 0) fdata.addTreasury(ps.ownerFaction, def.incomeCredits);
                if (def.controlPointsPerTick > 0) fdata.addControlPoints(ps.ownerFaction, def.controlPointsPerTick);
                if (def.fuelMinutesPerTick > 0) RadioTowerData.addFuelToFaction(server, ps.ownerFaction, def.fuelMinutesPerTick);
            }
        }

        if (sync) syncAll(server);
    }

    private static String findSoleFactionInRadius(MinecraftServer server, FactionData fdata, PointState ps, int r) {
        var present = new TreeSet<String>();
        double rSq = (double) r * r;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!p.isAlive() || p.isSpectator() || !p.level().dimension().location().equals(ps.dimension)) continue;
            double dx = p.getX() - ps.pos.getX();
            double dz = p.getZ() - ps.pos.getZ();
            if (dx * dx + dz * dz > rSq) continue;
            String fac = fdata.factionOf(p.getUUID());
            if (fac == null) continue;
            if (ps.ownerFaction != null && !ps.ownerFaction.isBlank()
                    && fdata.relation(fac, ps.ownerFaction) != FactionData.Relation.WAR) return null;
            present.add(fac);
        }
        if (present.isEmpty()) return null;
        for (String a : present) {
            for (String b : present.tailSet(a, false)) {
                if (fdata.relation(a, b) != FactionData.Relation.ALLY) return null;
            }
        }
        return ps.capturingFaction != null && present.contains(ps.capturingFaction) ? ps.capturingFaction : present.first();
    }

    public static int airstrikeDiscountPercent(MinecraftServer server, String factionId) {
        if (factionId == null || factionId.isBlank()) return 0;
        int best = 0;
        for (PointState ps : get(server).points.values()) {
            if (factionId.equalsIgnoreCase(ps.ownerFaction)) {
                ControlPointConfig.PointDef def = ControlPointConfig.def(ps.id);
                if (def != null) best = Math.max(best, def.unlocksAirstrikeDiscountPercent);
            }
        }
        return best;
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flpoint")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                .then(Commands.literal("set")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> set(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("capture")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .then(Commands.argument("faction", StringArgumentType.word())
                                        .executes(ctx -> capture(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"),
                                                StringArgumentType.getString(ctx, "faction"))))))
                .then(Commands.literal("clear")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> clear(ctx.getSource(), StringArgumentType.getString(ctx, "id"))))));
    }

    private static int list(CommandSourceStack src) {
        ControlPointManager mgr = get(src.getServer());
        FactionData fdata = FactionData.get(src.getServer());
        src.sendSuccess(() -> Component.literal("§6=== Контрольные точки ==="), false);
        for (ControlPointConfig.PointDef def : ControlPointConfig.all()) {
            PointState ps = mgr.points.get(def.id.toLowerCase());
            if (ps == null || ps.pos == null) {
                src.sendSuccess(() -> Component.literal("§7" + def.id + " (" + def.displayName + "): не размещена"), false);
            } else {
                String owner = ps.ownerFaction.isBlank() ? "нейтральная" : fdata.displayName(ps.ownerFaction);
                src.sendSuccess(() -> Component.literal("§e" + def.id + "§r (" + def.displayName + ") @ "
                        + ps.pos.toShortString() + " | владелец: §a" + owner), false);
            }
        }
        return 1;
    }

    private static int set(CommandSourceStack src, String id) {
        ControlPointConfig.PointDef def = ControlPointConfig.def(id);
        if (def == null) {
            src.sendFailure(Component.literal("Неизвестная точка. Доступны: center, depot, factory, bridge, airfield"));
            return 0;
        }
        ControlPointManager mgr = get(src.getServer());
        PointState ps = mgr.points.computeIfAbsent(def.id.toLowerCase(), k -> new PointState());
        ps.id = def.id.toLowerCase();
        ps.dimension = src.getLevel().dimension().location();
        ps.pos = BlockPos.containing(src.getPosition()).immutable();
        String startOwner = GarrisonConfig.get().startingControlPointsOwner;
        if ((ps.ownerFaction == null || ps.ownerFaction.isBlank()) && startOwner != null && !startOwner.isBlank()) {
            ps.ownerFaction = startOwner.toLowerCase();
        }
        mgr.setDirty();
        syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("§aТочка «" + def.displayName + "» размещена на " + ps.pos.toShortString()), true);
        return 1;
    }

    private static int capture(CommandSourceStack src, String id, String faction) {
        ControlPointManager mgr = get(src.getServer());
        PointState ps = mgr.points.get(id.toLowerCase());
        if (ps == null) {
            src.sendFailure(Component.literal("Точка не размещена: " + id));
            return 0;
        }
        ps.ownerFaction = faction.toLowerCase();
        ps.capturingFaction = "";
        ps.progressTicks = 0;
        mgr.setDirty();
        syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("§aТочка " + id + " передана фракции " + faction), true);
        return 1;
    }

    private static int clear(CommandSourceStack src, String id) {
        ControlPointManager mgr = get(src.getServer());
        if (mgr.points.remove(id.toLowerCase()) != null) {
            mgr.setDirty();
            syncAll(src.getServer());
            src.sendSuccess(() -> Component.literal("Точка удалена: " + id), true);
            return 1;
        }
        src.sendFailure(Component.literal("Точка не найдена: " + id));
        return 0;
    }

    public static ControlPointManager load(CompoundTag tag) {
        ControlPointManager mgr = new ControlPointManager();
        ListTag list = tag.getList("points", Tag.TAG_COMPOUND);
        for (Tag raw : list) {
            CompoundTag c = (CompoundTag) raw;
            PointState ps = new PointState();
            ps.id = c.getString("id");
            ps.dimension = ResourceLocation.tryParse(c.getString("dim"));
            ps.pos = BlockPos.of(c.getLong("pos"));
            ps.ownerFaction = c.getString("owner");
            ps.capturingFaction = c.getString("capturing");
            ps.progressTicks = c.getInt("progress");
            mgr.points.put(ps.id.toLowerCase(), ps);
        }
        return mgr;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (PointState ps : points.values()) {
            if (ps.pos == null || ps.dimension == null) continue;
            CompoundTag c = new CompoundTag();
            c.putString("id", ps.id);
            c.putString("dim", ps.dimension.toString());
            c.putLong("pos", ps.pos.asLong());
            c.putString("owner", ps.ownerFaction == null ? "" : ps.ownerFaction);
            c.putString("capturing", ps.capturingFaction == null ? "" : ps.capturingFaction);
            c.putInt("progress", ps.progressTicks);
            list.add(c);
        }
        tag.put("points", list);
        return tag;
    }
}
