package dev.frontline.field;

import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.events.EventManager;
import dev.frontline.factions.FactionData;
import dev.frontline.items.ModItems;
import dev.frontline.items.WalletItem;
import dev.frontline.loot.LootManager;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.items.ItemHandlerHelper;

public final class FieldOpsManager extends SavedData {
    private static final long KIT_COOLDOWN = 3 * 1200L;
    private static final long RECOVERY_COOLDOWN = 5 * 1200L;
    private static final long SORTIE_COOLDOWN = 10 * 1200L;
    private final Map<UUID, Long> kits = new HashMap<>();
    private final Map<UUID, Long> recoveries = new HashMap<>();
    private long nextSortie;

    public static FieldOpsManager get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FieldOpsManager::load,
                FieldOpsManager::new, "frontline_field_ops");
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flfield")
                .then(Commands.literal("recover").executes(ctx -> {
                    if (!(ctx.getSource().getEntity() instanceof ServerPlayer player) || player.isSpectator()) return 0;
                    return get(player.getServer()).recover(player) ? 1 : 0;
                })));
    }

    public static String panel(ServerPlayer player, java.util.List<Row> rows) {
        var manager = get(player.getServer());
        long now = time(player);
        long kit = Math.max(0, (manager.kits.getOrDefault(player.getUUID(), 0L) - now + 19) / 20);
        long sortie = Math.max(0, (manager.nextSortie - now + 19) / 20);
        rows.add(new Row("Полевой комплект", "Бесплатно · " + remaining(kit), "field_kit", "", kit == 0));
        rows.add(new Row("Внести в казну", "Перевод из инвентаря и кошелька · готово", "field_deposit", "", true));
        rows.add(new Row("Точка сбора", "Бесплатно · готово", "field_rally", "", true));
        rows.add(new Row("Вызвать аирдроп", "Бесплатно · " + remaining(sortie), "field_airdrop", "", sortie == 0));
        rows.add(new Row("Вызвать конвой", "Бесплатно · " + remaining(sortie), "field_convoy", "", sortie == 0));
        rows.add(new Row("Следующее случайное событие", EventManager.nextRandomTimer(player.getServer())));
        return EventManager.panelTimer(player.getServer());
    }

    private static String remaining(long seconds) {
        return seconds == 0 ? "готово" : "КД " + seconds + " с";
    }

    public static void useConsole(ServerPlayer player, String action, BlockPos pos) {
        MinecraftServer server = player.getServer();
        FactionData factions = FactionData.get(server);
        var faction = factions.state(factions.factionOf(player.getUUID()));
        var level = player.serverLevel();
        if (faction == null || !pos.equals(faction.hqCenter) || !level.dimension().location().equals(faction.hqDimension)) {
            tell(player, "Откройте КП в ядре своего штаба.");
            return;
        }

        FieldOpsManager data = get(server);
        switch (action) {
            case "field_kit" -> data.issueKit(player);
            case "field_deposit" -> deposit(player, factions, faction);
            case "field_rally" -> rally(player, level);
            case "field_airdrop", "field_convoy" -> data.requestSortie(player, action.equals("field_convoy"));
        }
    }

    private static void deposit(ServerPlayer player, FactionData factions, FactionData.FactionState faction) {
        long credits = WalletItem.totalInInventory(player);
        if (credits == 0) {
            tell(player, "В кошельках и инвентаре нет кредитов.");
            return;
        }
        if (credits == Long.MAX_VALUE || credits > Long.MAX_VALUE - faction.treasury) {
            tell(player, "Казна переполнена.");
            return;
        }
        WalletItem.clearCredits(player);
        factions.addTreasury(faction.id, credits);
        tell(player, "В казну внесено " + credits + " кр. Баланс фракции: " + faction.treasury + " кр.");
    }

    private void issueKit(ServerPlayer player) {
        long now = time(player);
        if (onCooldown(player, kits.getOrDefault(player.getUUID(), 0L), now, "Следующий комплект")) return;

        ItemStack pistol = LootManager.taczReward(true, ResourceLocation.fromNamespaceAndPath("tacz", "glock_17"), 1);
        ItemStack ammo = LootManager.taczReward(false, ResourceLocation.fromNamespaceAndPath("tacz", "9mm"), 36);
        if (pistol.isEmpty() || ammo.isEmpty()) {
            tell(player, "Комплект недоступен: проверьте пистолет и патроны в паке TaCZ.");
            return;
        }
        reserve(kits, player, now, KIT_COOLDOWN);
        give(player, pistol);
        give(player, ammo);
        ItemStack bandages = LootManager.reward(ResourceLocation.fromNamespaceAndPath("marbledsfirstaid", "bandages"), 2);
        give(player, bandages);
        give(player, new ItemStack(Items.BREAD, 3));
        tell(player, "Выдан базовый комплект: пистолет, патроны, еда" + (bandages.isEmpty() ? "." : " и бинты."));
    }

    private boolean recover(ServerPlayer player) {
        long now = time(player);
        if (onCooldown(player, recoveries.getOrDefault(player.getUUID(), 0L), now, "Следующая замена снаряжения")) return false;
        boolean issued = giveIfMissing(player, ModItems.TERMINAL.get());
        issued |= giveIfMissing(player, ModItems.COMMAND_TABLET.get());
        issued |= giveIfMissing(player, ModItems.WALLET.get());

        FactionData factions = FactionData.get(player.getServer());
        var faction = factions.state(factions.factionOf(player.getUUID()));
        var level = player.serverLevel();
        if (faction == null || faction.hqCenter == null || (level.dimension().location().equals(faction.hqDimension)
                && level.hasChunkAt(faction.hqCenter) && !level.getBlockState(faction.hqCenter).is(ModBlocks.HQ_CONSOLE.get()))) {
            issued |= giveIfMissing(player, ModBlocks.HQ_CONSOLE_ITEM.get());
        }
        if (!issued) {
            tell(player, "Всё снаряжение связи уже при вас. Если КП потерян, подойдите к месту штаба или закажите новый КП в терминале.");
            return false;
        }
        reserve(recoveries, player, now, RECOVERY_COOLDOWN);
        tell(player, "Отсутствующее снаряжение связи восстановлено.");
        return true;
    }

    private static boolean giveIfMissing(ServerPlayer player, Item item) {
        if (player.getInventory().countItem(item) > 0) return false;
        give(player, new ItemStack(item));
        return true;
    }

    private static void give(ServerPlayer player, ItemStack item) {
        if (!item.isEmpty()) ItemHandlerHelper.giveItemToPlayer(player, item);
    }

    private static void rally(ServerPlayer player, ServerLevel level) {
        BlockPos feet = player.blockPosition();
        BlockPos floor = feet.below();
        if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                || !level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()) {
            tell(player, "Для точки сбора встаньте на ровный пол рядом с КП.");
            return;
        }
        player.setRespawnPosition(level.dimension(), feet, player.getYRot(), true, false);
        tell(player, "Точка сбора установлена. Здесь вы появитесь после гибели.");
    }

    private void requestSortie(ServerPlayer player, boolean convoy) {
        long now = time(player);
        if (onCooldown(player, nextSortie, now, "Следующая вылазка")) return;
        String failure = EventManager.requestSortie(player, convoy);
        if (failure != null) {
            tell(player, failure);
            return;
        }
        nextSortie = now + SORTIE_COOLDOWN;
        setDirty();
    }

    private void reserve(Map<UUID, Long> cooldown, ServerPlayer player, long now, long duration) {
        cooldown.values().removeIf(until -> until <= now);
        cooldown.put(player.getUUID(), now + duration);
        setDirty();
    }

    private static long time(ServerPlayer player) {
        return player.getServer().overworld().getGameTime();
    }

    private static boolean onCooldown(ServerPlayer player, long until, long now, String label) {
        if (until <= now) return false;
        tell(player, label + " через " + ((until - now + 19) / 20) + " с.");
        return true;
    }

    private static void tell(ServerPlayer player, String message) {
        player.sendSystemMessage(Component.literal("§6[ВЫЛАЗКА] §f" + message));
    }

    private static FieldOpsManager load(CompoundTag tag) {
        FieldOpsManager data = new FieldOpsManager();
        data.nextSortie = tag.getLong("nextSortie");
        readCooldowns(tag.getCompound("kits"), data.kits);
        readCooldowns(tag.getCompound("recoveries"), data.recoveries);
        return data;
    }

    private static void readCooldowns(CompoundTag tag, Map<UUID, Long> cooldowns) {
        for (String key : tag.getAllKeys()) {
            try {
                cooldowns.put(UUID.fromString(key), tag.getLong(key));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    private static CompoundTag saveCooldowns(Map<UUID, Long> cooldowns) {
        CompoundTag tag = new CompoundTag();
        cooldowns.forEach((player, until) -> tag.putLong(player.toString(), until));
        return tag;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putLong("nextSortie", nextSortie);
        tag.put("kits", saveCooldowns(kits));
        tag.put("recoveries", saveCooldowns(recoveries));
        return tag;
    }
}
