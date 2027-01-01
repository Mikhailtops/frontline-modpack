package dev.frontline.hq;

import dev.frontline.zones.UnitMarkerSync;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.factions.FactionData;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncHqPacket;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.EasyNpcSpawner;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.tech.TechManager;
import dev.frontline.terminal.TerminalManager;
import dev.frontline.zones.ControlPointManager;
import java.util.HashMap;
import java.util.Map;
import net.minecraftforge.network.PacketDistributor;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class HqBuildingsManager extends SavedData {
    private static final String NAME = "frontline_hq_buildings";
    public static final String GUARD_TAG_PREFIX = "fl_hq_guard_";

    public static final class Buildings {
        public ResourceLocation garageDim;
        public BlockPos garagePos;
        public int garageLevel = 1; // 1..3: vehicle discount 0/10/20% & cooldown 0/15/30%

        public ResourceLocation barracksDim;
        public BlockPos barracksPos;
        public int barracksLevel = 1; // 1..3: max guards 2/4/6

        public int commsLevel = 1; // 1..3: radio tower max HP 1000/1800/2800 & fuel save 0/20/35%
    }

    private final Map<String, Buildings> byFaction = new HashMap<>();

    public static HqBuildingsManager get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(HqBuildingsManager::loadData, HqBuildingsManager::new, NAME);
    }

    public Buildings of(String factionId) {
        return byFaction.computeIfAbsent(factionId.toLowerCase(), k -> new Buildings());
    }

    public static int maxTowerIntegrity(MinecraftServer server, String factionId, int baseMax) {
        if (factionId == null || factionId.isBlank()) return baseMax;
        int lvl = get(server).of(factionId).commsLevel;
        return switch (lvl) {
            case 2 -> Math.max(baseMax, 1800);
            case 3 -> Math.max(baseMax, 2800);
            default -> baseMax;
        };
    }

    public static double towerFuelBurnMultiplier(MinecraftServer server, String factionId) {
        if (factionId == null || factionId.isBlank()) return 1.0;
        int lvl = get(server).of(factionId).commsLevel;
        return switch (lvl) {
            case 2 -> 0.80;
            case 3 -> 0.65;
            default -> 1.0;
        };
    }

    public static int vehicleDiscountPercent(MinecraftServer server, String factionId) {
        if (factionId == null || factionId.isBlank()) return 0;
        int lvl = get(server).of(factionId).garageLevel;
        return switch (lvl) {
            case 2 -> 10;
            case 3 -> 20;
            default -> 0;
        };
    }

    public static int vehicleCooldownPercent(MinecraftServer server, String factionId) {
        if (factionId == null || factionId.isBlank()) return 100;
        int lvl = get(server).of(factionId).garageLevel;
        return switch (lvl) {
            case 2 -> 85;
            case 3 -> 70;
            default -> 100;
        };
    }

    public static int maxGuards(MinecraftServer server, String factionId) {
        int lvl = get(server).of(factionId).barracksLevel;
        return switch (lvl) {
            case 2 -> 4;
            case 3 -> 6;
            default -> 2;
        };
    }

    public static int countActiveGuards(MinecraftServer server, String factionId) {
        String tag = GUARD_TAG_PREFIX + factionId.toLowerCase();
        int n = 0;
        for (ServerLevel lvl : server.getAllLevels()) {
            for (Entity e : lvl.getAllEntities()) {
                if (e.isAlive() && e.getTags().contains(tag)) n++;
            }
        }
        return n;
    }

    public static BlockPos garageSpawnPos(MinecraftServer server, String factionId, ServerLevel[] outLevel) {
        Buildings b = get(server).of(factionId);
        if (b.garagePos == null || b.garageDim == null) return null;
        ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, b.garageDim));
        if (lvl == null || !lvl.hasChunkAt(b.garagePos)) return null;
        if (outLevel != null && outLevel.length > 0) outLevel[0] = lvl;
        return b.garagePos;
    }

    public static void bindGarage(ServerLevel level, ServerPlayer player, String fac, BlockPos pos) {
        HqBuildingsManager mgr = get(level.getServer());
        Buildings b = mgr.of(fac);
        b.garageDim = level.dimension().location();
        b.garagePos = pos.immutable();
        mgr.setDirty();
        player.sendSystemMessage(Component.literal("§a[АНГАР] Площадка спавна техники установлена на " + pos.toShortString() + "!"));
    }

    public static void bindBarracks(ServerLevel level, ServerPlayer player, String fac, BlockPos pos) {
        HqBuildingsManager mgr = get(level.getServer());
        Buildings b = mgr.of(fac);
        b.barracksDim = level.dimension().location();
        b.barracksPos = pos.immutable();
        mgr.setDirty();
        player.sendSystemMessage(Component.literal("§a[КАЗАРМА] Пост спавна охраны установлен на " + pos.toShortString() + "! ПКМ — нанять бойца."));
    }

    public static void tryHireGuard(ServerPlayer p) {
        spawnGuard(p.createCommandSourceStack());
    }

    public static void sendState(ServerPlayer p, boolean openScreen, BlockPos consolePos) {
        MinecraftServer server = p.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(p.getUUID());
        if (fac == null) {
            ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                    new SyncHqPacket(openScreen, consolePos, "", "", false, 0L, 0L, 1, 1, 1, 1, 0, 2, false));
            return;
        }
        Buildings b = get(server).of(fac);
        FactionData.FactionState st = fdata.state(fac);
        boolean sig = RadioTowerData.hasActiveSignal(server, fac);
        int guards = countActiveGuards(server, fac);
        int maxG = maxGuards(server, fac);
        int tier = TechManager.tierOf(server, fac);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                new SyncHqPacket(openScreen, consolePos, fac, fdata.displayName(fac), sig,
                        st.treasury, st.controlPoints, tier,
                        b.garageLevel, b.barracksLevel, b.commsLevel,
                        guards, maxG, st.hqCenter != null));
    }

    public static void handleAction(ServerPlayer p, String action, BlockPos consolePos) {
        MinecraftServer server = p.getServer();
        FactionData fdata = FactionData.get(server);
        switch (action) {
            case "join_zk", "join_vf", "join_sd" -> {
                String faction = action.substring("join_".length());
                if (fdata.join(p.getUUID(), faction)) {
                    SquadCommandManager.assignPlayerTeam(server, p, faction);
                    UnitMarkerSync.membershipChanged(p);
                }
            }
            case "set_hq" -> {
                String fac = fdata.factionOf(p.getUUID());
                if (fac != null) {
                    fdata.setHq(fac, p.serverLevel().dimension().location(), consolePos, 64);
                    ControlPointManager.syncAll(server);
                    p.sendSystemMessage(Component.literal("§a[КП] Ядро штаба перенесено на " + consolePos.toShortString() + " (r=64)."));
                }
            }
            case "up_garage" -> upgrade(p.createCommandSourceStack(), "garage");
            case "up_barracks" -> upgrade(p.createCommandSourceStack(), "barracks");
            case "up_comms" -> upgrade(p.createCommandSourceStack(), "comms");
            case "hire_guard" -> spawnGuard(p.createCommandSourceStack());
            case "up_tech" -> TechManager.tryUpgrade(p);
            case "open_terminal" -> {
                TerminalManager.sendState(p, true);
                return;
            }
            default -> { return; }
        }
        sendState(p, false, consolePos);
    }

    private static int upgradeCost(int nextLevel) {
        return nextLevel == 2 ? 1200 : 2600;
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flhq")
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("guard").executes(ctx -> spawnGuard(ctx.getSource())))
                .then(Commands.literal("set")
                        .then(Commands.argument("module", StringArgumentType.word())
                                .executes(ctx -> setModule(ctx.getSource(), StringArgumentType.getString(ctx, "module")))))
                .then(Commands.literal("upgrade")
                        .then(Commands.argument("module", StringArgumentType.word())
                                .executes(ctx -> upgrade(ctx.getSource(), StringArgumentType.getString(ctx, "module"))))));
    }

    private static int status(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        String fac = FactionData.get(src.getServer()).factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        Buildings b = get(src.getServer()).of(fac);
        int guards = countActiveGuards(src.getServer(), fac);
        int maxG = maxGuards(src.getServer(), fac);
        int hp = maxTowerIntegrity(src.getServer(), fac, 1000);
        int disc = vehicleDiscountPercent(src.getServer(), fac);
        String gPos = b.garagePos == null ? "не задан" : b.garagePos.toShortString();
        String brPos = b.barracksPos == null ? "не задан" : b.barracksPos.toShortString();
        src.sendSuccess(() -> Component.literal("§6=== Здания штаба (" + fac + ") ===\n"
                + "§eАнгар (garage): §fLv" + b.garageLevel + " | скидка тех.: -" + disc + "% | " + gPos + "\n"
                + "§eКазарма (barracks): §fLv" + b.barracksLevel + " | охрана: " + guards + "/" + maxG + " | " + brPos + "\n"
                + "§eСвязь (comms): §fLv" + b.commsLevel + " | макс. HP вышки: " + hp), false);
        return 1;
    }

    private static int setModule(CommandSourceStack src, String module) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        String fac = FactionData.get(src.getServer()).factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        FactionData fdata = FactionData.get(src.getServer());
        BlockPos pos = BlockPos.containing(src.getPosition()).immutable();
        String owner = fdata.hqOwnerAt(src.getLevel().dimension().location(), pos);
        if (!fac.equals(owner) && !p.isCreative()) {
            src.sendFailure(Component.literal("Модуль можно ставить только внутри своего штаба."));
            return 0;
        }
        HqBuildingsManager mgr = get(src.getServer());
        Buildings b = mgr.of(fac);
        switch (module.toLowerCase()) {
            case "garage" -> {
                b.garageDim = src.getLevel().dimension().location();
                b.garagePos = pos;
                mgr.setDirty();
                src.sendSuccess(() -> Component.literal("§aТочка ангара (спавна техники) установлена на " + pos.toShortString()), false);
                return 1;
            }
            case "barracks" -> {
                b.barracksDim = src.getLevel().dimension().location();
                b.barracksPos = pos;
                mgr.setDirty();
                src.sendSuccess(() -> Component.literal("§aТочка казармы установлена на " + pos.toShortString()), false);
                return 1;
            }
            default -> {
                src.sendFailure(Component.literal("Доступны: garage | barracks"));
                return 0;
            }
        }
    }

    private static int upgrade(CommandSourceStack src, String module) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        MinecraftServer server = src.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        HqBuildingsManager mgr = get(server);
        Buildings b = mgr.of(fac);
        int cur;
        switch (module.toLowerCase()) {
            case "garage" -> cur = b.garageLevel;
            case "barracks" -> cur = b.barracksLevel;
            case "comms" -> cur = b.commsLevel;
            default -> { src.sendFailure(Component.literal("Доступны: garage | barracks | comms")); return 0; }
        }
        if (cur >= 3) {
            src.sendFailure(Component.literal("Модуль уже максимального уровня (Lv3)."));
            return 0;
        }
        int next = cur + 1;
        int cost = upgradeCost(next);
        if (!p.isCreative() && !fdata.spendTreasury(fac, cost)) {
            src.sendFailure(Component.literal("Недостаточно кредитов в казне (нужно " + cost + ")."));
            return 0;
        }
        switch (module.toLowerCase()) {
            case "garage" -> b.garageLevel = next;
            case "barracks" -> b.barracksLevel = next;
            case "comms" -> {
                b.commsLevel = next;
                RadioTowerData.boostFactionTowers(server, fac, maxTowerIntegrity(server, fac, 1000));
            }
        }
        mgr.setDirty();
        src.sendSuccess(() -> Component.literal("§aМодуль §e" + module + "§a улучшен до §bLv" + next
                + (p.isCreative() ? " §7(креатив)" : " §7(-" + cost + " кр.)")), false);
        return 1;
    }

    private static int spawnGuard(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        MinecraftServer server = src.getServer();
        String fac = FactionData.get(server).factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        Buildings b = get(server).of(fac);
        if (b.barracksPos == null || b.barracksDim == null) {
            src.sendFailure(Component.literal("Сначала задайте казарму: /flhq set barracks"));
            return 0;
        }
        int active = countActiveGuards(server, fac);
        int max = maxGuards(server, fac);
        if (!p.isCreative() && active >= max) {
            src.sendFailure(Component.literal("Лимит охраны казармы достигнут (" + active + "/" + max + "). Улучшите /flhq upgrade barracks"));
            return 0;
        }
        int cost = 350;
        if (!p.isCreative() && !FactionData.get(server).spendTreasury(fac, cost)) {
            src.sendFailure(Component.literal("Недостаточно кредитов в казне (нужно " + cost + ")."));
            return 0;
        }
        ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, b.barracksDim));
        if (lvl == null || !lvl.hasChunkAt(b.barracksPos)) {
            if (!p.isCreative()) FactionData.get(server).addTreasury(fac, cost);
            src.sendFailure(Component.literal("Чанк казармы не загружен."));
            return 0;
        }
        String preset = fac.toLowerCase() + "_guard";
        Mob mob = EasyNpcSpawner.spawn(lvl, preset, b.barracksPos, fac);
        if (mob == null) {
            if (!p.isCreative()) FactionData.get(server).addTreasury(fac, cost);
            src.sendFailure(Component.literal("Не удалось заспавнить пресет " + preset));
            return 0;
        }
        mob.addTag(GUARD_TAG_PREFIX + fac.toLowerCase());
        SquadCommandManager.assignEntityTeam(server, mob, fac);
        src.sendSuccess(() -> Component.literal("§aОхранник штаба (" + preset + ") направлен к казарме (" + (active + 1) + "/" + max + ")."), false);
        return 1;
    }

    public static HqBuildingsManager loadData(CompoundTag tag) {
        HqBuildingsManager mgr = new HqBuildingsManager();
        for (String fac : tag.getAllKeys()) {
            CompoundTag c = tag.getCompound(fac);
            Buildings b = new Buildings();
            b.garageLevel = Math.max(1, c.getInt("gLvl"));
            b.barracksLevel = Math.max(1, c.getInt("bLvl"));
            b.commsLevel = Math.max(1, c.getInt("cLvl"));
            if (c.contains("gDim") && c.contains("gPos")) {
                b.garageDim = ResourceLocation.tryParse(c.getString("gDim"));
                b.garagePos = BlockPos.of(c.getLong("gPos"));
            }
            if (c.contains("bDim") && c.contains("bPos")) {
                b.barracksDim = ResourceLocation.tryParse(c.getString("bDim"));
                b.barracksPos = BlockPos.of(c.getLong("bPos"));
            }
            mgr.byFaction.put(fac, b);
        }
        return mgr;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (var e : byFaction.entrySet()) {
            Buildings b = e.getValue();
            CompoundTag c = new CompoundTag();
            c.putInt("gLvl", b.garageLevel);
            c.putInt("bLvl", b.barracksLevel);
            c.putInt("cLvl", b.commsLevel);
            if (b.garageDim != null && b.garagePos != null) {
                c.putString("gDim", b.garageDim.toString());
                c.putLong("gPos", b.garagePos.asLong());
            }
            if (b.barracksDim != null && b.barracksPos != null) {
                c.putString("bDim", b.barracksDim.toString());
                c.putLong("bPos", b.barracksPos.asLong());
            }
            tag.put(e.getKey(), c);
        }
        return tag;
    }
}
