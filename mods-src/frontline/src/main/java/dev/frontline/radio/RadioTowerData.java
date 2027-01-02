package dev.frontline.radio;

import dev.frontline.net.OperationsPacket.Row;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.blocks.RadioTowerBlock;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.zones.ControlPointManager;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;

public final class RadioTowerData extends SavedData {
    private static final String NAME = "frontline_radio_towers";
    private static final long TICKS_PER_MIN = 1200L;

    public static final class Tower {
        public String factionId = "";
        public boolean enabled = true;
        public int integrity = 1000;
        public long fuelTicks = 0;

        public boolean destroyed() {
            return integrity <= 0;
        }

        public boolean active() {
            return enabled && !destroyed() && fuelTicks > 0;
        }
    }

    private final Map<Long, Tower> towers = new HashMap<>();
    private int tickCounter = 0;

    public static RadioTowerData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(RadioTowerData::load, RadioTowerData::new, NAME);
    }

    public static void start(ServerStartedEvent event) {
        RadioTowerConfig.load();
    }

    public static void placed(ServerLevel level, BlockPos pos, Player placer) {
        RadioTowerData data = get(level);
        Tower t = new Tower();
        t.integrity = RadioTowerConfig.get().maxIntegrity;
        t.fuelTicks = RadioTowerConfig.get().startingFuelMinutes * TICKS_PER_MIN;
        if (placer != null) {
            String f = FactionData.get(level.getServer()).factionOf(placer.getUUID());
            if (f != null) t.factionId = f;
        }
        data.towers.put(pos.asLong(), t);
        data.setDirty();
        syncBlockState(level, pos, t);
        ControlPointManager.syncAll(level.getServer());
    }

    public static void removed(ServerLevel level, BlockPos pos) {
        RadioTowerData data = get(level);
        if (data.towers.remove(pos.asLong()) != null) {
            data.setDirty();
            ControlPointManager.syncAll(level.getServer());
        }
    }

    public static int radiusAt(BlockPos pos) {
        var cfg = RadioTowerConfig.get();
        if (!cfg.radiusByHeight.enabled) return cfg.defaultRadiusBlocks;
        int dy = pos.getY() - cfg.radiusByHeight.baseY;
        double raw = dy >= 0
                ? cfg.radiusByHeight.baseRadius + dy * cfg.radiusByHeight.blocksPerYAbove
                : cfg.radiusByHeight.baseRadius + dy * cfg.radiusByHeight.penaltyPerYBelow;
        return Mth.clamp((int) Math.round(raw), cfg.radiusByHeight.minRadius, cfg.radiusByHeight.maxRadius);
    }

    public static boolean hasActiveSignal(MinecraftServer server, String factionId) {
        if (factionId == null || factionId.isBlank()) return false;
        for (ServerLevel level : server.getAllLevels()) {
            RadioTowerData data = get(level);
            for (Tower t : data.towers.values()) {
                if (factionId.equalsIgnoreCase(t.factionId) && t.active()) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean hasSignalInRange(ServerLevel level, String factionId, BlockPos target) {
        if (factionId == null || factionId.isBlank()) return false;
        RadioTowerData data = get(level);
        for (var e : data.towers.entrySet()) {
            Tower t = e.getValue();
            if (!factionId.equalsIgnoreCase(t.factionId) || !t.active()) continue;
            BlockPos pos = BlockPos.of(e.getKey());
            int r = radiusAt(pos);
            double dx = target.getX() - pos.getX();
            double dz = target.getZ() - pos.getZ();
            if (dx * dx + dz * dz <= (double) r * r) return true;
        }
        return false;
    }

    public static void addFuelToFaction(MinecraftServer server, String factionId, int minutes) {
        if (minutes <= 0 || factionId == null || factionId.isBlank()) return;
        long max = RadioTowerConfig.get().maxFuelMinutes * TICKS_PER_MIN;
        for (ServerLevel level : server.getAllLevels()) {
            RadioTowerData data = get(level);
            for (var e : data.towers.entrySet()) {
                Tower t = e.getValue();
                if (factionId.equalsIgnoreCase(t.factionId) && !t.destroyed()) {
                    t.fuelTicks = Math.min(max, t.fuelTicks + minutes * TICKS_PER_MIN);
                    data.setDirty();
                    syncBlockState(level, BlockPos.of(e.getKey()), t);
                    return;
                }
            }
        }
    }

    public static void onExplosion(ServerLevel level, Vec3 center, double blastRadius) {
        RadioTowerData data = get(level);
        double mult = RadioTowerConfig.get().explosionDamageMultiplier;
        boolean changed = false;
        for (var e : data.towers.entrySet()) {
            BlockPos pos = BlockPos.of(e.getKey());
            double dist = center.distanceTo(Vec3.atCenterOf(pos));
            if (dist <= blastRadius) {
                Tower t = e.getValue();
                if (t.integrity > 0) {
                    int dmg = (int) Math.max(50, Math.round((blastRadius - dist + 2.0) * 80.0 * mult));
                    t.integrity = Math.max(0, t.integrity - dmg);
                    changed = true;
                    if (t.integrity == 0) {
                        t.enabled = false;
                        syncBlockState(level, pos, t);
                        if (!t.factionId.isBlank()) {
                            String fname = FactionData.get(level.getServer()).displayName(t.factionId);
                            level.getServer().getPlayerList().broadcastSystemMessage(
                                    Component.literal("§c[РАДИО] Вышка фракции «" + fname
                                            + "» УНИЧТОЖЕНА! Связь, заказы и авиаудар заглушены."),
                                    false);
                        }
                    }
                }
            }
        }
        if (changed) {
            data.setDirty();
            ControlPointManager.syncAll(level.getServer());
        }
    }

    public static String panel(ServerPlayer player, BlockPos pos, java.util.List<Row> rows) {
        var level = player.serverLevel();
        var tower = get(level).towers.get(pos.asLong());
        if (tower == null) return "Вышка не зарегистрирована.";
        boolean access = canManage(player, tower);
        int max = HqBuildingsManager.maxTowerIntegrity(level.getServer(), tower.factionId, RadioTowerConfig.get().maxIntegrity);
        int maxFuel = RadioTowerConfig.get().maxFuelMinutes;
        rows.add(new Row("Топливо", tower.fuelTicks / TICKS_PER_MIN + " / " + maxFuel + " мин"));
        rows.add(new Row("Целостность", tower.integrity + " / " + max + " HP"));
        rows.add(new Row("Радиус", radiusAt(pos) + " блоков при Y=" + pos.getY()));
        rows.add(new Row(tower.enabled ? "Выключить" : "Включить", tower.active() ? "Связь активна" : "Связи нет",
                "toggle", "", access && !tower.destroyed()));
        RadioTowerConfig.fuels().entrySet().stream()
                .sorted(java.util.Map.Entry.comparingByValue()).forEach(e -> {
                    var item = e.getKey();
                    var id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
                    int count = countItem(player, item);
                    rows.add(new Row(item.getDescription().getString(), "+" + e.getValue() + " мин · в сумке: " + count,
                            "fuel", id.toString(), access && tower.fuelTicks < maxFuel * TICKS_PER_MIN
                            && (count > 0 || player.isCreative())));
                });
        String parts = RadioTowerConfig.repairCost().entrySet().stream()
                .map(e -> e.getKey().getDescription().getString() + " ×" + e.getValue()).collect(java.util.stream.Collectors.joining(", "));
        rows.add(new Row("Ремонт", parts, "repair", "", access && tower.integrity < max && hasRepairMaterials(player)));
        boolean jammed = tower.destroyed() && RadioTowerConfig.get().jamFactionWhenDestroyed
                && !hasActiveSignal(level.getServer(), tower.factionId);
        return jammed ? "Связь подавлена" : tower.active() ? "Эфир в норме" : "Вышка неактивна";
    }

    private static boolean canManage(ServerPlayer player, Tower tower) {
        var faction = FactionData.get(player.getServer()).factionOf(player.getUUID());
        return player.hasPermissions(2) || (faction != null && faction.equals(tower.factionId));
    }

    public static void panelAction(ServerPlayer player, BlockPos pos, String action, String argument) {
        var level = player.serverLevel();
        var data = get(level);
        var tower = data.towers.get(pos.asLong());
        if (tower == null || !canManage(player, tower)) return;
        int max = HqBuildingsManager.maxTowerIntegrity(level.getServer(), tower.factionId, RadioTowerConfig.get().maxIntegrity);
        switch (action) {
            case "toggle" -> {
                if (tower.destroyed()) return;
                tower.enabled = !tower.enabled;
            }
            case "repair" -> {
                if (tower.integrity >= max || !hasRepairMaterials(player)) return;
                consumeRepairMaterials(player);
                if (tower.destroyed()) tower.enabled = true;
                tower.integrity = max;
            }
            case "fuel" -> {
                var id = net.minecraft.resources.ResourceLocation.tryParse(argument);
                if (id == null) return;
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id);
                var minutes = RadioTowerConfig.fuels().get(item);
                long capacity = RadioTowerConfig.get().maxFuelMinutes * TICKS_PER_MIN;
                if (minutes == null || tower.fuelTicks >= capacity) return;
                if (!player.isCreative()) {
                    var stack = player.getInventory().items.stream().filter(s -> s.is(item)).findFirst().orElse(null);
                    if (stack == null) return;
                    stack.shrink(1);
                }
                tower.fuelTicks = Math.min(capacity, tower.fuelTicks + minutes * TICKS_PER_MIN);
            }
            default -> { return; }
        }
        player.getInventory().setChanged();
        data.setDirty();
        syncBlockState(level, pos, tower);
        ControlPointManager.syncAll(level.getServer());
    }

    private static boolean hasRepairMaterials(Player player) {
        if (player.isCreative()) return true;
        for (var e : RadioTowerConfig.repairCost().entrySet()) {
            if (countItem(player, e.getKey()) < e.getValue()) return false;
        }
        return true;
    }

    private static void consumeRepairMaterials(Player player) {
        if (player.isCreative()) return;
        for (var e : RadioTowerConfig.repairCost().entrySet()) {
            int rem = e.getValue();
            for (int i = 0; i < player.getInventory().getContainerSize() && rem > 0; i++) {
                ItemStack s = player.getInventory().getItem(i);
                if (s.is(e.getKey())) {
                    int take = Math.min(rem, s.getCount());
                    s.shrink(take);
                    rem -= take;
                }
            }
        }
    }

    private static int countItem(Player player, Item item) {
        int total = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s.is(item)) total += s.getCount();
        }
        return total;
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = event.getServer();
        if (server.getPlayerList().getPlayerCount() == 0) return;
        var online = FactionData.get(server).onlineFactions(server);
        for (ServerLevel level : server.getAllLevels()) {
            RadioTowerData data = get(level);
            if (++data.tickCounter % 20 != 0) continue;
            boolean dirty = false;
            for (var e : data.towers.entrySet()) {
                Tower t = e.getValue();
                if (t.factionId != null && !t.factionId.isBlank() && !online.contains(t.factionId)) continue;
                if (t.enabled && !t.destroyed() && t.fuelTicks > 0) {
                    boolean wasActive = true;
                    long burn = Math.max(1L, Math.round(20.0 * HqBuildingsManager.towerFuelBurnMultiplier(event.getServer(), t.factionId)));
                    t.fuelTicks = Math.max(0L, t.fuelTicks - burn);
                    dirty = true;
                    if (t.fuelTicks == 0 && wasActive) {
                        syncBlockState(level, BlockPos.of(e.getKey()), t);
                    }
                }
            }
            if (dirty) data.setDirty();
        }
    }

    private static void syncBlockState(ServerLevel level, BlockPos pos, Tower t) {
        if (!level.isLoaded(pos)) return;
        var st = level.getBlockState(pos);
        if (st.getBlock() instanceof RadioTowerBlock) {
            boolean want = t.active();
            if (st.getValue(RadioTowerBlock.ACTIVE) != want) {
                level.setBlock(pos, st.setValue(RadioTowerBlock.ACTIVE, want), 3);
            }
        }
    }

    public static Map<Long, Tower> raw(ServerLevel level) {
        return get(level).towers;
    }

    public static void boostFactionTowers(MinecraftServer server, String factionId, int newMaxIntegrity) {
        if (factionId == null || factionId.isBlank()) return;
        for (ServerLevel level : server.getAllLevels()) {
            RadioTowerData data = get(level);
            boolean dirty = false;
            for (Tower t : data.towers.values()) {
                if (factionId.equalsIgnoreCase(t.factionId) && !t.destroyed() && t.integrity < newMaxIntegrity) {
                    t.integrity = newMaxIntegrity;
                    dirty = true;
                }
            }
            if (dirty) data.setDirty();
        }
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fltower")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                .then(Commands.literal("toggle").executes(ctx -> toggle(ctx.getSource())))
                .then(Commands.literal("repair").executes(ctx -> repair(ctx.getSource())))
                .then(Commands.literal("assign")
                        .then(Commands.argument("faction", StringArgumentType.word())
                                .executes(ctx -> assign(ctx.getSource(), StringArgumentType.getString(ctx, "faction")))))
                .then(Commands.literal("fuel")
                        .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 1440))
                                .executes(ctx -> fuel(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "minutes")))))
                .then(Commands.literal("damage")
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 10000))
                                .executes(ctx -> damage(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "amount"))))));
    }

    private static BlockPos lookAtTower(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer player)) return null;
        HitResult hit = player.pick(12.0, 0.0f, false);
        if (hit instanceof BlockHitResult bhr) {
            BlockPos pos = bhr.getBlockPos();
            if (get(src.getLevel()).towers.containsKey(pos.asLong())) return pos;
        }
        src.sendFailure(Component.literal("Наведите прицел на радиовышку (до 12 блоков)."));
        return null;
    }

    private static int list(CommandSourceStack src) {
        RadioTowerData data = get(src.getLevel());
        src.sendSuccess(() -> Component.literal("§6=== Радиовышки (" + data.towers.size() + ") ==="), false);
        for (var e : data.towers.entrySet()) {
            BlockPos p = BlockPos.of(e.getKey());
            Tower t = e.getValue();
            src.sendSuccess(() -> Component.literal(p.toShortString() + " | faction=" + t.factionId
                    + " | active=" + t.active() + " | hp=" + t.integrity + " | fuel=" + (t.fuelTicks / TICKS_PER_MIN) + "m"), false);
        }
        return 1;
    }

    private static int toggle(CommandSourceStack src) {
        BlockPos p = lookAtTower(src); if (p == null) return 0;
        RadioTowerData d = get(src.getLevel()); Tower t = d.towers.get(p.asLong());
        t.enabled = !t.enabled && !t.destroyed(); d.setDirty(); syncBlockState(src.getLevel(), p, t);
        ControlPointManager.syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("Вышка: active=" + t.active()), true);
        return 1;
    }

    private static int repair(CommandSourceStack src) {
        BlockPos p = lookAtTower(src); if (p == null) return 0;
        RadioTowerData d = get(src.getLevel()); Tower t = d.towers.get(p.asLong());
        t.integrity = RadioTowerConfig.get().maxIntegrity; t.enabled = true; d.setDirty(); syncBlockState(src.getLevel(), p, t);
        ControlPointManager.syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("§aВышка восстановлена."), true);
        return 1;
    }

    private static int assign(CommandSourceStack src, String faction) {
        BlockPos p = lookAtTower(src); if (p == null) return 0;
        RadioTowerData d = get(src.getLevel()); Tower t = d.towers.get(p.asLong());
        t.factionId = faction.toLowerCase(); d.setDirty();
        ControlPointManager.syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("§aВышка привязана к фракции: " + t.factionId), true);
        return 1;
    }

    private static int fuel(CommandSourceStack src, int min) {
        BlockPos p = lookAtTower(src); if (p == null) return 0;
        RadioTowerData d = get(src.getLevel()); Tower t = d.towers.get(p.asLong());
        t.fuelTicks = min * TICKS_PER_MIN; d.setDirty(); syncBlockState(src.getLevel(), p, t);
        src.sendSuccess(() -> Component.literal("Топливо вышки: " + min + " мин."), true);
        return 1;
    }

    private static int damage(CommandSourceStack src, int amount) {
        BlockPos p = lookAtTower(src); if (p == null) return 0;
        RadioTowerData d = get(src.getLevel()); Tower t = d.towers.get(p.asLong());
        t.integrity = Math.max(0, t.integrity - amount);
        if (t.integrity == 0) t.enabled = false;
        d.setDirty(); syncBlockState(src.getLevel(), p, t);
        ControlPointManager.syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("HP вышки: " + t.integrity), true);
        return 1;
    }

    public static RadioTowerData load(CompoundTag tag) {
        RadioTowerData data = new RadioTowerData();
        ListTag list = tag.getList("towers", Tag.TAG_COMPOUND);
        for (Tag raw : list) {
            CompoundTag c = (CompoundTag) raw;
            Tower t = new Tower();
            t.factionId = c.getString("faction");
            t.enabled = c.getBoolean("enabled");
            t.integrity = c.getInt("integrity");
            t.fuelTicks = c.getLong("fuelTicks");
            data.towers.put(c.getLong("pos"), t);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (var e : towers.entrySet()) {
            Tower t = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putLong("pos", e.getKey());
            c.putString("faction", t.factionId);
            c.putBoolean("enabled", t.enabled);
            c.putInt("integrity", t.integrity);
            c.putLong("fuelTicks", t.fuelTicks);
            list.add(c);
        }
        tag.put("towers", list);
        return tag;
    }
}
