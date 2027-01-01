package dev.frontline.blocks;

import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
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

public final class HqConsoleBlock extends Block {
    public HqConsoleBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server && placer instanceof ServerPlayer player) {
            FactionData fdata = FactionData.get(server.getServer());
            String fac = fdata.factionOf(player.getUUID());
            if (fac != null) {
                FactionData.FactionState st = fdata.state(fac);
                if (st != null && st.hqCenter == null) {
                    fdata.setHq(fac, server.dimension().location(), pos, 64);
                    dev.frontline.zones.ControlPointManager.syncAll(server.getServer());
                    player.sendSystemMessage(Component.literal("§a[КП] Штаб фракции «" + fdata.displayName(fac)
                            + "» создан здесь (защита r=64)! Откройте КП, чтобы получить стартовые модули фракции."));
                }
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && !player.isSpectator()) {
            HqBuildingsManager.openConsole(serverPlayer, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
