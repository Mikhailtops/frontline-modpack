package dev.frontline.squads;

import dev.frontline.net.OperationsPacket.Row;
import com.google.gson.Gson;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.net.MapOrdersPacket;
import dev.frontline.net.SyncUnitMarkersPacket.Kind;
import dev.frontline.zones.ControlPointManager;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

public final class CombinedArmsManager extends SavedData {
    public static final String UNIT_TAG = "fl_arms_unit";
    private static final String FACTION_KEY = "fl_arms_faction";
    private static final String SQUAD_KEY = "fl_arms_squad";
    private static final String SEAT_KEY = "fl_arms_seat";
    private static final String FILE = "frontline-combined-arms.json";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<String, String> FACTIONS = Map.of("zk", "COW", "vf", "CREEPER", "sd", "SHEEP", "garrison7", "PIG");
    private static final Map<String, Set<String>> VEHICLES = Map.of(
            "apc", Set.of("superbwarfare:lav_150", "superbwarfare:bmp_2"),
            "tank", Set.of("superbwarfare:t_90a", "superbwarfare:m_1a_2"),
            "air", Set.of("superbwarfare:ah_6", "superbwarfare:mi_28"));
    private static final List<String> POINTS = List.of("center", "depot", "factory", "bridge", "airfield");
    private static final Map<String, Object> NATIVE_FACTIONS = new HashMap<>();
    private static final Set<UUID> PENDING_SEATS = new HashSet<>();
    private static SbwnpcBridge bridge;
    private static Map<String, Offer> offers = Map.of();

    private record Offer(int cost, int cooldownSeconds, List<String> vehicles) {}
    private record Config(Offer apc, Offer tank, Offer air) {}
    private record Unit(Entity vehicle, List<Mob> crew) {}

    private final Map<UUID, Set<UUID>> squads = new HashMap<>();
    private final Map<String, Long> cooldowns = new HashMap<>();

    private static CombinedArmsManager get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(CombinedArmsManager::load, CombinedArmsManager::new, "frontline_combined_arms");
    }

    public static void started(ServerStartedEvent event) {
        bridge = null;
        NATIVE_FACTIONS.clear();
        offers = Map.of();
        if (!ModList.get().isLoaded("sbwnpc")) return;
        try {
            var path = FMLPaths.CONFIGDIR.get().resolve(FILE);
            if (Files.notExists(path)) {
                try (var defaults = CombinedArmsManager.class.getResourceAsStream("/" + FILE)) {
                    if (defaults == null) throw new IOException("Missing embedded " + FILE);
                    Files.copy(defaults, path);
                }
            }
            Config config;
            try (var reader = Files.newBufferedReader(path)) {
                config = new Gson().fromJson(reader, Config.class);
            }
            if (config == null) throw new IOException("Missing combined arms configuration");
            var loaded = Map.of("apc", config.apc(), "tank", config.tank(), "air", config.air());
            for (var entry : loaded.entrySet()) {
                Offer offer = entry.getValue();
                int minimum = entry.getKey().equals("apc") ? 2 : 1;
                if (offer.cost < 1 || offer.cooldownSeconds < 1 || offer.vehicles == null
                        || offer.vehicles.size() < minimum || offer.vehicles.size() > 2
                        || !VEHICLES.get(entry.getKey()).containsAll(offer.vehicles)) {
                    throw new IOException("Invalid combined arms offer: " + entry.getKey());
                }
            }
            Class<?> nativeFaction = Class.forName("com.sbwnpc.squad.npc.SquadFaction");
            for (var faction : FACTIONS.entrySet()) NATIVE_FACTIONS.put(faction.getKey(), nativeFaction.getField(faction.getValue()).get(null));
            bridge = new SbwnpcBridge();
            offers = loaded;
            LOGGER.info("Frontline combined arms uses sbwnpc for APC, tank and helicopter crews.");
        } catch (IOException | ReflectiveOperationException | RuntimeException | LinkageError ex) {
            LOGGER.error("Frontline combined arms could not initialize", ex);
        }
    }

    public static void stopping(ServerStoppingEvent event) {
        PENDING_SEATS.clear();
        bridge = null;
        offers = Map.of();
        NATIVE_FACTIONS.clear();
    }

    public static void request(ServerPlayer player, String type) {
        String faction = FactionData.get(player.getServer()).factionOf(player.getUUID());
        if (!isFaction(faction) || player.isSpectator()) return;
        dispatch(player.createCommandSourceStack(), faction, type, null, player.isCreative());
    }

    public static String commandPanel(ServerPlayer player, List<Row> rows, boolean showRoster) {
        var server = player.getServer();
        var factions = FactionData.get(server);
        String faction = factions.factionOf(player.getUUID());
        if (faction == null || bridge == null) return "Нет связи с командованием";
        var data = get(server);
        long now = server.overworld().getGameTime();
        var types = List.of("apc", "tank", "air");
        var titles = List.of("БМП-отряд", "Танковый взвод", "Авиазвено");
        for (int i = 0; i < types.size(); i++) {
            String type = types.get(i);
            var offer = offers.get(type);
            if (offer == null) continue;
            long until = data.cooldowns.getOrDefault(faction + "/" + type, 0L);
            long remaining = Math.max(0, (until - now + 19) / 20);
            String price = player.isCreative() ? "Креатив" : offer.cost + " кр.";
            rows.add(new Row(titles.get(i), price + " · " + (remaining > 0 ? "ост. " + remaining : "КД " + offer.cooldownSeconds) + " с",
                    "dispatch", type, player.isCreative() || (remaining == 0 && factions.state(faction).treasury >= offer.cost)));
        }
        if (showRoster) {
            var level = player.serverLevel();
            for (var entry : data.squads.entrySet()) {
                int live = 0;
                int occupied = 0;
                float hp = 0;
                float maxHp = 0;
                String name = null;
                for (UUID id : entry.getValue()) {
                    var entity = level.getEntity(id);
                    if (entity == null || !entity.isAlive() || !entity.getTags().contains(SquadCommandManager.VEH_TAG_PREFIX + faction)
                            || !faction.equals(factionOf(entity))) continue;
                    var health = dev.frontline.field.GarageService.health(entity);
                    if (health == null) continue;
                    name = entity.getName().getString();
                    live++;
                    if (entity.isVehicle()) occupied++;
                    hp += health.current();
                    maxHp += health.max();
                }
                if (live > 0) rows.add(new Row(name + " ×" + live, "Экипаж " + occupied + "/" + live
                        + " · " + Math.round(hp) + "/" + Math.round(maxHp) + " HP"));
                if (rows.size() >= 24) break;
            }
        }
        return factions.displayName(faction);
    }

    static void appendMapGroups(ServerPlayer player, String faction, List<MapOrdersPacket.Group> groups) {
        if (bridge == null) return;
        var data = get(player.getServer());
        for (UUID id : data.squads.keySet().stream().sorted().toList()) {
            if (groups.size() >= MapOrdersPacket.MAX_GROUPS) break;
            try {
                var group = data.mapGroup(player, faction, id);
                if (group != null) groups.add(group);
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.warn("Could not read owned sbwnpc platoons", e);
                return;
            }
        }
    }

    static boolean issueMapOrder(ServerPlayer player, String faction, UUID id, BlockPos target, MapOrdersPacket.Action action) {
        if (bridge == null) return false;
        try {
            var group = get(player.getServer()).mapGroup(player, faction, id);
            if (group == null) return false;
            bridge.mapOrder(player.serverLevel(), id, player.getUUID(), target, group.kind() == Kind.AIR, action);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("Could not issue map order to sbwnpc platoon {}", id, e);
            return false;
        }
    }

    private MapOrdersPacket.Group mapGroup(ServerPlayer player, String faction, UUID id) throws ReflectiveOperationException {
        Set<UUID> members = squads.get(id);
        if (members == null) return null;
        ServerLevel level = player.serverLevel();
        Vec3 positions = Vec3.ZERO;
        Kind kind = null;
        int count = 0;
        for (UUID member : members) {
            Entity vehicle = level.getEntity(member);
            if (vehicle == null || !vehicle.isAlive() || !vehicle.getTags().contains(SquadCommandManager.VEH_TAG_PREFIX + faction)
                    || !faction.equals(factionOf(vehicle))) continue;
            String model = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).toString();
            if (VEHICLES.get("tank").contains(model)) kind = Kind.TANK;
            else if (VEHICLES.get("air").contains(model)) kind = Kind.AIR;
            else if (VEHICLES.get("apc").contains(model)) kind = Kind.APC;
            else continue;
            positions = positions.add(vehicle.position());
            count++;
        }
        if (count == 0) return null;
        var owned = bridge.readOwned(level, id, player.getUUID());
        return owned == null ? null : new MapOrdersPacket.Group(id, kind, BlockPos.containing(positions.scale(1.0 / count)),
                count, owned.target());
    }

    private static boolean isFaction(String faction) {
        return faction != null && FACTIONS.containsKey(faction);
    }

    private static int dispatch(CommandSourceStack source, String faction, String type, String pointId, boolean free) {
        if (bridge == null) return fail(source, "Поддержка отрядов sbwnpc недоступна.");
        Offer offer = offers.get(type);
        if (offer == null) return fail(source, "Неизвестный тип отряда.");
        MinecraftServer server = source.getServer();
        ServerLevel level = source.getLevel();
        var player = source.getEntity() instanceof ServerPlayer p ? p : null;
        BlockPos origin = BlockPos.containing(source.getPosition());
        BlockPos aim = null;
        if (player != null && player.pick(128, 0, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) {
            aim = hit.getBlockPos().above();
        }
        BlockPos target = aim != null ? aim : origin;
        if (pointId != null) {
            var point = ControlPointManager.get(server).allStates().get(pointId);
            if (!POINTS.contains(pointId) || point == null || point.pos == null || !level.dimension().location().equals(point.dimension)) {
                return fail(source, "Контрольная точка не установлена в этом измерении.");
            }
            target = point.pos;
        }
        BlockPos staging = free && aim != null ? aim : origin;
        if (!free) {
            ServerLevel[] garageLevel = {level};
            staging = HqBuildingsManager.garageSpawnPos(server, faction, garageLevel);
            if (staging == null || garageLevel[0] != level) return fail(source, "Нужна загруженная площадка ангара в этом измерении.");
            if (aim == null) return fail(source, "Наведите прицел на точку назначения.");
        }
        if (!level.getWorldBorder().isWithinBounds(target) || !level.hasChunkAt(target)) {
            return fail(source, "Точка назначения должна находиться в загруженной части мира.");
        }
        var data = get(server);
        long now = server.overworld().getGameTime();
        String key = faction + "/" + type;
        long until = data.cooldowns.getOrDefault(key, 0L);
        if (!free && until > now) return fail(source, "Отряд готовится, осталось " + ((until - now + 19) / 20) + " с.");
        var factionData = FactionData.get(server);
        if (!free && !factionData.spendTreasury(faction, offer.cost)) {
            return fail(source, "Недостаточно кредитов в казне. Нужно " + offer.cost + " кр.");
        }
        String playerFaction = player == null ? null : factionData.factionOf(player.getUUID());
        boolean autonomous = !faction.equals(playerFaction);
        UUID owner = autonomous ? UUID.nameUUIDFromBytes(("frontline:combined_arms/" + faction).getBytes(StandardCharsets.UTF_8))
                : player.getUUID();
        try {
            spawn(level, data, owner, faction, type, offer, staging, target, autonomous);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            if (!free) factionData.addTreasury(faction, offer.cost);
            if (ex instanceof IllegalArgumentException) return fail(source, ex.getMessage());
            LOGGER.warn("Could not deploy Frontline squad {} for {}", type, faction, ex);
            return fail(source, "Не удалось развернуть отряд sbwnpc.");
        }
        if (!free) {
            data.cooldowns.put(key, now + 20L * offer.cooldownSeconds);
            data.setDirty();
        }
        BlockPos objective = target;
        source.sendSuccess(() -> Component.literal("[ОТРЯД] " + faction + " / " + type
                + " → " + objective.toShortString() + (free ? "" : " (" + offer.cost + " кр.)")), false);
        return 1;
    }

    private static void spawn(ServerLevel level, CombinedArmsManager data, UUID owner, String faction, String type,
                              Offer offer, BlockPos staging, BlockPos target, boolean autonomous) throws ReflectiveOperationException {
        List<Unit> units = new ArrayList<>();
        List<Entity> spawned = new ArrayList<>();
        UUID squad = null;
        boolean air = type.equals("air");
        try {
            for (String id : offer.vehicles) {
                var key = ResourceLocation.tryParse(id);
                if (!BuiltInRegistries.ENTITY_TYPE.containsKey(key)) throw new IllegalStateException("Missing vehicle " + id);
                Entity vehicle = BuiltInRegistries.ENTITY_TYPE.get(key).create(level);
                if (vehicle == null) throw new IllegalStateException("Could not create " + id);
                BlockPos pad = findPad(level, staging, vehicle, units, air);
                if (pad == null) throw new IllegalArgumentException("Рядом нет свободной площадки для всей группы.");
                float yaw = (float) Math.toDegrees(Math.atan2(pad.getX() - target.getX(), target.getZ() - pad.getZ()));
                vehicle.moveTo(pad.getX() + 0.5, pad.getY(), pad.getZ() + 0.5, yaw, 0);
                bridge.prepareVehicle(vehicle);
                units.add(new Unit(vehicle, new ArrayList<>()));
            }
            for (Unit unit : units) {
                Entity vehicle = unit.vehicle;
                mark(vehicle, faction);
                SquadCommandManager.tagVehicle(level.getServer(), vehicle, faction, vehicle.getType().getDescription().getString());
                spawned.add(vehicle);
                if (!level.addFreshEntity(vehicle)) throw new IllegalStateException("Vehicle spawn refused");
                boolean secondSeat = bridge.seats(vehicle) > 1;
                boolean turret = air && BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).getPath().equals("mi_28");
                for (int seat = 0; seat < (secondSeat ? 2 : 1); seat++) {
                    Mob crew = bridge.createCrew(level, vehicle, nativeFaction(faction), air, seat == 0, turret);
                    mark(crew, faction);
                    crew.getPersistentData().putInt(SEAT_KEY, seat);
                    spawned.add(crew);
                    if (!level.addFreshEntity(crew)) throw new IllegalStateException("Crew spawn refused");
                    bridge.mount(crew, vehicle, seat);
                    unit.crew.add(crew);
                }
            }
            var crewIds = units.stream().flatMap(unit -> unit.crew.stream()).map(Entity::getUUID).toList();
            squad = bridge.create(level, owner, nativeFaction(faction), crewIds);
            Set<UUID> ids = new HashSet<>();
            for (Entity entity : spawned) {
                entity.getPersistentData().putUUID(SQUAD_KEY, squad);
                SquadCommandManager.assignEntityTeam(level.getServer(), entity, faction);
                ids.add(entity.getUUID());
            }
            bridge.attackMove(level, squad, owner, target, air, autonomous);
            data.squads.put(squad, ids);
            data.setDirty();
            LOGGER.info("Frontline {} {} ordered to {} with squad {} and {} mounted crew", faction, type, target, squad, crewIds.size());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            for (Entity entity : spawned) remove(level, entity);
            if (squad != null) deleteNative(level, squad);
            throw ex;
        }
    }

    private static BlockPos findPad(ServerLevel level, BlockPos origin, Entity vehicle, List<Unit> reserved, boolean air) {
        for (int radius = 0; radius <= 32; radius += 4) {
            int samples = radius == 0 ? 1 : 16;
            for (int sample = 0; sample < samples; sample++) {
                double angle = sample * (Math.PI * 2 / samples);
                int x = origin.getX() + (int) Math.round(radius * Math.cos(angle));
                int z = origin.getZ() + (int) Math.round(radius * Math.sin(angle));
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                var pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (Math.abs(pos.getY() - origin.getY()) > 6 || !level.getWorldBorder().isWithinBounds(pos)
                        || level.isOutsideBuildHeight(pos.above(5)) || !level.getFluidState(pos.below()).isEmpty()
                        || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) continue;
                vehicle.setPos(x + 0.5, pos.getY(), z + 0.5);
                var box = vehicle.getBoundingBox().inflate(1, 0, 1).expandTowards(0, air ? 5 : 0.5, 0);
                if (!level.hasChunksAt(BlockPos.containing(box.minX, box.minY, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))
                        || !level.noCollision(vehicle, box)) continue;
                if (reserved.stream().anyMatch(unit -> unit.vehicle.position().distanceToSqr(vehicle.position()) < 100)) continue;
                return pos;
            }
        }
        return null;
    }

    private static void mark(Entity entity, String faction) {
        entity.addTag(UNIT_TAG);
        entity.getPersistentData().putString(FACTION_KEY, faction);
    }

    public static String factionOf(Entity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel level)) return null;
        if (entity instanceof ServerPlayer player) return FactionData.get(level.getServer()).factionOf(player.getUUID());
        if (entity.getTags().contains(UNIT_TAG)) {
            String faction = entity.getPersistentData().getString(FACTION_KEY);
            if (isFaction(faction)) return faction;
        }
        if (entity.getTeam() != null) {
            String team = entity.getTeam().getName();
            if (team.startsWith("fl_") && isFaction(team.substring(3))) return team.substring(3);
        }
        return null;
    }

    public static Object nativeFaction(String faction) {
        return faction == null ? null : NATIVE_FACTIONS.get(faction);
    }

    public static Boolean hostility(Entity first, Entity second) {
        if (first == second || (!first.getTags().contains(UNIT_TAG) && !second.getTags().contains(UNIT_TAG))) return null;
        String a = factionOf(first);
        String b = factionOf(second);
        return a != null && b != null && first.level() instanceof ServerLevel level
                ? FactionData.get(level.getServer()).relation(a, b) == FactionData.Relation.WAR : null;
    }

    public static void attack(LivingAttackEvent event) {
        Entity attacker = event.getSource().getEntity();
        if (attacker != null && Boolean.FALSE.equals(hostility(attacker, event.getEntity()))) event.setCanceled(true);
    }

    public static void mount(EntityMountEvent event) {
        if (!event.isMounting() || !(event.getEntityMounting() instanceof ServerPlayer)) return;
        Entity vehicle = event.getEntityBeingMounted();
        if (vehicle != null && vehicle.getTags().contains(UNIT_TAG)) event.setCanceled(true);
    }

    public static void loaded(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (!event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level) || !entity.getTags().contains(UNIT_TAG)) return;
        var tag = entity.getPersistentData();
        var server = level.getServer();
        var ids = tag.hasUUID(SQUAD_KEY) ? get(server).squads.get(tag.getUUID(SQUAD_KEY)) : null;
        if (ids == null || !ids.contains(entity.getUUID())) {
            server.getScoreboard().removePlayerFromTeam(entity.getStringUUID());
            event.setCanceled(true);
            return;
        }
        SquadCommandManager.assignEntityTeam(server, entity, factionOf(entity));
        if (tag.contains(SEAT_KEY)) PENDING_SEATS.add(entity.getUUID());
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || bridge == null || PENDING_SEATS.isEmpty()) return;
        for (ServerLevel level : event.getServer().getAllLevels()) {
            var iterator = PENDING_SEATS.iterator();
            while (iterator.hasNext()) {
                Entity crew = level.getEntity(iterator.next());
                if (crew == null) continue;
                iterator.remove();
                Entity vehicle = crew.getVehicle();
                if (vehicle == null) continue;
                try {
                    int seat = bridge.seat(vehicle, crew);
                    if (seat >= 0 && seat <= 1) bridge.claim(crew, vehicle, seat);
                } catch (ReflectiveOperationException | RuntimeException ex) {
                    LOGGER.warn("Could not restore sbwnpc seat for {}", crew.getUUID(), ex);
                }
            }
        }
    }

    public static void removed(EntityLeaveLevelEvent event) {
        Entity entity = event.getEntity();
        if (!(event.getLevel() instanceof ServerLevel level) || !entity.getTags().contains(UNIT_TAG)) return;
        PENDING_SEATS.remove(entity.getUUID());
        var reason = entity.getRemovalReason();
        if (reason == null || !reason.shouldDestroy()) return;
        var tag = entity.getPersistentData();
        if (!tag.hasUUID(SQUAD_KEY)) return;
        var data = get(level.getServer());
        UUID squad = tag.getUUID(SQUAD_KEY);
        var members = data.squads.get(squad);
        if (members != null && members.remove(entity.getUUID())) {
            if (members.isEmpty()) data.squads.remove(squad);
            data.setDirty();
        }
        level.getScoreboard().removePlayerFromTeam(entity.getStringUUID());
    }

    private static void remove(ServerLevel level, Entity entity) {
        if (bridge != null && entity.getPersistentData().contains(SEAT_KEY)) {
            try {
                bridge.release(entity);
            } catch (ReflectiveOperationException ex) {
                LOGGER.warn("Could not release sbwnpc seat for {}", entity.getUUID(), ex);
            }
        }
        level.getScoreboard().removePlayerFromTeam(entity.getStringUUID());
        entity.ejectPassengers();
        entity.discard();
    }

    private static void deleteNative(ServerLevel level, UUID squad) {
        if (bridge == null) return;
        try {
            bridge.delete(level, squad);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            LOGGER.warn("Could not delete sbwnpc squad {}", squad, ex);
        }
    }

    private static int clear(CommandSourceStack source) {
        var data = get(source.getServer());
        var squadsToDelete = List.copyOf(data.squads.keySet());
        int count = data.squads.values().stream().mapToInt(Set::size).sum();
        data.squads.clear();
        data.setDirty();
        PENDING_SEATS.clear();
        for (ServerLevel level : source.getServer().getAllLevels()) {
            var units = new ArrayList<Entity>();
            for (Entity entity : level.getAllEntities()) if (entity.getTags().contains(UNIT_TAG)) units.add(entity);
            for (Entity entity : units) remove(level, entity);
        }
        for (UUID squad : squadsToDelete) deleteNative(source.getLevel(), squad);
        source.sendSuccess(() -> Component.literal("[ОТРЯД] Удалено юнитов: " + count), true);
        return count;
    }

    private static int fail(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal(message));
        return 0;
    }

    public static void register(RegisterCommandsEvent event) {
        var spawn = Commands.literal("spawn");
        for (String faction : List.of("zk", "vf", "sd", "garrison7")) {
            var branch = Commands.literal(faction);
            for (String type : List.of("apc", "tank", "air")) {
                branch.then(Commands.literal(type).executes(ctx -> dispatch(ctx.getSource(), faction, type, null, true))
                        .then(Commands.argument("pointId", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(POINTS, builder))
                                .executes(ctx -> dispatch(ctx.getSource(), faction, type, StringArgumentType.getString(ctx, "pointId"), true))));
            }
            spawn.then(branch);
        }
        event.getDispatcher().register(Commands.literal("flarms").requires(source -> source.hasPermission(2))
                .then(spawn).then(Commands.literal("clear").executes(ctx -> clear(ctx.getSource()))));
    }

    private static CombinedArmsManager load(CompoundTag tag) {
        var data = new CombinedArmsManager();
        var deployments = tag.getCompound("squads");
        for (String id : deployments.getAllKeys()) {
            var ids = new HashSet<UUID>();
            for (Tag member : deployments.getList(id, Tag.TAG_COMPOUND)) {
                var entry = (CompoundTag) member;
                if (entry.hasUUID("id")) ids.add(entry.getUUID("id"));
            }
            if (!ids.isEmpty()) data.squads.put(UUID.fromString(id), ids);
        }
        var cooldowns = tag.getCompound("cooldowns");
        for (String key : cooldowns.getAllKeys()) data.cooldowns.put(key, cooldowns.getLong(key));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var deployments = new CompoundTag();
        squads.forEach((squad, ids) -> {
            var list = new net.minecraft.nbt.ListTag();
            for (UUID id : ids) {
                var entry = new CompoundTag();
                entry.putUUID("id", id);
                list.add(entry);
            }
            deployments.put(squad.toString(), list);
        });
        tag.put("squads", deployments);
        var savedCooldowns = new CompoundTag();
        cooldowns.forEach(savedCooldowns::putLong);
        tag.put("cooldowns", savedCooldowns);
        return tag;
    }
}
