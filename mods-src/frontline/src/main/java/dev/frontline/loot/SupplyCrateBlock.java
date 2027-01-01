package dev.frontline.loot;

import dev.frontline.blocks.ModBlocks;
import dev.frontline.events.EventManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class SupplyCrateBlock extends BaseEntityBlock {
    public SupplyCrateBlock(Properties properties) {
        super(properties);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Crate(pos, state);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof Crate crate) {
            player.openMenu(crate);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!level.isClientSide && !state.is(replacement.getBlock()) && level.getBlockEntity(pos) instanceof Crate crate) {
            Containers.dropContents(level, pos, crate);
        }
        super.onRemove(state, level, pos, replacement, moved);
    }

    public static final class Crate extends RandomizableContainerBlockEntity {
        private NonNullList<ItemStack> items = NonNullList.withSize(27, ItemStack.EMPTY);

        public Crate(BlockPos pos, BlockState state) {
            super(ModBlocks.SUPPLY_CRATE_TYPE.get(), pos, state);
        }

        @Override
        public int getContainerSize() { return items.size(); }

        @Override
        protected Component getDefaultName() { return Component.translatable(getBlockState().getBlock().getDescriptionId()); }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return !getPersistentData().contains(EventManager.CRATE_KEY) && super.canPlaceItem(slot, stack);
        }

        @Override
        protected NonNullList<ItemStack> getItems() { return items; }

        @Override
        protected void setItems(NonNullList<ItemStack> items) { this.items = items; }

        @Override
        protected AbstractContainerMenu createMenu(int id, Inventory inventory) {
            if (!getPersistentData().hasUUID(EventManager.CRATE_KEY)) return ChestMenu.threeRows(id, inventory, this);
            return new ChestMenu(MenuType.GENERIC_9x3, id, inventory, this, 3) {
                @Override
                protected Slot addSlot(Slot slot) {
                    if (slot.container != Crate.this) return super.addSlot(slot);
                    return super.addSlot(new Slot(Crate.this, slot.getContainerSlot(), slot.x, slot.y) {
                        @Override
                        public boolean mayPlace(ItemStack stack) {
                            return false;
                        }
                    });
                }

                @Override
                public ItemStack quickMoveStack(Player player, int slot) {
                    return slot < getContainerSize() ? super.quickMoveStack(player, slot) : ItemStack.EMPTY;
                }
            };
        }

        @Override
        public void load(net.minecraft.nbt.CompoundTag tag) {
            super.load(tag);
            items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
            if (!tryLoadLootTable(tag)) net.minecraft.world.ContainerHelper.loadAllItems(tag, items);
        }

        @Override
        protected void saveAdditional(net.minecraft.nbt.CompoundTag tag) {
            super.saveAdditional(tag);
            if (!trySaveLootTable(tag)) net.minecraft.world.ContainerHelper.saveAllItems(tag, items);
        }
    }
}
