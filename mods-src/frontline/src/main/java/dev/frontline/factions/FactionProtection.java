package dev.frontline.factions;

import dev.frontline.events.EventManager;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.regen.RegenerationManager;
import dev.frontline.squads.CombinedArmsManager;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;

public final class FactionProtection {
    private FactionProtection() {}

    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Vec3 center = event.getExplosion().getPosition();
        ResourceLocation dim = level.dimension().location();

        // Damage nearby radio towers even if HQ protection removes surrounding terrain blocks.
        RadioTowerData.onExplosion(level, center, 8.0);

        event.getAffectedBlocks().removeIf(pos -> EventManager.isEventCrate(level, pos));
        if (FactionConfig.get().warfare.hqCoreExplosionProtection) {
            FactionData data = FactionData.get(level.getServer());
            event.getAffectedBlocks().removeIf(pos -> {
                String owner = data.hqOwnerAt(dim, pos);
                if (owner == null) return false;
                FactionConfig.FactionDef def = FactionConfig.def(owner);
                return def == null || def.protectHqFromExplosions;
            });
        }
        // Queue remaining city blocks for gradual auto-regeneration after delay.
        RegenerationManager.recordExplosionBlocks(level, event.getAffectedBlocks());
    }

    /**
     * Filters SBW CustomExplosion block lists before destruction (CustomExplosion processes blocks
     * before firing ExplosionEvent.Detonate!). Protects faction HQ cores and records city blocks
     * for gradual regeneration.
     */
    public static Collection<? extends BlockPos> filterAndRecordBlocks(ServerLevel level, Collection<? extends BlockPos> blocks) {
        if (blocks == null || blocks.isEmpty()) return blocks;
        boolean protect = FactionConfig.get().warfare.hqCoreExplosionProtection;
        FactionData data = protect ? FactionData.get(level.getServer()) : null;
        var dim = level.dimension().location();

        List<BlockPos> allowed = new ArrayList<>(blocks.size());
        for (BlockPos pos : blocks) {
            if (EventManager.isEventCrate(level, pos)) continue;
            if (protect && data != null) {
                String owner = data.hqOwnerAt(dim, pos);
                if (owner != null) {
                    FactionConfig.FactionDef def = FactionConfig.def(owner);
                    if (def == null || def.protectHqFromExplosions) {
                        continue; // Keep HQ core block intact!
                    }
                }
            }
            allowed.add(pos);
        }
        RegenerationManager.recordExplosionBlocks(level, allowed);
        return allowed;
    }

    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getPlayer() instanceof ServerPlayer player)) return;
        if (player.isCreative()) return;
        BlockPos pos = event.getPos();
        FactionData data = FactionData.get(level.getServer());
        String owner = data.hqOwnerAt(level.dimension().location(), pos);
        if (owner == null) return;
        String mine = data.factionOf(player.getUUID());
        if (!owner.equals(mine) && data.relation(owner, mine) != FactionData.Relation.ALLY) {
            event.setCanceled(true);
        }
    }

    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (player.isCreative()) return;
        FactionData data = FactionData.get(level.getServer());
        String owner = data.hqOwnerAt(level.dimension().location(), event.getPos());
        if (owner == null) return;
        String mine = data.factionOf(player.getUUID());
        if (!owner.equals(mine) && data.relation(owner, mine) != FactionData.Relation.ALLY) {
            event.setCanceled(true);
        }
    }

    public static void onAttack(LivingAttackEvent event) {
        var victim = event.getEntity();
        Entity attacker = event.getSource().getEntity();
        if (attacker == victim) return;
        if (blocksCombat(attacker, victim, FactionConfig.get().diplomacy.friendlyFire)) event.setCanceled(true);
    }

    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (blocksCombat(event.getEntity(), event.getNewTarget(), false)) event.setCanceled(true);
    }

    public static boolean blocksCombat(Entity attacker, Entity victim, boolean friendlyFire) {
        if (attacker == null || victim == null || !(attacker.level() instanceof ServerLevel level)) return false;
        String a = CombinedArmsManager.factionOf(attacker);
        String b = CombinedArmsManager.factionOf(victim);
        if (a == null || b == null) return false;
        if (a.equals(b)) return !friendlyFire;
        return FactionData.get(level.getServer()).relation(a, b) != FactionData.Relation.WAR;
    }
}
