package dev.frontline.items;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class WalletItem extends Item {
    private static final String BALANCE = "fl_balance";

    public WalletItem(Properties properties) {
        super(properties);
    }

    public static long balance(ItemStack stack) {
        return stack.hasTag() ? Math.max(0L, stack.getTag().getLong(BALANCE)) : 0L;
    }

    public static void add(ItemStack stack, long delta) {
        long next = Math.max(0L, balance(stack) + delta);
        stack.getOrCreateTag().putLong(BALANCE, next);
    }

    public static boolean spend(ItemStack stack, long amount) {
        long cur = balance(stack);
        if (amount < 0 || cur < amount) return false;
        stack.getOrCreateTag().putLong(BALANCE, cur - amount);
        return true;
    }

    public static long totalInInventory(Player player) {
        long sum = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(ModItems.WALLET.get())) sum += balance(s);
            else sum += (long) CreditItems.valueOf(s.getItem()) * s.getCount();
        }
        return sum;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            if (player.isShiftKeyDown()) {
                long deposited = 0;
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    ItemStack s = player.getInventory().getItem(i);
                    int v = CreditItems.valueOf(s.getItem());
                    if (v > 0) {
                        deposited += (long) v * s.getCount();
                        s.setCount(0);
                    }
                }
                add(stack, deposited);
                player.sendSystemMessage(Component.literal("§aЗачислено в кошелёк: " + deposited
                        + " | Баланс: " + balance(stack)));
            } else {
                player.sendSystemMessage(Component.literal("§6Кошелёк: §a" + balance(stack)
                        + "§r кредитов (Shift+ПКМ — внести кредиты из инвентаря)"));
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
