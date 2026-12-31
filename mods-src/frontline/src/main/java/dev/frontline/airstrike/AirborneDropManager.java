package dev.frontline.airstrike;

import com.mojang.logging.LogUtils;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.EasyNpcSpawner;
import dev.frontline.squads.SquadCommandManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.joml.Vector3f;

public final class AirborneDropManager {
    private static final ResourceLocation HELI_ID = ResourceLocation.parse("superbwarfare:ah_6");
    private static final Random RNG = new Random();
    private static final int DROP_COST = 900;
    private static final int COOLDOWN_TICKS = 20 * 60 * 5; // 5 min per faction
    private static final int DROP_DELAY = 90; // 4.5s ETA
    private static final int TROOPER_COUNT = 3;

    private static final class Drop {
        final ServerLevel level;
        final BlockPos center;
        final String factionId;
        final double dirX, dirZ;
        final DustParticleOptions smoke;
        Entity heli;
        int age = 0;
        boolean dropped = false;

        Drop(ServerLevel level, BlockPos center, String factionId, double dirX, double dirZ) {
            this.level = level;
            this.center = center;
            this.factionId = factionId;
            this.dirX = dirX;
            this.dirZ = dirZ;
            FactionConfig.FactionDef def = FactionConfig.def(factionId);
            int rgb = def != null ? def.rgb() : 0x10B981;
            this.smoke = new DustParticleOptions(new Vector3f(
                    ((rgb >> 16) & 0xFF) / 255.0f,
                    ((rgb >> 8) & 0xFF) / 255.0f,
                    (rgb & 0xFF) / 255.0f), 2.2f);
        }
    }

    private static final List<Drop> ACTIVE = new ArrayList<>();
    private static final Map<String, Long> COOLDOWN_BY_FACTION = new HashMap<>();

    private AirborneDropManager() {}

    public static int cost() { return DROP_COST; }

    public static boolean requestDrop(ServerPlayer caller, BlockPos target) {
        MinecraftServer server = caller.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(caller.getUUID());
        if (fac == null) {
            caller.sendSystemMessage(Component.literal("§cСначала выберите фракцию через КП (Штабной терминал)."));
            return false;
        }
        if (!RadioTowerData.hasActiveSignal(server, fac)) {
            caller.sendSystemMessage(Component.literal("§c[СВЯЗЬ ПОТЕРЯНА] Вызов десанта невозможен — радиовышка неактивна."));
            return false;
        }
        long now = server.overworld().getGameTime();
        if (!caller.isCreative() && COOLDOWN_BY_FACTION.getOrDefault(fac, 0L) > now) {
            long sec = (COOLDOWN_BY_FACTION.get(fac) - now) / 20L;
            caller.sendSystemMessage(Component.literal("§eТранспортный борт на перезарядке: ещё " + sec + " сек."));
            return false;
        }
        if (!caller.isCreative() && !fdata.spendTreasury(fac, DROP_COST)) {
            caller.sendSystemMessage(Component.literal("§cНедостаточно кредитов в казне для десанта (нужно " + DROP_COST + ")."));
            return false;
        }
        double yaw = Math.toRadians(caller.getYRot());
        Drop drop = new Drop(caller.serverLevel(), target, fac, -Math.sin(yaw), Math.cos(yaw));
        ACTIVE.add(drop);
        if (!caller.isCreative()) {
            COOLDOWN_BY_FACTION.put(fac, now + COOLDOWN_TICKS);
        }
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("§b[ДЕСАНТ] Борт фракции «" + fdata.displayName(fac)
                        + "» идёт на сброс в квадрат " + target.getX() + ", " + target.getZ() + " (ETA 5 сек)!"),
                false);
        caller.serverLevel().playSound(null, target, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS, 3.0f, 0.7f);
        return true;
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var it = ACTIVE.iterator();
        while (it.hasNext()) {
            Drop d = it.next();
            d.age++;
            if (d.age < DROP_DELAY && d.age % 4 == 0) {
                d.level.sendParticles(d.smoke, d.center.getX() + 0.5, d.center.getY() + 1.0, d.center.getZ() + 0.5,
                        10, 0.5, 4.0, 0.5, 0.02);
            }
            if (d.age == 20) spawnHeli(d);
            moveHeli(d);
            if (!d.dropped && d.age >= DROP_DELAY) {
                d.dropped = true;
                spawnParatroopers(d);
            }
            if (d.age > DROP_DELAY + 90) {
                if (d.heli != null) d.heli.discard();
                it.remove();
            }
        }
    }

    private static void spawnHeli(Drop d) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(HELI_ID);
        if (type == EntityType.PIG) return;
        try {
            Entity h = type.create(d.level);
            if (h == null) return;
            h.setNoGravity(true);
            h.setInvulnerable(true);
            h.setPos(d.center.getX() - d.dirX * 80, d.center.getY() + 34, d.center.getZ() - d.dirZ * 80);
            h.setYRot((float) Math.toDegrees(Math.atan2(-d.dirX, d.dirZ)));
            SquadCommandManager.tagVehicle(d.level.getServer(), h, d.factionId, "Десантный борт");
            if (d.level.addFreshEntity(h)) d.heli = h;
        } catch (RuntimeException e) {
            LogUtils.getLogger().warn("Airborne helicopter flyby spawn failed.", e);
        }
    }

    private static void moveHeli(Drop d) {
        if (d.heli == null) return;
        double progress = (d.age - 20) * 1.15;
        Vec3 pos = new Vec3(
                d.center.getX() - d.dirX * 80 + d.dirX * progress,
                d.center.getY() + 34,
                d.center.getZ() - d.dirZ * 80 + d.dirZ * progress);
        d.heli.setPos(pos);
    }

    private static void spawnParatroopers(Drop d) {
        String preset = d.factionId.toLowerCase() + "_guard";
        int spawned = 0;
        for (int i = 0; i < TROOPER_COUNT; i++) {
            int x = d.center.getX() + RNG.nextInt(9) - 4;
            int z = d.center.getZ() + RNG.nextInt(9) - 4;
            int y = d.level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 26 + RNG.nextInt(5);
            Mob mob = EasyNpcSpawner.spawn(d.level, preset, new BlockPos(x, y, z), d.factionId);
            if (mob != null) {
                mob.addTag(HqBuildingsManager.GUARD_TAG_PREFIX + d.factionId.toLowerCase());
                mob.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 14, 0, false, true));
                SquadCommandManager.assignEntityTeam(d.level.getServer(), mob, d.factionId);
                spawned++;
            }
        }
        // Drop a supply crate right on the landing zone
        int cy = d.level.getHeight(Heightmap.Types.MOTION_BLOCKING, d.center.getX(), d.center.getZ());
        BlockPos cratePos = new BlockPos(d.center.getX(), cy, d.center.getZ());
        if (d.level.isLoaded(cratePos) && d.level.getBlockState(cratePos).canBeReplaced()) {
            d.level.setBlock(cratePos, ModBlocks.AIRDROP_CRATE.get().defaultBlockState(), 3);
        }
        d.level.playSound(null, d.center, SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.PLAYERS, 2.0f, 1.2f);
        LogUtils.getLogger().info("Airborne drop deployed {} troopers for faction {}", spawned, d.factionId);
    }

    public static void stopping(ServerStoppingEvent event) {
        for (Drop d : ACTIVE) if (d.heli != null) d.heli.discard();
        ACTIVE.clear();
    }
}
