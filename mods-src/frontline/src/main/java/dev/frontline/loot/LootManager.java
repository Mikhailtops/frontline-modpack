package dev.frontline.loot;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.factions.FactionData;
import dev.frontline.loot.LootConfig.Tier;
import dev.frontline.zones.ControlPointManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.Event;

public final class LootManager extends SavedData {
    private static final String PERSONAL = "fl_player_placed";
    private static final String TRACKED = "fl_loot_tracked";
    private static final long STOCKED = -1;
    private static final Set<String> MILITARY_POINTS = Set.of("airfield", "depot", "factory");

    private record Stock(Tier tier, long depletedAt) {}
    private record Target(Container inventory, List<RandomizableContainerBlockEntity> parts) {}
    private record Click(ServerLevel level, BlockPos pos, int tick) {}
    private record Opened(ChestMenu menu, Target target) {}
    private record Choice(ResourceLocation id, ResourceLocation variant, LootConfig.Entry entry) {}

    private final Map<Long, Stock> stocks = new HashMap<>();
    private long nextCrateAttempt;

    private static final Map<ServerPlayer, Click> clicks = new WeakHashMap<>();
    private static final Map<ServerPlayer, Opened> opened = new WeakHashMap<>();
    private static LootConfig.Loaded settings;
    private static TaczLoot tacz;

    private static LootManager data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(LootManager::load, LootManager::new, "frontline_loot");
    }

    public static void started(ServerStartedEvent event) {
        reload();
    }

    public static void stopping(ServerStoppingEvent event) {
        clicks.clear();
        opened.clear();
        settings = null;
        tacz = null;
    }

    private static boolean reload() {
        try {
            settings = LootConfig.load();
            tacz = new TaczLoot();
            return true;
        } catch (IOException | RuntimeException e) {
            // Suspend issuance until the exclusions are readable again.
            settings = null;
            LogUtils.getLogger().error("Could not load Frontline loot; issuance is paused.", e);
            return false;
        }
    }

    private static boolean enabled() {
        return settings != null && settings.config().enabled();
    }

    private static RandomizableContainerBlockEntity containerAt(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        var entity = level.getBlockEntity(pos);
        if (entity instanceof ChestBlockEntity chest) return chest;
        if (entity instanceof BarrelBlockEntity barrel) return barrel;
        if (entity instanceof SupplyCrateBlock.Crate crate && crate.getBlockState().is(ModBlocks.SUPPLY_CRATE.get())) return crate;
        return null;
    }

    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer) || !(event.getLevel() instanceof ServerLevel level)) return;
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            multi.getReplacedBlockSnapshots().forEach(snapshot -> markPersonal(level, snapshot.getPos()));
        } else {
            markPersonal(level, event.getPos());
        }
    }

    private static void markPersonal(ServerLevel level, BlockPos pos) {
        var container = containerAt(level, pos);
        if (container == null) return;
        container.getPersistentData().putBoolean(PERSONAL, true);
        container.setChanged();
        forget(level, pos);
    }

    public static void broken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level && containerAt(level, event.getPos()) != null) {
            forget(level, event.getPos());
        }
    }

    private static void forget(ServerLevel level, BlockPos pos) {
        var data = data(level);
        if (data.stocks.remove(pos.asLong()) != null) data.setDirty();
    }

    public static void clicked(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        clicks.remove(player);
        if (event.getUseBlock() != Event.Result.DENY && containerAt(player.serverLevel(), event.getPos()) instanceof ChestBlockEntity) {
            clicks.put(player, new Click(player.serverLevel(), event.getPos().immutable(), player.serverLevel().getServer().getTickCount()));
        }
    }

    public static void opened(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Click click = clicks.remove(player);
        if (!enabled() || player.isSpectator() || !(event.getContainer() instanceof ChestMenu menu)) return;
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) return;
        Target target = menuTarget(level, menu.getContainer(), click);
        if (target == null || !eligible(level, target)) return;
        opened.put(player, new Opened(menu, target));
        if (!target.inventory.isEmpty()) return;

        var data = data(level);
        Stock stock = data.stock(target);
        if (stock != null && stock.depletedAt == STOCKED) {
            data.mark(target, new Stock(stock.tier, level.getGameTime()));
            return;
        }
        long delay = settings.config().respawnMinutes() * 1200L;
        if (stock != null && level.getGameTime() - stock.depletedAt < delay) return;
        Tier tier = stock != null ? stock.tier : tierAt(level, target.parts.get(0));
        if (fill(level, target, tier)) menu.broadcastChanges();
    }

    public static void closed(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Opened session = opened.remove(player);
        if (session == null || session.menu != event.getContainer() || !session.target.inventory.isEmpty()) return;
        if (!(session.target.parts.get(0).getLevel() instanceof ServerLevel level)) return;
        if (session.target.parts.stream().anyMatch(part -> containerAt(level, part.getBlockPos()) != part)) return;
        var data = data(level);
        Stock stock = data.stock(session.target);
        if (stock != null && stock.depletedAt == STOCKED) {
            data.mark(session.target, new Stock(stock.tier, level.getGameTime()));
        }
    }

    private static Target menuTarget(ServerLevel level, Container inventory, Click click) {
        if (inventory instanceof RandomizableContainerBlockEntity part
                && containerAt(level, part.getBlockPos()) == part) {
            return new Target(inventory, List.of(part));
        }
        if (!(inventory instanceof CompoundContainer pair) || click == null || click.level != level
                || click.tick != level.getServer().getTickCount()) return null;
        Target target = targetAt(level, click.pos);
        return target != null && target.parts.size() == 2 && target.parts.stream().allMatch(pair::contains)
                ? new Target(inventory, target.parts) : null;
    }

    private static Target targetAt(ServerLevel level, BlockPos pos) {
        var part = containerAt(level, pos);
        if (part == null) return null;
        var state = part.getBlockState();
        if (part instanceof ChestBlockEntity && state.hasProperty(ChestBlock.TYPE)
                && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            var other = containerAt(level, pos.relative(ChestBlock.getConnectedDirection(state)));
            if (!(other instanceof ChestBlockEntity) || !(state.getBlock() instanceof ChestBlock chest)) return null;
            Container inventory = ChestBlock.getContainer(chest, state, level, pos, true);
            return inventory instanceof CompoundContainer pair && pair.contains(part) && pair.contains(other)
                    ? new Target(inventory, List.of(part, other)) : null;
        }
        return new Target(part, List.of(part));
    }

    private static boolean eligible(ServerLevel level, Target target) {
        for (var part : target.parts) {
            if (part.getPersistentData().getBoolean(PERSONAL)
                    || part.saveWithoutMetadata().contains("LootTable", Tag.TAG_STRING)
                    || nearHq(level, part.getBlockPos())) return false;
        }
        return true;
    }

    private static boolean nearHq(ServerLevel level, BlockPos pos) {
        for (var faction : FactionData.get(level.getServer()).allStates().values()) {
            if (faction.hqCenter == null || !level.dimension().location().equals(faction.hqDimension)) continue;
            double radius = Math.max(settings.config().minHqDistance(), faction.hqRadius);
            if (horizontalDistanceSquared(pos, faction.hqCenter) <= radius * radius) return true;
        }
        return false;
    }

    private static double horizontalDistanceSquared(BlockPos a, BlockPos b) {
        double x = (double) a.getX() - b.getX();
        double z = (double) a.getZ() - b.getZ();
        return x * x + z * z;
    }

    private static Tier tierAt(ServerLevel level, RandomizableContainerBlockEntity part) {
        if (part instanceof SupplyCrateBlock.Crate) return Tier.AIRDROP;
        BlockPos pos = part.getBlockPos();
        boolean nearMilitary = ControlPointManager.get(level.getServer()).allStates().entrySet().stream()
                .filter(entry -> MILITARY_POINTS.contains(entry.getKey()))
                .map(Map.Entry::getValue)
                .anyMatch(point -> point.pos != null && level.dimension().location().equals(point.dimension)
                        && horizontalDistanceSquared(pos, point.pos) <= 80 * 80);
        int height = pos.getY() - level.getSeaLevel();
        int roll = level.random.nextInt(100);
        if (nearMilitary && roll < (height >= 20 ? 80 : 65)) return Tier.MILITARY;
        if (nearMilitary || roll < (height >= 20 ? 42 : 22)) return Tier.POLICE;
        return Tier.CIVILIAN;
    }

    private static boolean fill(ServerLevel level, Target target, Tier tier) {
        if (!enabled() || !eligible(level, target) || !target.inventory.isEmpty()) return false;
        if (!fillPool(level, target.inventory, tier)) return false;
        data(level).mark(target, new Stock(tier, STOCKED));
        return true;
    }

    public static boolean fillPool(ServerLevel level, Container inventory, Tier tier) {
        if (settings == null || !inventory.isEmpty()) return false;
        var pool = settings.config().pools().get(tier.id());
        List<Choice> choices = choices(pool);
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) slots.add(i);
        Collections.shuffle(slots, new Random(level.random.nextLong()));
        int rolls = Math.min(slots.size(), pool.minRolls() + level.random.nextInt(pool.maxRolls() - pool.minRolls() + 1));
        int filled = 0;
        while (filled < rolls && !choices.isEmpty()) {
            int ticket = level.random.nextInt(choices.stream().mapToInt(c -> c.entry.weight()).sum());
            int selected = 0;
            while (ticket >= choices.get(selected).entry.weight()) ticket -= choices.get(selected++).entry.weight();
            Choice choice = choices.remove(selected);
            ItemStack stack = stack(level, choice);
            if (!stack.isEmpty()) inventory.setItem(slots.get(filled++), stack);
        }
        if (filled == 0) return false;
        inventory.setChanged();
        return true;
    }

    public static ItemStack reward(ResourceLocation id, int count) {
        if (count <= 0 || settings == null || settings.excluded().contains(id)
                || !BuiltInRegistries.ITEM.containsKey(id)) return ItemStack.EMPTY;
        var item = BuiltInRegistries.ITEM.get(id);
        return new ItemStack(item, Math.min(count, item.getMaxStackSize()));
    }

    public static ItemStack taczReward(boolean gun, ResourceLocation variant, int count) {
        var item = gun ? TaczLoot.GUN : TaczLoot.AMMO;
        if (reward(item, count).isEmpty() || settings.excluded().contains(variant)
                || tacz == null || !tacz.contains(item, variant)) return ItemStack.EMPTY;
        ItemStack stack = tacz.create(item, variant, count);
        if (!stack.isEmpty()) stack.setCount(Math.min(stack.getCount(), stack.getMaxStackSize()));
        return stack;
    }

    private static List<Choice> choices(LootConfig.Pool pool) {
        var result = new ArrayList<Choice>();
        for (var entry : pool.entries()) {
            var id = ResourceLocation.tryParse(entry.item());
            if (!BuiltInRegistries.ITEM.containsKey(id) || settings.excluded().contains(id)
                    || BuiltInRegistries.ITEM.get(id) == Items.AIR) continue;
            var variant = entry.variant() == null ? null : ResourceLocation.tryParse(entry.variant());
            boolean isTacz = id.equals(TaczLoot.GUN) || id.equals(TaczLoot.AMMO);
            if (isTacz && (settings.excluded().contains(variant == null ? id : variant) || !tacz.contains(id, variant))) continue;
            if (!isTacz && variant != null) continue;
            result.add(new Choice(id, variant, entry));
        }
        return result;
    }

    private static ItemStack stack(ServerLevel level, Choice choice) {
        var entry = choice.entry;
        int count = entry.minCount() + level.random.nextInt(entry.maxCount() - entry.minCount() + 1);
        ItemStack stack = choice.variant == null ? new ItemStack(BuiltInRegistries.ITEM.get(choice.id), count)
                : tacz.create(choice.id, choice.variant, count);
        if (!stack.isEmpty()) stack.setCount(Math.min(stack.getCount(), stack.getMaxStackSize()));
        return stack;
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !enabled()) return;
        int interval = settings.config().supplyCrateIntervalMinutes();
        if (interval == 0) return;
        ServerLevel level = event.getServer().overworld();
        if (level.getGameTime() % 20 != 0) return;
        var players = level.getPlayers(player -> !player.isSpectator());
        if (players.isEmpty()) return;
        LootManager data = data(level);
        long now = level.getGameTime();
        if (data.nextCrateAttempt == 0) {
            data.scheduleCrate(now + interval * 1200L);
            return;
        }
        if (now < data.nextCrateAttempt) return;
        BlockPos origin = players.get(level.random.nextInt(players.size())).blockPosition();
        for (int i = 0; i < 12; i++) {
            int x = origin.getX() + level.random.nextInt(129) - 64;
            int z = origin.getZ() + level.random.nextInt(129) - 64;
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos pos = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
            BlockPos below = pos.below();
            double distance = horizontalDistanceSquared(pos, origin);
            if (distance < 32 * 32 || nearHq(level, pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || level.isOutsideBuildHeight(pos) || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                    || !level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) continue;
            if (level.setBlockAndUpdate(pos, ModBlocks.SUPPLY_CRATE.get().defaultBlockState())) {
                data.scheduleCrate(now + interval * 1200L);
                return;
            }
        }
        data.scheduleCrate(now + 1200L);
    }

    private void scheduleCrate(long time) {
        nextCrateAttempt = time;
        setDirty();
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flloot").requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> {
                    var source = ctx.getSource();
                    String status = enabled() ? "включён, респавн " + settings.config().respawnMinutes()
                            + " мин, минимум до HQ " + settings.config().minHqDistance() + " блоков"
                            : "выключен";
                    int tracked = data(source.getLevel()).stocks.size();
                    source.sendSuccess(() -> Component.literal("[Лут] " + status + " | контейнеров: " + tracked), false);
                    return 1;
                }))
                .then(Commands.literal("reload").executes(ctx -> {
                    if (!reload()) {
                        ctx.getSource().sendFailure(Component.literal("[Лут] Ошибка загрузки. Подробности в журнале."));
                        return 0;
                    }
                    ctx.getSource().sendSuccess(() -> Component.literal("[Лут] Настройки и исключения загружены."), false);
                    return 1;
                }))
                .then(Commands.literal("fill").then(Commands.argument("tier", StringArgumentType.word())
                        .suggests((ctx, builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(
                                java.util.Arrays.stream(Tier.values()).map(Tier::id), builder))
                        .executes(ctx -> {
                            Tier tier = parseTier(StringArgumentType.getString(ctx, "tier"));
                            var source = ctx.getSource();
                            ServerPlayer player = source.getPlayerOrException();
                            var hit = player.pick(6.0, 0, false);
                            Target target = hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK
                                    ? targetAt(source.getLevel(), block.getBlockPos()) : null;
                            if (tier == null || target == null || !fill(source.getLevel(), target, tier)) {
                                source.sendFailure(Component.literal("[Лут] Нужен доступный пустой контейнер вне HQ и действующий тир."));
                                return 0;
                            }
                            source.sendSuccess(() -> Component.literal("[Лут] Контейнер заполнен, тир " + tier.id()), true);
                            return 1;
                        }))));
    }

    private static Tier parseTier(String id) {
        for (Tier tier : Tier.values()) if (tier.id().equals(id)) return tier;
        return null;
    }

    private Stock stock(Target target) {
        Stock latest = null;
        for (var part : target.parts) {
            if (!part.getPersistentData().getBoolean(TRACKED)) continue;
            Stock stock = stocks.get(part.getBlockPos().asLong());
            if (stock != null && (latest == null || stock.depletedAt > latest.depletedAt)) latest = stock;
        }
        return latest;
    }

    private void mark(Target target, Stock stock) {
        for (var part : target.parts) {
            stocks.put(part.getBlockPos().asLong(), stock);
            part.getPersistentData().putBoolean(TRACKED, true);
            part.setChanged();
        }
        setDirty();
    }

    private static LootManager load(CompoundTag tag) {
        LootManager data = new LootManager();
        data.nextCrateAttempt = tag.getLong("nextCrateAttempt");
        for (Tag raw : tag.getList("containers", Tag.TAG_COMPOUND)) {
            var record = (CompoundTag) raw;
            Tier tier = parseTier(record.getString("tier"));
            if (tier != null) data.stocks.put(record.getLong("pos"), new Stock(tier, record.getLong("depletedAt")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        var containers = new ListTag();
        stocks.forEach((pos, info) -> {
            var record = new CompoundTag();
            record.putLong("pos", pos);
            record.putString("tier", info.tier.id());
            record.putLong("depletedAt", info.depletedAt);
            containers.add(record);
        });
        tag.put("containers", containers);
        tag.putLong("nextCrateAttempt", nextCrateAttempt);
        return tag;
    }
}
