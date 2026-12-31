package dev.frontline.airstrike;

import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.radio.RadioTowerData;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.joml.Vector3f;

public final class GradBarrageManager {
    private static final DustParticleOptions SMOKE_MARKER = new DustParticleOptions(new Vector3f(0.95f, 0.72f, 0.12f), 2.0f);
    private static final Random RNG = new Random();
    private static final int ROCKET_COUNT = 20;
    private static final int LEAD_IN_TICKS = 100; // 5s warning
    private static final int ROCKET_INTERVAL = 6; // 20 rockets over 6s
    private static final int COOLDOWN_TICKS = 20 * 60 * 8; // 8 min per faction

    private static final class Barrage {
        final ServerLevel level;
        final BlockPos center;
        final List<BlockPos> impacts = new ArrayList<>();
        int age = 0;
        int done = 0;

        Barrage(ServerLevel level, BlockPos center) {
            this.level = level;
            this.center = center;
            for (int i = 0; i < ROCKET_COUNT; i++) {
                double angle = RNG.nextDouble() * Math.PI * 2.0;
                double dist = Math.sqrt(RNG.nextDouble()) * 22.0;
                int x = center.getX() + (int) Math.round(Math.cos(angle) * dist);
                int z = center.getZ() + (int) Math.round(Math.sin(angle) * dist);
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                impacts.add(new BlockPos(x, y, z));
            }
        }
    }

    private static final List<Barrage> ACTIVE = new ArrayList<>();
    private static final Map<String, Long> COOLDOWN_BY_FACTION = new HashMap<>();

    private GradBarrageManager() {}

    public static boolean requestBarrage(ServerPlayer caller, BlockPos target) {
        MinecraftServer server = caller.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(caller.getUUID());
        if (fac == null) {
            caller.sendSystemMessage(Component.literal("§cСначала вступите во фракцию: /fl faction join <zk|vf|sd>"));
            return false;
        }
        if (!RadioTowerData.hasActiveSignal(server, fac)) {
            caller.sendSystemMessage(Component.literal("§cНет связи! Ваша радиовышка неактивна или разрушена."));
            return false;
        }
        long now = server.overworld().getGameTime();
        if (!caller.isCreative() && COOLDOWN_BY_FACTION.getOrDefault(fac, 0L) > now) {
            long sec = (COOLDOWN_BY_FACTION.get(fac) - now) / 20L;
            caller.sendSystemMessage(Component.literal("§eРСЗО «Град» перезаряжается: ещё " + sec + " сек."));
            return false;
        }
        ACTIVE.add(new Barrage(caller.serverLevel(), target));
        if (!caller.isCreative()) {
            COOLDOWN_BY_FACTION.put(fac, now + COOLDOWN_TICKS);
        }
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("§c[РСЗО «ГРАД»] Зафиксирован залп фракции «" + fdata.displayName(fac)
                        + "» по квадрату " + target.getX() + ", " + target.getZ() + " (20 снарядов)!"),
                false);
        caller.serverLevel().playSound(null, target, SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 3.0f, 0.55f);
        return true;
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || ACTIVE.isEmpty()) return;
        var it = ACTIVE.iterator();
        while (it.hasNext()) {
            Barrage b = it.next();
            b.age++;
            if (b.age < LEAD_IN_TICKS && b.age % 5 == 0) {
                b.level.sendParticles(SMOKE_MARKER, b.center.getX() + 0.5, b.center.getY() + 1.0, b.center.getZ() + 0.5,
                        10, 0.6, 2.5, 0.6, 0.02);
            }
            if (b.age == LEAD_IN_TICKS - 30) {
                b.level.playSound(null, b.center, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 4.0f, 0.5f);
            }
            if (b.age >= LEAD_IN_TICKS && b.done < ROCKET_COUNT && (b.age - LEAD_IN_TICKS) % ROCKET_INTERVAL == 0) {
                BlockPos hit = b.impacts.get(b.done++);
                // Incoming rocket trail from high altitude
                for (int step = 0; step < 6; step++) {
                    b.level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                            hit.getX() + 0.5 - step * 1.5, hit.getY() + 1.0 + step * 5.0, hit.getZ() + 0.5 - step * 1.0,
                            3, 0.2, 0.2, 0.2, 0.01);
                }
                boolean destroy = FactionConfig.get().warfare.explosionDestroyInCity;
                Level.ExplosionInteraction mode = destroy ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE;
                b.level.explode(null, hit.getX() + 0.5, hit.getY() + 0.5, hit.getZ() + 0.5, 3.6f, false, mode);
                b.level.sendParticles(ParticleTypes.EXPLOSION, hit.getX() + 0.5, hit.getY() + 1.0, hit.getZ() + 0.5,
                        3, 0.4, 0.4, 0.4, 0.0);
            }
            if (b.age > LEAD_IN_TICKS + ROCKET_COUNT * ROCKET_INTERVAL + 40) {
                it.remove();
            }
        }
    }

    public static void stopping(ServerStoppingEvent event) {
        ACTIVE.clear();
    }
}
