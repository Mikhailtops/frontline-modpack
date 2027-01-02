package dev.frontline.terminal;

import dev.frontline.economy.MarketEconomy;
import dev.frontline.factions.FactionData;
import dev.frontline.items.ModItems;
import dev.frontline.items.WalletItem;
import dev.frontline.loot.LootManager;
import dev.frontline.net.OperationsPacket.Row;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public final class TradeIn {
    private static final Map<String, Integer> SALVAGE = Map.ofEntries(
            Map.entry("frontline:black_box", 800), Map.entry("tacz:modern_kinetic_gun", 300),
            Map.entry("tacz:ammo", 4), Map.entry("superbwarfare:rpg_rocket_standard", 65),
            Map.entry("superbwarfare:rifle_ammo_box", 100), Map.entry("minecraft:iron_ingot", 5),
            Map.entry("minecraft:copper_ingot", 3), Map.entry("minecraft:redstone", 3),
            Map.entry("marbledsfirstaid:medkit", 48), Map.entry("minecraft:bread", 3));
    private record Quote(String marketKey, long credits) {}

    private TradeIn() {}

    private static Quote quote(ServerPlayer player, ItemStack stack) {
        if (stack.isEmpty()) return null;
        var item = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (LootManager.reward(item, 1).isEmpty()) return null;
        String id = item.toString();
        if (id.equals("tacz:modern_kinetic_gun") || id.equals("tacz:ammo")) {
            boolean gun = id.equals("tacz:modern_kinetic_gun");
            var variant = ResourceLocation.tryParse(stack.hasTag() ? stack.getTag().getString(gun ? "GunId" : "AmmoId") : "");
            if (variant == null || LootManager.taczReward(gun, variant, 1).isEmpty()) return null;
        }
        String key = id;
        double base = SALVAGE.getOrDefault(id, 0);
        for (var offer : TerminalManager.offers()) {
            if (!offer.entitySpawn() && TerminalManager.requiresSignal(offer.id()) && offer.targetId().equals(id)) {
                key = offer.id();
                base = (double) offer.cost() / offer.quantity();
                break;
            }
        }
        if (base == 0 && (item.getNamespace().equals("lrarmor") || item.getNamespace().equals("marbledsarsenal"))
                && stack.isDamageableItem()) base = 100;
        double condition = stack.isDamageableItem() ? 1.0 - (double) stack.getDamageValue() / stack.getMaxDamage() : 1.0;
        long price = (long) Math.floor(base * MarketEconomy.sellRatio() * condition * stack.getCount()
                * MarketEconomy.multiplier(player.getServer(), key));
        return price > 0 ? new Quote(key, price) : null;
    }

    private static String slotKey(int slot, ItemStack stack) {
        return slot + ":" + stack.save(new CompoundTag()).hashCode();
    }

    private static ItemStack wallet(ServerPlayer player) {
        for (var stack : player.getInventory().items) if (stack.is(ModItems.WALLET.get())) return stack;
        return ItemStack.EMPTY;
    }

    public static String panel(ServerPlayer player, List<Row> rows) {
        var factions = FactionData.get(player.getServer());
        boolean treasury = factions.factionOf(player.getUUID()) != null;
        boolean pocket = !wallet(player).isEmpty();
        var main = player.getInventory().items;
        for (int slot = 0; slot < main.size(); slot++) {
            ItemStack stack = main.get(slot);
            var quote = quote(player, stack);
            if (quote == null) continue;
            String detail = "Слот " + (slot + 1) + " · " + quote.credits + " кр.";
            String label = stack.getHoverName().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents title
                    ? title.getKey() + " ×" + stack.getCount() : stack.getHoverName().getString() + " ×" + stack.getCount();
            String arg = slotKey(slot, stack);
            rows.add(new Row(label, detail, "sell_treasury", arg, treasury && !player.isCreative()));
            rows.add(new Row(label, detail, "sell_wallet", arg, pocket && !player.isCreative()));
        }
        return "Выкуп " + Math.round(MarketEconomy.sellRatio() * 100) + "% · продаётся весь стак";
    }

    public static void sell(ServerPlayer player, String action, String argument) {
        if (player.isCreative() || (!action.equals("sell_treasury") && !action.equals("sell_wallet"))) return;
        var main = player.getInventory().items;
        int slot = argument.indexOf(':');
        if (slot < 1) return;
        try { slot = Integer.parseInt(argument.substring(0, slot)); }
        catch (NumberFormatException e) { return; }
        if (slot < 0 || slot >= main.size()) return;
        ItemStack stack = main.get(slot);
        if (!argument.equals(slotKey(slot, stack))) return;
        var quote = quote(player, stack);
        if (quote == null) return;
        var factions = FactionData.get(player.getServer());
        String faction = factions.factionOf(player.getUUID());
        if (action.equals("sell_treasury")) {
            if (faction == null || factions.state(faction).treasury > Long.MAX_VALUE - quote.credits) return;
            factions.addTreasury(faction, quote.credits);
        } else {
            ItemStack wallet = wallet(player);
            if (wallet.isEmpty() || WalletItem.balance(wallet) > Long.MAX_VALUE - quote.credits) return;
            WalletItem.add(wallet, quote.credits);
        }
        main.set(slot, ItemStack.EMPTY);
        player.getInventory().setChanged();
        MarketEconomy.recordSell(player.getServer(), quote.marketKey);
        player.displayClientMessage(Component.literal("Скупка: получено " + quote.credits + " кр."), true);
        TerminalManager.sendState(player, false);
    }
}
