package dev.frontline.events;

import com.mojang.logging.LogUtils;
import dev.frontline.blocks.AirdropCrateBlock;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.garrison.GarrisonConfig;
import dev.frontline.garrison.GarrisonManager;
import dev.frontline.loot.LootConfig;
import dev.frontline.loot.LootManager;
import dev.frontline.loot.SupplyCrateBlock;
import dev.frontline.net.SyncZonesPacket;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.EasyNpcSpawner;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.zones.ControlPointManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.joml.Vector3f;
import org.slf4j.Logger;

public final class EventManager {
    public static final String CRATE_KEY = "fl_event_crate";
    public static final String ENTITY_TAG = "fl_event_actor";
    private static final String ACTOR_KEY = "fl_event_id";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Random RANDOM = new Random();
    private static final TicketType<UUID> TICKET = TicketType.create("frontline_event", Comparator.<UUID>naturalOrder());
    private static final int EVENT_RGB = 0xF97316;
    private static final DustParticleOptions SMOKE = new DustParticleOptions(new Vector3f(249f / 255, 115f / 255, 22f / 255), 2);
    private static final int FLYBY_TICKS = 120;
    private static final int DESCENT_TICKS = 60;
    private static final int ASSAULT_SIZE = 6;
    private static final int CONVOY_ESCORT_SIZE = 3;

    private enum Type {
        AIRDROP("Аирдроп"), CONVOY("Конвой Гарнизона-7"), ASSAULT("Штурм точки"), BLACKBOX("Чёрный ящик");

        final String label;

        Type(String label) {
            this.label = label;
        }

        String id() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    private static final class Active {
        final UUID id = UUID.randomUUID();
        final Type type;
        final ServerLevel level;
        final BlockPos site;
        final long expires;
        final Set<ChunkPos> tickets = new HashSet<>();
        final Set<Mob> guards = new LinkedHashSet<>();
        final Set<Mob> killedGuards = new HashSet<>();
        BlockPos marker;
        BlockPos crate;
        long stageAt;
        long unlockAt;
        Entity aircraft;
        Entity fallingCrate;
        Entity vehicle;
        EventSites.Route route;
        ControlPointManager.PointState point;
        String defender;
        String escortKillerFaction;
        String vehicleKillerFaction;
        boolean defendersScoredKill;
        int assaultAttempts;

        Active(Type type, ServerLevel level, BlockPos site) {
            this.type = type;
            this.level = level;
            this.site = site;
            marker = site;
            expires = level.getGameTime() + config.timeoutMinutes() * 1200L;
        }

        void hold(BlockPos pos) {
            ChunkPos chunk = new ChunkPos(pos);
            if (tickets.add(chunk)) level.getChunkSource().addRegionTicket(TICKET, chunk, 2, id);
        }
    }

    private static EventConfig config;
    private static Active active;
    private static long nextEvent;
    private static long lastConvoy;

    private EventManager() {}

    public static void started(ServerStartedEvent event) {
        active = null;
        config = null;
        lastConvoy = Long.MIN_VALUE / 2;
        try {
            config = EventConfig.load();
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("Frontline events could not load their configuration", ex);
        }
        schedule(event.getServer().overworld().getGameTime());
    }

    public static void stopping(ServerStoppingEvent event) {
        if (active != null) finish(active, null);
    }

    private static void schedule(long now) {
        nextEvent = enabled() ? now + (config.minIntervalMinutes()
                + RANDOM.nextInt(config.maxIntervalMinutes() - config.minIntervalMinutes() + 1)) * 1200L : 0;
    }

    private static boolean enabled() {
        return config != null && config.enabled();
    }

    public static String requestSortie(ServerPlayer player, boolean convoy) {
        if (player.serverLevel() != player.getServer().overworld()) return "Вылазки доступны в городе обычного мира.";
        return start(player.getServer(), convoy ? Type.CONVOY : Type.AIRDROP);
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !enabled()) return;
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        if (server.getPlayerList().getPlayerCount() == 0) {
            if (active != null) finish(active, null);
            nextEvent = 0;
            return;
        }
        if (active != null) {
            tickActive(active, now);
            return;
        }
        if (nextEvent == 0) schedule(now);
        if (now < nextEvent) return;
        List<Type> types = new ArrayList<>(List.of(Type.values()));
        Collections.shuffle(types, RANDOM);
        for (Type type : types) {
            if (start(server, type) == null) return;
        }
        nextEvent = now + 1200;
    }

    private static String start(MinecraftServer server, Type type) {
        if (!enabled()) return "Военные события отключены.";
        if (active != null) return "Уже идёт событие «" + active.type.label + "».";
        if (server.getPlayerList().getPlayerCount() == 0) return "Для события нужен хотя бы один игрок онлайн.";
        ServerLevel level = server.overworld();
        long now = level.getGameTime();
        var points = EventSites.cityPoints(server, RANDOM);
        Active event;
        switch (type) {
            case AIRDROP -> {
                if (!EasyNpcSpawner.available()) return "Easy NPC недоступен для охраны аирдропа.";
                if (entityType("superbwarfare:ah_6") == null && entityType("ashvehicle:su-34") == null) {
                    return "В реестре нет борта для аирдропа.";
                }
                BlockPos site = EventSites.citySite(server, points, RANDOM);
                if (site == null) return "В загруженных чанках нет открытой площадки вне штабов.";
                event = new Active(type, level, site);
                event.stageAt = now + config.airdropWarningSeconds() * 20L;
                announce(event, "Сброс через " + config.airdropWarningSeconds() + " с. " + coordinates(site));
                siren(event);
            }
            case CONVOY -> {
                var garrison = GarrisonConfig.get();
                if (!garrison.enabled || !EasyNpcSpawner.available() || garrison.maxActiveVehicles <= 0) {
                    return "Конвой отключён в настройках Гарнизона-7 или Easy NPC недоступен.";
                }
                if (now - lastConvoy < Math.max(0, garrison.convoyIntervalSeconds) * 20L) {
                    return "Минимальный интервал между конвоями ещё не прошёл.";
                }
                int vehicleCount = 0;
                for (Entity entity : level.getAllEntities()) {
                    if (garrison.factionId.equalsIgnoreCase(entity.getPersistentData().getString("fl_vehicle_faction"))
                            && garrison.vehicleIds.contains(entityId(entity))) vehicleCount++;
                }
                if (vehicleCount >= garrison.maxActiveVehicles) return "Достигнут лимит техники Гарнизона-7.";
                EventSites.Route route = EventSites.convoy(level, points, RANDOM);
                if (route == null) return "Нужен открытый проезд между двумя размещёнными контрольными точками.";
                event = new Active(type, level, route.start());
                event.route = route;
                var vehicles = new ArrayList<>(garrison.vehicleIds);
                Collections.shuffle(vehicles, RANDOM);
                for (String id : vehicles) {
                    event.vehicle = spawnVehicle(event, id, Vec3.atBottomCenterOf(event.site), false);
                    if (event.vehicle != null) break;
                }
                if (event.vehicle == null) return "Не удалось создать технику из vehicleIds.";
                SquadCommandManager.tagVehicle(server, event.vehicle, garrison.factionId, event.vehicle.getType().getDescription().getString());
                for (int attempt = 0; attempt < 12 && event.guards.size() < CONVOY_ESCORT_SIZE; attempt++) {
                    spawnGuard(event, event.site, 3, 9);
                }
                if (event.guards.size() != CONVOY_ESCORT_SIZE) {
                    clean(event);
                    return "Не удалось собрать эскорт конвоя. Проверьте пресеты Гарнизона-7.";
                }
                lastConvoy = now;
                announce(event, "Радиоперехват: колонна замечена. " + coordinates(event.site));
            }
            case ASSAULT -> {
                if (!GarrisonConfig.get().enabled || !EasyNpcSpawner.available()) return "Гарнизон-7 или Easy NPC недоступен.";
                ControlPointManager.PointState target = null;
                BlockPos staging = null;
                for (var point : points) {
                    if (!isPlayerFaction(server, point.ownerFaction) || !level.hasChunkAt(point.pos)
                            || !EventSites.outsideHq(level, point.pos, 0)) continue;
                    staging = EventSites.nearby(level, point.pos, 16, 35, 40, 0, RANDOM);
                    if (staging != null) {
                        target = point;
                        break;
                    }
                }
                if (target == null) return "Нужна точка под контролем игроков с подходящим местом подхода.";
                event = new Active(type, level, staging);
                event.point = target;
                event.defender = target.ownerFaction;
                event.marker = target.pos;
                event.hold(target.pos);
                event.stageAt = now + config.assaultWarningSeconds() * 20L;
                announce(event, "Гарнизон-7 атакует " + target.id + " через " + config.assaultWarningSeconds()
                        + " с. " + coordinates(target.pos));
                siren(event);
            }
            case BLACKBOX -> {
                BlockPos site = EventSites.citySite(server, points, RANDOM);
                if (site == null) return "В загруженных чанках нет открытой площадки вне штабов.";
                event = new Active(type, level, site);
                event.stageAt = now + 60;
                announce(event, "Тревога! Перехвачен сигнал аварийного маяка. " + coordinates(site));
                siren(event);
            }
            default -> throw new IllegalStateException("Unknown event type " + type);
        }
        event.hold(event.site);
        active = event;
        ControlPointManager.syncAll(server);
        return null;
    }

    private static void tickActive(Active event, long now) {
        if (now >= event.expires) {
            finish(event, "Время события истекло.");
            return;
        }
        if (!EventSites.outsideHq(event.level, event.marker, 0)) {
            finish(event, "Событие отменено: рядом размещён штаб.");
            return;
        }
        if (now % 20 == 0) {
            for (Mob guard : event.guards) {
                if (guard.isAlive() && guard.blockPosition().distSqr(event.site) <= 80 * 80) event.hold(guard.blockPosition());
            }
        }
        if (event.crate != null) {
            var crate = ownedCrate(event);
            if (crate == null || (!isLocked(event) && crate.isEmpty())) {
                finish(event, crate == null ? "Контейнер утрачен." : "Трофеи собраны.");
                return;
            }
            if (isLocked(event) && event.unlockAt > 0) {
                if (now >= event.unlockAt) {
                    if (!LootManager.fillPool(event.level, crate, LootConfig.Tier.AIRDROP)) {
                        finish(event, "Не удалось заполнить аирдроп. Проверьте пул airdrop.");
                        return;
                    }
                    event.level.setBlock(event.crate, event.level.getBlockState(event.crate)
                            .setValue(AirdropCrateBlock.LOCKED, false), 3);
                    announce(event, "Ящик вскрыт. Трофеи доступны.");
                } else if (now % 20 == 0) {
                    decodeProgress(event, now);
                }
            }
            if (now % 10 == 0) smoke(event);
            return;
        }
        switch (event.type) {
            case AIRDROP -> tickAirdrop(event, now);
            case CONVOY -> tickConvoy(event, now);
            case ASSAULT -> tickAssault(event, now);
            case BLACKBOX -> tickBlackbox(event, now);
        }
    }

    private static void tickAirdrop(Active event, long now) {
        if (now % 10 == 0) smoke(event);
        long elapsed = now - event.stageAt;
        if (elapsed < -FLYBY_TICKS / 2) return;
        if (elapsed <= FLYBY_TICKS / 2) {
            double altitude = Math.min(event.site.getY() + 38.5, event.level.getMaxBuildHeight() - 4.0);
            Vec3 air = new Vec3(event.site.getX() + 0.5 + elapsed * 1.4, altitude, event.site.getZ() + 0.5);
            if (event.aircraft == null) {
                event.aircraft = spawnVehicle(event, "superbwarfare:ah_6", air, true);
                if (event.aircraft == null) event.aircraft = spawnVehicle(event, "ashvehicle:su-34", air, true);
                if (event.aircraft == null) {
                    finish(event, "Борт для сброса недоступен.");
                    return;
                }
            }
            event.hold(BlockPos.containing(air));
            event.aircraft.moveTo(air.x, air.y, air.z, -90, 0);
            if (elapsed >= 0) {
                double y = altitude + (event.site.getY() - altitude) * elapsed / DESCENT_TICKS;
                Vec3 drop = new Vec3(event.site.getX() + 0.5, y, event.site.getZ() + 0.5);
                if (event.fallingCrate == null) {
                    var display = EntityType.BLOCK_DISPLAY.create(event.level);
                    if (display != null) {
                        CompoundTag tag = new CompoundTag();
                        tag.put("block_state", NbtUtils.writeBlockState(ModBlocks.AIRDROP_CRATE.get().defaultBlockState()
                                .setValue(AirdropCrateBlock.LOCKED, true)));
                        display.load(tag);
                        display.setPos(drop);
                        markActor(event, display);
                        if (event.level.addFreshEntity(display)) event.fallingCrate = display;
                    }
                }
                if (event.fallingCrate != null) event.fallingCrate.setPos(drop);
                if (elapsed % 4 == 0) event.level.sendParticles(SMOKE, drop.x, drop.y, drop.z, 6, .4, .4, .4, 0);
            }
        }
        if (elapsed < DESCENT_TICKS) return;
        discard(event.aircraft);
        discard(event.fallingCrate);
        if (!placeCrate(event, event.site, true)) {
            finish(event, "Площадка сброса занята.");
            return;
        }
        int required = 3 + RANDOM.nextInt(3);
        for (int attempt = 0; attempt < required * 3 && event.guards.size() < required; attempt++) {
            spawnGuard(event, event.site, 5, 14);
        }
        if (event.guards.size() < 3) {
            finish(event, "Не удалось разместить охрану аирдропа. Проверьте пресеты Гарнизона-7.");
            return;
        }
        announce(event, "Ящик на земле. Подойдите и начните декодирование.");
    }

    public static void decode(ServerPlayer player, BlockPos pos) {
        Active event = active;
        if (event == null || player.level() != event.level || !pos.equals(event.crate)
                || ownedCrate(event) == null || !isLocked(event)) return;
        long now = event.level.getGameTime();
        if (event.unlockAt == 0) {
            if (now + config.airdropUnlockSeconds() * 20L >= event.expires) {
                player.displayClientMessage(Component.literal("До конца события не хватит времени на декодирование."), true);
                return;
            }
            event.unlockAt = now + config.airdropUnlockSeconds() * 20L;
            announce(event, player.getScoreboardName() + " начал декодирование ящика.");
        }
        decodeProgress(event, now);
    }

    private static void decodeProgress(Active event, long now) {
        var message = Component.literal("Декодирование аирдропа: " + secondsLeft(event.unlockAt, now) + " с")
                .withStyle(ChatFormatting.GOLD);
        Vec3 center = Vec3.atCenterOf(event.crate);
        event.level.sendParticles(ParticleTypes.ELECTRIC_SPARK, center.x, center.y + 0.8, center.z,
                14, 0.5, 0.4, 0.5, 0.02);
        for (ServerPlayer player : event.level.players()) {
            if (player.distanceToSqr(center) <= 32 * 32) player.displayClientMessage(message, true);
        }
    }

    private static void tickConvoy(Active event, long now) {
        if (event.killedGuards.size() == CONVOY_ESCORT_SIZE && event.escortKillerFaction != null) {
            convoyReward(event, event.escortKillerFaction);
            return;
        }
        if (vehicleDestroyed(event.vehicle)) {
            String faction = event.vehicleKillerFaction;
            if (faction == null) faction = lastVehicleAttacker(event);
            convoyReward(event, faction);
            return;
        }
        if (event.vehicle.isRemoved()) {
            finish(event, "Техника конвоя исчезла.");
            return;
        }
        Vec3 end = Vec3.atBottomCenterOf(event.route.end());
        Vec3 direction = new Vec3(end.x - event.vehicle.getX(), 0, end.z - event.vehicle.getZ());
        if (!event.vehicle.isVehicle() && direction.lengthSqr() > .7 && event.killedGuards.isEmpty()
                && now - lastConvoy >= 40 && now % 2 == 0) {
            Vec3 step = event.vehicle.position().add(direction.normalize().scale(.28));
            BlockPos ground = EventSites.surface(event.level, (int) Math.floor(step.x), (int) Math.floor(step.z), 2);
            if (ground != null && Math.abs(ground.getY() - step.y) <= 1) {
                float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
                event.hold(ground);
                event.vehicle.moveTo(step.x, ground.getY(), step.z, yaw, 0);
            }
        }
        if (now % 20 == 0) {
            moveMarker(event, event.vehicle.blockPosition());
            for (Mob guard : event.guards) {
                if (guard.isAlive() && guard.getTarget() == null && guard.distanceToSqr(event.vehicle) > 36) {
                    guard.getNavigation().moveTo(event.vehicle, 1.1);
                }
            }
        }
    }

    private static void convoyReward(Active event, String faction) {
        if (faction == null) {
            finish(event, "Конвой уничтожен без подтверждённой фракции победителя.");
            return;
        }
        FactionData.get(event.level.getServer()).addTreasury(faction, 1500);
        announce(event, FactionData.get(event.level.getServer()).displayName(faction) + " получила 1500 кр. в казну.");
        BlockPos center = event.vehicle.blockPosition();
        BlockPos site = EventSites.nearby(event.level, center, 2, 9, 32, 0, RANDOM);
        if (site == null) site = EventSites.nearby(event.level, event.site, 2, 12, 32, 0, RANDOM);
        if (site == null || !placeCrate(event, site, false)
                || !LootManager.fillPool(event.level, ownedCrate(event), LootConfig.Tier.MILITARY)) {
            finish(event, "Трофейный контейнер недоступен.");
            return;
        }
        announce(event, "Трофейный контейнер. " + coordinates(site));
    }

    private static void tickAssault(Active event, long now) {
        if (!event.defender.equals(event.point.ownerFaction)) {
            finish(event, "Защитники потеряли контроль над точкой.");
            return;
        }
        if (now >= event.stageAt && event.guards.size() < ASSAULT_SIZE) {
            if (++event.assaultAttempts > ASSAULT_SIZE * 3) {
                finish(event, "Не удалось развернуть волну. Проверьте пресеты Гарнизона-7.");
                return;
            }
            spawnGuard(event, event.site, 0, 7);
            event.stageAt = now + config.assaultSpawnIntervalSeconds() * 20L;
        }
        if (event.killedGuards.size() == ASSAULT_SIZE) {
            if (!event.defendersScoredKill) {
                finish(event, "Штурм завершён без подтверждённого участия защитников.");
                return;
            }
            MinecraftServer server = event.level.getServer();
            FactionData.get(server).addTreasury(event.defender, 800);
            RadioTowerData.addFuelToFaction(server, event.defender, 15);
            finish(event, "Точка удержана. Начислено 800 кр. в казну и 15 мин топлива радиовышке.");
            return;
        }
        if (now % 20 != 0) return;
        for (Mob guard : event.guards) {
            if (!guard.isAlive()) continue;
            var defender = event.level.getNearestPlayer(guard.getX(), guard.getY(), guard.getZ(), 32,
                    player -> player instanceof ServerPlayer sp && sp.isAlive() && !sp.isSpectator()
                            && event.defender.equals(FactionData.get(event.level.getServer()).factionOf(sp.getUUID())));
            if (defender != null) {
                guard.setTarget(defender);
                guard.getNavigation().moveTo(defender, 1.2);
            } else {
                guard.getNavigation().moveTo(event.point.pos.getX() + .5, event.point.pos.getY(),
                        event.point.pos.getZ() + .5, 1.15);
            }
        }
    }

    private static void tickBlackbox(Active event, long now) {
        if (now % 10 == 0) smoke(event);
        if (now < event.stageAt) return;
        if (!EventSites.outsideHq(event.level, event.site, 12)) {
            finish(event, "Место падения слишком близко к штабу.");
            return;
        }
        for (int offset : new int[] {-2, 2}) {
            event.level.explode(null, event.site.getX() + .5 + offset, event.site.getY() + 4,
                    event.site.getZ() + .5, 1.4f, Level.ExplosionInteraction.NONE);
        }
        if (!placeCrate(event, event.site, false)) {
            finish(event, "Площадка чёрного ящика занята.");
            return;
        }
        var crate = ownedCrate(event);
        int credits = 500 + RANDOM.nextInt(71) * 10;
        int slot = 0;
        for (int denomination : new int[] {500, 100, 50, 10}) {
            int count = credits / denomination;
            credits %= denomination;
            if (count > 0) putReward(crate, slot++, "frontline:credit_" + denomination, count);
        }
        putReward(crate, slot++, "minecraft:iron_ingot", 4 + RANDOM.nextInt(9));
        putReward(crate, slot++, "superbwarfare:rifle_ammo", 12 + RANDOM.nextInt(15));
        putReward(crate, slot++, "superbwarfare:heavy_ammo", 3 + RANDOM.nextInt(5));
        putReward(crate, slot++, "frontline:black_box", 1);
        if (RANDOM.nextInt(5) == 0) putReward(crate, slot, "frontline:airstrike_beacon", 1);
        crate.setChanged();
        announce(event, "Сигнал устойчив. Контейнер доступен.");
    }

    private static void putReward(SupplyCrateBlock.Crate crate, int slot, String id, int count) {
        ItemStack stack = LootManager.reward(ResourceLocation.tryParse(id), count);
        if (!stack.isEmpty()) crate.setItem(slot, stack);
    }

    private static boolean placeCrate(Active event, BlockPos pos, boolean locked) {
        BlockPos surface = EventSites.surface(event.level, pos.getX(), pos.getZ(), 0);
        if (!pos.equals(surface) || !event.level.getBlockState(pos).isAir()) return false;
        if (!event.level.setBlock(pos, ModBlocks.AIRDROP_CRATE.get().defaultBlockState()
                .setValue(AirdropCrateBlock.LOCKED, locked), 3)) return false;
        if (!(event.level.getBlockEntity(pos) instanceof SupplyCrateBlock.Crate crate)) {
            event.level.removeBlock(pos, false);
            return false;
        }
        event.crate = pos;
        crate.getPersistentData().putUUID(CRATE_KEY, event.id);
        crate.setChanged();
        event.hold(pos);
        moveMarker(event, pos);
        return true;
    }

    private static SupplyCrateBlock.Crate ownedCrate(Active event) {
        if (event.crate != null && event.level.getBlockEntity(event.crate) instanceof SupplyCrateBlock.Crate crate
                && crate.getPersistentData().hasUUID(CRATE_KEY) && event.id.equals(crate.getPersistentData().getUUID(CRATE_KEY))) {
            return crate;
        }
        return null;
    }

    private static boolean isLocked(Active event) {
        var state = event.level.getBlockState(event.crate);
        return state.is(ModBlocks.AIRDROP_CRATE.get()) && state.getValue(AirdropCrateBlock.LOCKED);
    }

    private static void spawnGuard(Active event, BlockPos center, int min, int max) {
        var settings = GarrisonConfig.get();
        var presets = new ArrayList<>(settings.easyNpcPresets);
        Collections.shuffle(presets, RANDOM);
        BlockPos pos = EventSites.nearby(event.level, center, min, max, 16, 0, RANDOM);
        if (pos == null || event.guards.stream().anyMatch(guard -> guard.isAlive() && guard.blockPosition().distSqr(pos) < 4)) return;
        for (String preset : presets) {
            Mob guard = EasyNpcSpawner.spawn(event.level, preset, pos, settings.factionId);
            if (guard == null) continue;
            guard.addTag(GarrisonManager.GARRISON_TAG);
            markActor(event, guard);
            guard.setPersistenceRequired();
            SquadCommandManager.assignEntityTeam(event.level.getServer(), guard, settings.factionId);
            event.guards.add(guard);
            event.hold(pos);
            return;
        }
    }

    private static EntityType<?> entityType(String id) {
        ResourceLocation key = id == null ? null : ResourceLocation.tryParse(id);
        return key != null && BuiltInRegistries.ENTITY_TYPE.containsKey(key) ? BuiltInRegistries.ENTITY_TYPE.get(key) : null;
    }

    private static String entityId(Entity entity) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
    }

    private static Entity spawnVehicle(Active event, String id, Vec3 pos, boolean flight) {
        EntityType<?> type = entityType(id);
        if (type == null) return null;
        Entity vehicle = type.create(event.level);
        if (vehicle == null) return null;
        vehicle.moveTo(pos.x, pos.y, pos.z, 0, 0);
        markActor(event, vehicle);
        if (flight) {
            vehicle.setNoGravity(true);
            vehicle.setInvulnerable(true);
            vehicle.noPhysics = true;
        }
        return event.level.addFreshEntity(vehicle) ? vehicle : null;
    }

    private static boolean vehicleDestroyed(Entity vehicle) {
        if (vehicle.getRemovalReason() == Entity.RemovalReason.KILLED) return true;
        Object hp = vehicleMethod(vehicle, "getHealth");
        return hp instanceof Number number && number.doubleValue() <= 0;
    }

    private static String lastVehicleAttacker(Active event) {
        Object source = vehicleMethod(event.vehicle, "getLastDamageSource");
        if (source instanceof DamageSource damage) return playerFaction(event, damage.getEntity());
        return playerFaction(event, vehicleMethod(event.vehicle, "getLastAttacker"));
    }

    // SBW vehicles are non-living entities and expose health and the last hit through their own API.
    private static Object vehicleMethod(Entity vehicle, String name) {
        try {
            return vehicle.getClass().getMethod(name).invoke(vehicle);
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    private static boolean isPlayerFaction(MinecraftServer server, String faction) {
        return faction != null && !faction.isBlank() && FactionData.get(server).state(faction) != null
                && !FactionConfig.isAiOnly(faction);
    }

    private static String playerFaction(Active event, Object attacker) {
        if (!(attacker instanceof ServerPlayer player)) return null;
        MinecraftServer server = event.level.getServer();
        String faction = FactionData.get(server).factionOf(player.getUUID());
        return isPlayerFaction(server, faction) ? faction : null;
    }

    public static void death(LivingDeathEvent event) {
        Active current = active;
        if (current == null) return;
        var victim = event.getEntity();
        if (victim == current.vehicle) current.vehicleKillerFaction = playerFaction(current, event.getSource().getEntity());
        if (current.type == Type.CONVOY || current.type == Type.ASSAULT) {
            if (victim instanceof Mob mob && current.guards.contains(mob) && current.killedGuards.add(mob)) {
                String faction = playerFaction(current, event.getSource().getEntity());
                if (current.type == Type.CONVOY && faction != null) current.escortKillerFaction = faction;
                if (current.type == Type.ASSAULT && current.defender.equals(faction)) current.defendersScoredKill = true;
            }
        }
    }

    public static void mount(EntityMountEvent event) {
        if (active != null && event.isMounting() && event.getEntityBeingMounted() == active.aircraft) {
            event.setCanceled(true);
        }
    }

    private static void markActor(Active event, Entity entity) {
        entity.addTag(ENTITY_TAG);
        entity.getPersistentData().putUUID(ACTOR_KEY, event.id);
    }

    public static void loaded(EntityJoinLevelEvent event) {
        if (!event.loadedFromDisk() || !(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        if (!entity.getTags().contains(ENTITY_TAG)) return;
        var data = entity.getPersistentData();
        if (active == null || active.level != level || !data.hasUUID(ACTOR_KEY) || !active.id.equals(data.getUUID(ACTOR_KEY))) {
            level.getScoreboard().removePlayerFromTeam(entity.getStringUUID());
            event.setCanceled(true);
        }
    }

    public static void broken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && isEventCrate(level, event.getPos())) {
            event.setCanceled(true);
        }
    }

    public static boolean isEventCrate(ServerLevel level, BlockPos pos) {
        return active != null && active.level == level && pos.equals(active.crate) && ownedCrate(active) != null;
    }

    private static void smoke(Active event) {
        Vec3 center = Vec3.atCenterOf(event.marker);
        for (ServerPlayer player : event.level.players()) {
            if (player.distanceToSqr(center) > 300 * 300) continue;
            for (int height = 2; height <= 26; height += 4) {
                event.level.sendParticles(player, SMOKE, true, center.x, center.y + height, center.z,
                        5, .45, 1.6, .45, 0);
            }
        }
    }

    private static void siren(Active event) {
        var horn = BuiltInRegistries.SOUND_EVENT.get(ResourceLocation.fromNamespaceAndPath("minecraft", "item.goat_horn.sound.0"));
        for (ServerPlayer player : event.level.players()) {
            player.playNotifySound(horn == null ? SoundEvents.BELL_BLOCK : horn, SoundSource.PLAYERS, 0.9f, 0.9f);
        }
    }

    private static void announce(Active event, String message) {
        event.level.getServer().getPlayerList().broadcastSystemMessage(
                Component.literal("[" + event.type.label + "] " + message).withStyle(ChatFormatting.GOLD), false);
    }

    private static String coordinates(BlockPos pos) {
        return "X " + pos.getX() + " Y " + pos.getY() + " Z " + pos.getZ();
    }

    private static void moveMarker(Active event, BlockPos marker) {
        boolean changedChunk = !new ChunkPos(marker).equals(new ChunkPos(event.marker));
        event.marker = marker;
        if (changedChunk) ControlPointManager.syncAll(event.level.getServer());
    }

    public static SyncZonesPacket.Zone zone(MinecraftServer server) {
        Active event = active;
        if (event == null || event.level.getServer() != server) return null;
        ChunkPos chunk = new ChunkPos(event.marker);
        return new SyncZonesPacket.Zone("event:" + event.id, event.type.label + " — " + coordinates(event.marker),
                event.level.dimension().location().toString(), chunk.x, chunk.z, 1, EVENT_RGB, SyncZonesPacket.KIND_EVENT);
    }

    private static void clean(Active event) {
        var crate = ownedCrate(event);
        if (crate != null) {
            crate.clearContent();
            event.level.removeBlock(event.crate, false);
        }
        discard(event.aircraft);
        discard(event.fallingCrate);
        if (event.vehicle != null) event.level.getScoreboard().removePlayerFromTeam(event.vehicle.getStringUUID());
        discard(event.vehicle);
        for (Mob guard : event.guards) {
            event.level.getScoreboard().removePlayerFromTeam(guard.getStringUUID());
            discard(guard);
        }
        for (ChunkPos chunk : event.tickets) event.level.getChunkSource().removeRegionTicket(TICKET, chunk, 2, event.id);
    }

    private static void discard(Entity entity) {
        if (entity != null && !entity.isRemoved()) {
            entity.ejectPassengers();
            entity.discard();
        }
    }

    private static void finish(Active event, String message) {
        clean(event);
        active = null;
        schedule(event.level.getGameTime());
        if (message != null) announce(event, message);
        ControlPointManager.syncAll(event.level.getServer());
    }

    private static long secondsLeft(long end, long now) {
        return Math.max(0, (end - now + 19) / 20);
    }

    public static void register(RegisterCommandsEvent event) {
        var start = Commands.literal("start");
        for (Type type : Type.values()) {
            start.then(Commands.literal(type.id()).executes(ctx -> {
                String error = start(ctx.getSource().getServer(), type);
                if (error != null) {
                    ctx.getSource().sendFailure(Component.literal(error));
                    return 0;
                }
                return 1;
            }));
        }
        event.getDispatcher().register(Commands.literal("flevent").requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(start)
                .then(Commands.literal("stop").executes(ctx -> {
                    if (active == null) {
                        ctx.getSource().sendFailure(Component.literal("Активных событий нет."));
                        return 0;
                    }
                    finish(active, "Событие остановлено оператором.");
                    return 1;
                }))
                .then(Commands.literal("reload").executes(ctx -> reload(ctx.getSource()))));
    }

    private static int reload(CommandSourceStack source) {
        try {
            config = EventConfig.load();
        } catch (IOException | RuntimeException ex) {
            source.sendFailure(Component.literal("Не удалось загрузить frontline-events.json: " + ex.getMessage()));
            return 0;
        }
        if (!enabled() && active != null) finish(active, "События отключены оператором.");
        schedule(source.getServer().overworld().getGameTime());
        source.sendSuccess(() -> Component.literal("Настройки военных событий обновлены."), true);
        return 1;
    }

    public static String panelTimer(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (!enabled()) return "Случайные события выключены";
        if (active != null) return active.type.label + " · " + coordinates(active.marker)
                + " · " + secondsLeft(active.expires, now) + " с";
        return nextEvent > 0 ? "Случайное событие через " + secondsLeft(nextEvent, now) + " с" : "Ожидание события";
    }

    public static String nextRandomTimer(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        if (!enabled()) return "Выключены";
        return nextEvent > now ? "Через " + secondsLeft(nextEvent, now) + " с" : "После текущего события";
    }

    private static int status(CommandSourceStack source) {
        long now = source.getServer().overworld().getGameTime();
        String message;
        if (active != null) {
            message = active.type.id() + " | " + coordinates(active.marker) + " | таймаут "
                    + secondsLeft(active.expires, now) + " с";
        } else if (!enabled()) {
            message = "Военные события выключены.";
        } else if (nextEvent == 0 || source.getServer().getPlayerList().getPlayerCount() == 0) {
            message = "Ожидание игроков.";
        } else {
            message = "До следующей попытки " + secondsLeft(nextEvent, now) + " с.";
        }
        source.sendSuccess(() -> Component.literal(message), false);
        return 1;
    }
}
