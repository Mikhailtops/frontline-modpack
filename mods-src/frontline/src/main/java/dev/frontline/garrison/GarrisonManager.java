package dev.frontline.garrison;

import com.mojang.logging.LogUtils;
import dev.frontline.contracts.ContractManager;
import dev.frontline.events.EventManager;
import dev.frontline.factions.FactionData;
import dev.frontline.squads.EasyNpcSpawner;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.zones.ControlPointManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.server.ServerStartedEvent;

public final class GarrisonManager {
    public static final String GARRISON_TAG = "fl_garrison7";
    private static final Random RNG = new Random();
    private static int secCounter = 0;
    private static int patrolTimer = 0;
    private static boolean missingPresetWarned = false;

    private GarrisonManager() {}

    public static void started(ServerStartedEvent event) {
        GarrisonConfig.load();
        patrolTimer = 0;
        missingPresetWarned = false;
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        GarrisonConfig.Settings cfg = GarrisonConfig.get();
        if (!cfg.enabled) return;

        if (++secCounter < 20) return;
        secCounter = 0;

        MinecraftServer server = event.getServer();
        if (server.getPlayerList().getPlayerCount() == 0) return;

        // Clean up distant Garrison-7 NPCs to protect TPS
        int active = cleanupAndCount(server, cfg.despawnDistanceBlocks);

        if (++patrolTimer < Math.max(30, cfg.patrolSpawnIntervalSeconds)) return;
        patrolTimer = 0;

        if (active >= cfg.maxActiveNpcs || !EasyNpcSpawner.available()) return;

        // Pick a placed control point (prefer ones captured by players so G-7 contests them!)
        ControlPointManager.PointState target = pickTargetPoint(server, cfg.factionId);
        if (target == null || target.pos == null) return;
        ServerLevel level = resolveLevel(server, target.dimension);
        if (level == null || !level.hasChunkAt(target.pos)) return;

        // Avoid spawning directly inside a player HQ
        if (isTooCloseToAnyHq(server, target.pos, cfg.minDistanceFromHqBlocks)) return;

        int spawned = spawnPatrolAt(level, target.pos, Math.min(cfg.patrolSize, cfg.maxActiveNpcs - active));
        if (spawned > 0) {
            FactionData fdata = FactionData.get(server);
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("§6[РАДИОПЕРЕХВАТ] Отряд «" + fdata.displayName(cfg.factionId)
                            + "» замечен в районе точки §f" + target.id + "§6!"),
                    false);
        }
    }

    private static int spawnPatrolAt(ServerLevel level, BlockPos center, int count) {
        GarrisonConfig.Settings cfg = GarrisonConfig.get();
        int spawned = 0;
        for (int i = 0; i < count; i++) {
            String preset = cfg.easyNpcPresets.get(RNG.nextInt(cfg.easyNpcPresets.size()));
            int x = center.getX() + RNG.nextInt(17) - 8;
            int z = center.getZ() + RNG.nextInt(17) - 8;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            Mob mob = EasyNpcSpawner.spawn(level, preset, new BlockPos(x, y, z), cfg.factionId);
            if (mob != null) {
                mob.addTag(GARRISON_TAG);
                SquadCommandManager.assignEntityTeam(level.getServer(), mob, cfg.factionId);
                spawned++;
            } else if (!missingPresetWarned) {
                missingPresetWarned = true;
                LogUtils.getLogger().info(
                        "Garrison-7 Easy NPC presets not found yet in config/easy_npc/preset/humanoid/ (expected: {}).",
                        cfg.easyNpcPresets);
            }
        }
        return spawned;
    }

    private static int cleanupAndCount(MinecraftServer server, int despawnDist) {
        int count = 0;
        double dSq = (double) despawnDist * despawnDist;
        for (ServerLevel level : server.getAllLevels()) {
            List<Entity> toRemove = new ArrayList<>();
            for (Entity e : level.getAllEntities()) {
                if (!e.getTags().contains(GARRISON_TAG) || !e.isAlive()) continue;
                if (e.getTags().contains(EventManager.ENTITY_TAG)) {
                    count++;
                    continue;
                }
                boolean nearPlayer = false;
                for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                    if (p.level() == level && p.distanceToSqr(e) <= dSq) {
                        nearPlayer = true;
                        break;
                    }
                }
                if (!nearPlayer) toRemove.add(e);
                else count++;
            }
            for (Entity e : toRemove) e.discard();
        }
        return count;
    }

    private static ControlPointManager.PointState pickTargetPoint(MinecraftServer server, String garrisonId) {
        ControlPointManager mgr = ControlPointManager.get(server);
        List<ControlPointManager.PointState> playerHeld = new ArrayList<>();
        List<ControlPointManager.PointState> all = new ArrayList<>();
        for (ControlPointManager.PointState ps : mgr.allStates().values()) {
            if (ps.pos == null || ps.dimension == null) continue;
            all.add(ps);
            if (ps.ownerFaction != null && !ps.ownerFaction.isBlank() && !ps.ownerFaction.equalsIgnoreCase(garrisonId)) {
                playerHeld.add(ps);
            }
        }
        if (!playerHeld.isEmpty()) return playerHeld.get(RNG.nextInt(playerHeld.size()));
        if (!all.isEmpty()) return all.get(RNG.nextInt(all.size()));
        return null;
    }

    private static boolean isTooCloseToAnyHq(MinecraftServer server, BlockPos pos, int minDist) {
        double sq = (double) minDist * minDist;
        for (FactionData.FactionState st : FactionData.get(server).allStates().values()) {
            if (st.hqCenter == null) continue;
            double dx = pos.getX() - st.hqCenter.getX();
            double dz = pos.getZ() - st.hqCenter.getZ();
            if (dx * dx + dz * dz < sq) return true;
        }
        return false;
    }

    private static ServerLevel resolveLevel(MinecraftServer server, net.minecraft.resources.ResourceLocation id) {
        for (ServerLevel lvl : server.getAllLevels()) {
            if (lvl.dimension().location().equals(id)) return lvl;
        }
        return null;
    }

    public static void onDeath(LivingDeathEvent event) {
        Entity victim = event.getEntity();
        if (!(victim.level() instanceof ServerLevel level)) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) return;
        String fac = FactionData.get(level.getServer()).factionOf(killer.getUUID());
        if (fac == null) return;

        boolean eventActor = victim.getTags().contains(EventManager.ENTITY_TAG);
        String victimNs = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).getNamespace();
        if (victim.getTags().contains(GARRISON_TAG) || victimNs.equals("sbw_npc")) {
            ContractManager.progress(level.getServer(), fac, "KILL_GARRISON", 1);
            if (!eventActor) FactionData.get(level.getServer()).addTreasury(fac, 45);
        } else if (victimNs.equals("superbwarfare") || victimNs.equals("ashvehicle") || victimNs.equals("skyfront")) {
            ContractManager.progress(level.getServer(), fac, "KILL_VEHICLE", 1);
            if (!eventActor) FactionData.get(level.getServer()).addTreasury(fac, 120);
        }
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flgarrison")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("spawn").executes(ctx -> spawnHere(ctx.getSource())))
                .then(Commands.literal("clear").executes(ctx -> clearAll(ctx.getSource())))
                .then(Commands.literal("reload").executes(ctx -> {
                    GarrisonConfig.load();
                    ctx.getSource().sendSuccess(() -> Component.literal("§aКонфиг Гарнизона-7 перезагружен."), true);
                    return 1;
                })));
    }

    private static int countActiveOnly(MinecraftServer server) {
        int count = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity e : level.getAllEntities()) {
                if (e.getTags().contains(GARRISON_TAG) && e.isAlive()) count++;
            }
        }
        return count;
    }

    private static int status(CommandSourceStack src) {
        GarrisonConfig.Settings cfg = GarrisonConfig.get();
        int active = countActiveOnly(src.getServer());
        src.sendSuccess(() -> Component.literal("§6[Гарнизон-7] §renabled=" + cfg.enabled
                + " | active=" + active + "/" + cfg.maxActiveNpcs
                + " | easyNpc=" + EasyNpcSpawner.available()
                + " | presets=" + cfg.easyNpcPresets), false);
        return 1;
    }

    private static int spawnHere(CommandSourceStack src) {
        int n = spawnPatrolAt(src.getLevel(), BlockPos.containing(src.getPosition()), GarrisonConfig.get().patrolSize);
        src.sendSuccess(() -> Component.literal(n > 0
                ? "§aЗаспавнен патруль Гарнизона-7: " + n + " бойцов."
                : "§eНе удалось заспавнить (проверьте пресеты в config/easy_npc/preset/humanoid/)."), true);
        return n;
    }

    private static int clearAll(CommandSourceStack src) {
        int removed = 0;
        for (ServerLevel lvl : src.getServer().getAllLevels()) {
            List<Entity> list = new ArrayList<>();
            for (Entity e : lvl.getAllEntities()) {
                if (e.getTags().contains(GARRISON_TAG) && !e.getTags().contains(EventManager.ENTITY_TAG)) list.add(e);
            }
            for (Entity e : list) { e.discard(); removed++; }
        }
        int finalRemoved = removed;
        src.sendSuccess(() -> Component.literal("§aУдалено бойцов Гарнизона-7: " + finalRemoved), true);
        return removed;
    }
}
