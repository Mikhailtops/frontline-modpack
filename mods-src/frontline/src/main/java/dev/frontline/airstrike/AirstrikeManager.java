package dev.frontline.airstrike;

import com.mojang.logging.LogUtils;
import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.radio.RadioTowerData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.joml.Vector3f;

public final class AirstrikeManager {
    private static final DustParticleOptions FLARE = new DustParticleOptions(new Vector3f(1.0f, 0.25f, 0.08f), 2.0f);
    private static final ResourceLocation A10_ID = ResourceLocation.parse("superbwarfare:a_10a");
    private static final String FLYBY_TAG = "fl_airstrike_flyby";
    private static final int IMPACT_START = 120;
    private static final int IMPACT_COUNT = 7;
    private static final int IMPACT_INTERVAL = 7;
    private static final int COOLDOWN_TICKS = 20 * 60 * 10; // 10 min

    private static final class Strike {
        final ServerLevel level;
        final BlockPos center;
        final double dirX, dirZ;
        final List<BlockPos> targets = new ArrayList<>();
        final List<Entity> aircraft = new ArrayList<>();
        int age;
        int impactsDone;

        Strike(ServerLevel level, BlockPos center, double dirX, double dirZ) {
            this.level = level;
            this.center = center;
            this.dirX = dirX;
            this.dirZ = dirZ;
            for (int i = -3; i <= 3; i++) {
                int x = center.getX() + (int) Math.round(dirX * i * 6.0);
                int z = center.getZ() + (int) Math.round(dirZ * i * 6.0);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                targets.add(new BlockPos(x, y, z));
            }
        }
    }

    private static final List<Strike> ACTIVE = new ArrayList<>();
    private static final Map<UUID, Long> COOLDOWN_UNTIL = new HashMap<>();

    private AirstrikeManager() {}

    public static boolean requestStrike(ServerPlayer caller, BlockPos target) {
        MinecraftServer server = caller.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(caller.getUUID());
        if (fac == null) {
            caller.sendSystemMessage(Component.literal("§cСначала вступите во фракцию: /fl faction join <alpha|beta|gamma>"));
            return false;
        }
        if (!RadioTowerData.hasActiveSignal(server, fac)) {
            caller.sendSystemMessage(Component.literal("§cНет связи! Ваша радиовышка неактивна или уничтожена."));
            return false;
        }
        long now = server.overworld().getGameTime();
        if (!caller.isCreative() && COOLDOWN_UNTIL.getOrDefault(caller.getUUID(), 0L) > now) {
            long sec = (COOLDOWN_UNTIL.get(caller.getUUID()) - now) / 20L;
            caller.sendSystemMessage(Component.literal("§eАвиаудар перезаряжается: ещё " + sec + " сек."));
            return false;
        }
        double yawRad = Math.toRadians(caller.getYRot());
        double dirX = -Math.sin(yawRad);
        double dirZ = Math.cos(yawRad);
        Strike strike = new Strike(caller.serverLevel(), target, dirX, dirZ);
        ACTIVE.add(strike);
        if (!caller.isCreative()) {
            COOLDOWN_UNTIL.put(caller.getUUID(), now + COOLDOWN_TICKS);
        }
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("§c[АВИАУДАР] Запрошен удар A-10 фракцией «" + fdata.displayName(fac)
                        + "» по квадрату " + target.getX() + ", " + target.getZ() + "!"),
                false);
        caller.serverLevel().playSound(null, target, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 3.0f, 0.7f);
        return true;
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var it = ACTIVE.iterator();
        while (it.hasNext()) {
            Strike s = it.next();
            s.age++;
            if (s.age < IMPACT_START && s.age % 5 == 0) {
                s.level.sendParticles(FLARE, s.center.getX() + 0.5, s.center.getY() + 1.0, s.center.getZ() + 0.5,
                        8, 0.5, 2.5, 0.5, 0.02);
            }
            if (s.age == 60) {
                spawnFlyby(s);
            }
            moveFlyby(s);
            if (s.age >= IMPACT_START && s.impactsDone < IMPACT_COUNT
                    && (s.age - IMPACT_START) % IMPACT_INTERVAL == 0) {
                BlockPos hit = s.targets.get(s.impactsDone++);
                boolean destroy = FactionConfig.get().warfare.explosionDestroyInCity;
                Level.ExplosionInteraction mode = destroy
                        ? Level.ExplosionInteraction.TNT
                        : Level.ExplosionInteraction.NONE;
                s.level.explode(null, hit.getX() + 0.5, hit.getY() + 0.5, hit.getZ() + 0.5, 4.5f, false, mode);
                s.level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, hit.getX() + 0.5, hit.getY() + 1.0, hit.getZ() + 0.5,
                        1, 0, 0, 0, 0);
            }
            if (s.age > IMPACT_START + IMPACT_COUNT * IMPACT_INTERVAL + 60) {
                for (Entity e : s.aircraft) e.discard();
                it.remove();
            }
        }
    }

    private static void spawnFlyby(Strike s) {
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(A10_ID);
        if (type == EntityType.PIG) return; // missing fallback guard
        try {
            Entity a10 = type.create(s.level);
            if (a10 == null) return;
            a10.addTag(FLYBY_TAG);
            a10.setNoGravity(true);
            a10.setInvulnerable(true);
            Vec3 start = new Vec3(s.center.getX() - s.dirX * 90, s.center.getY() + 42, s.center.getZ() - s.dirZ * 90);
            a10.setPos(start);
            float yaw = (float) Math.toDegrees(Math.atan2(-s.dirX, s.dirZ));
            a10.setYRot(yaw);
            if (s.level.addFreshEntity(a10)) {
                s.aircraft.add(a10);
            }
        } catch (RuntimeException e) {
            LogUtils.getLogger().warn("A-10 flyby entity spawn failed.", e);
        }
    }

    private static void moveFlyby(Strike s) {
        if (s.aircraft.isEmpty()) return;
        double progress = (s.age - 60) * 2.2;
        Vec3 pos = new Vec3(
                s.center.getX() - s.dirX * 90 + s.dirX * progress,
                s.center.getY() + 42,
                s.center.getZ() - s.dirZ * 90 + s.dirZ * progress);
        for (Entity e : s.aircraft) {
            e.setPos(pos);
        }
    }

    public static void stopping(ServerStoppingEvent event) {
        for (Strike s : ACTIVE) {
            for (Entity e : s.aircraft) e.discard();
        }
        ACTIVE.clear();
    }
}
