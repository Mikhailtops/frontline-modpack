package dev.frontline.blocks;

import dev.frontline.factions.FactionData;
import dev.frontline.garrison.GarrisonConfig;
import dev.frontline.zones.ControlPointConfig;
import dev.frontline.zones.ControlPointManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class ControlPointBeaconBlock extends Block {
    private static final String[] ORDER = {"center", "depot", "factory", "bridge", "airfield"};

    public ControlPointBeaconBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!(level instanceof ServerLevel sl) || !(placer instanceof ServerPlayer sp)) return;

        ControlPointManager mgr = ControlPointManager.get(sl.getServer());
        String picked = null;
        for (String id : ORDER) {
            ControlPointManager.PointState existing = mgr.allStates().get(id);
            if (existing == null || existing.pos == null) {
                picked = id;
                break;
            }
        }
        if (picked == null) {
            sp.sendSystemMessage(Component.literal(
                    "§e[ТОЧКА] Все 5 контрольных точек уже размещены! Сломай старый маяк или используй /flpoint set <id>."));
            return;
        }
        bindPoint(sl, sp, mgr, picked, pos.immutable());
    }

    private static void bindPoint(ServerLevel sl, ServerPlayer sp, ControlPointManager mgr, String id, BlockPos pos) {
        ControlPointConfig.PointDef def = ControlPointConfig.def(id);
        ControlPointManager.PointState ps = mgr.allStates().computeIfAbsent(id, k -> new ControlPointManager.PointState());
        ps.id = id;
        ps.dimension = sl.dimension().location();
        ps.pos = pos;
        String startOwner = GarrisonConfig.get().startingControlPointsOwner;
        if ((ps.ownerFaction == null || ps.ownerFaction.isBlank()) && startOwner != null && !startOwner.isBlank()) {
            ps.ownerFaction = startOwner.toLowerCase();
        }
        mgr.setDirty();
        ControlPointManager.syncAll(sl.getServer());
        String name = def != null ? def.displayName : id;
        sp.sendSystemMessage(Component.literal("§a[ТОЧКА] Установлен маяк «" + name + "» (§f" + id
                + "§a) на " + pos.toShortString() + "! (Дым и зона на карте [M] активны)"));
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!(level instanceof ServerLevel sl) || !(player instanceof ServerPlayer sp)) {
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        ControlPointManager mgr = ControlPointManager.get(sl.getServer());
        FactionData fdata = FactionData.get(sl.getServer());
        for (ControlPointManager.PointState ps : mgr.allStates().values()) {
            if (pos.equals(ps.pos) && sl.dimension().location().equals(ps.dimension)) {
                ControlPointConfig.PointDef def = ControlPointConfig.def(ps.id);
                String name = def != null ? def.displayName : ps.id;
                String owner = (ps.ownerFaction == null || ps.ownerFaction.isBlank())
                        ? "нейтральная" : fdata.displayName(ps.ownerFaction);
                int pct = Math.min(100, (ps.progressTicks * 100) / Math.max(5, ControlPointConfig.get().captureTimeSeconds));
                sp.sendSystemMessage(Component.literal("§6[ТОЧКА] §f" + name + " (" + ps.id + ") §7| Владелец: §a"
                        + owner + (pct > 0 ? " §7| Захват: §e" + pct + "%" : "")));
                return InteractionResult.CONSUME;
            }
        }
        sp.sendSystemMessage(Component.literal("§7[ТОЧКА] Маяк не привязан (все 5 точек уже стоят)."));
        return InteractionResult.CONSUME;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
            ControlPointManager mgr = ControlPointManager.get(sl.getServer());
            String removeId = null;
            for (var e : mgr.allStates().entrySet()) {
                ControlPointManager.PointState ps = e.getValue();
                if (pos.equals(ps.pos) && sl.dimension().location().equals(ps.dimension)) {
                    removeId = e.getKey();
                    break;
                }
            }
            if (removeId != null) {
                mgr.allStates().remove(removeId);
                mgr.setDirty();
                ControlPointManager.syncAll(sl.getServer());
            }
        }
        super.onRemove(state, level, pos, newState, isMoving);
    }
}
