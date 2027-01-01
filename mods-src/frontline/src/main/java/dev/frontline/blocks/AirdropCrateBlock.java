package dev.frontline.blocks;

import dev.frontline.events.EventManager;
import dev.frontline.loot.SupplyCrateBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;

public final class AirdropCrateBlock extends SupplyCrateBlock {
    public static final BooleanProperty LOCKED = BooleanProperty.create("locked");

    public AirdropCrateBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LOCKED);
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return state.getValue(LOCKED) && !player.isCreative() ? 0 : super.getDestroyProgress(state, player, level, pos);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!state.getValue(LOCKED)) return super.use(state, level, pos, player, hand, hit);
        if (player instanceof ServerPlayer serverPlayer && !player.isSpectator()) {
            EventManager.decode(serverPlayer, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
