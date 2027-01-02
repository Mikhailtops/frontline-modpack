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

public final class BarracksPostBlock extends Block {
    public BarracksPostBlock(Properties properties) {
        super(properties);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level instanceof ServerLevel server && placer instanceof ServerPlayer player) {
            String fac = FactionData.get(server.getServer()).factionOf(player.getUUID());
            if (fac != null) {
                HqBuildingsManager.bindBarracks(server, player, fac, pos.above());
            } else {
                player.sendSystemMessage(Component.literal("§eСначала выберите фракцию через КП (Штабной терминал)."));
            }
        }
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer && hand == InteractionHand.MAIN_HAND) {
            dev.frontline.field.Operations.open(serverPlayer, dev.frontline.net.OperationsPacket.Panel.BARRACKS, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
