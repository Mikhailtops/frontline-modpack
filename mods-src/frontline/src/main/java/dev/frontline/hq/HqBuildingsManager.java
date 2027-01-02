package dev.frontline.hq;

import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.zones.UnitMarkerSync;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.contracts.ContractManager;
import dev.frontline.factions.FactionData;
import dev.frontline.field.FieldOpsManager;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncHqPacket;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.EasyNpcSpawner;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.tech.TechManager;
import dev.frontline.terminal.TerminalManager;
import dev.frontline.zones.ControlPointManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraftforge.network.PacketDistributor;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.items.ItemHandlerHelper;

public final class HqBuildingsManager extends SavedData {
    private static final String NAME = "frontline_hq_buildings";
    public static final String GUARD_TAG_PREFIX = "fl_hq_guard_";

    public static final class Buildings {
        private boolean starterSuppliesClaimed;
        public ResourceLocation garageDim;
        public BlockPos garagePos;
        private boolean virtualGarage;
        public int garageLevel = 1; // 1..3: vehicle discount 0/10/20% & cooldown 0/15/30%

        public ResourceLocation barracksDim;
        public BlockPos barracksPos;
        private boolean virtualBarracks;
        private final Set<UUID> hiredGuards = new HashSet<>();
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
        return get(server).of(factionId).hiredGuards.size();
    }

    public static void onGuardJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Mob mob) || !mob.isAlive()) return;
        String faction = guardFaction(mob);
        if (faction == null || FactionData.get(level.getServer()).state(faction) == null) return;
        var manager = get(level.getServer());
        Buildings buildings = manager.of(faction);
        if (buildings.hiredGuards.contains(mob.getUUID())) return;

        BlockPos home = EasyNpcSpawner.home(mob);
        boolean formerFieldInfantry = buildings.barracksPos == null || (home != null && !home.equals(buildings.barracksPos));
        if (formerFieldInfantry || buildings.hiredGuards.size() >= maxGuards(level.getServer(), faction)) {
            mob.removeTag(GUARD_TAG_PREFIX + faction);
            mob.addTag(SquadCommandManager.INFANTRY_TAG_PREFIX + faction);
            mob.setPersistenceRequired();
            return;
        }
        manager.registerGuard(mob, faction);
    }

    public static void onGuardLeave(EntityLeaveLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        Entity entity = event.getEntity();
        var reason = entity.getRemovalReason();
        if (reason == null || !reason.shouldDestroy()) return;
        String faction = guardFaction(entity);
        if (faction == null) return;
        var manager = get(level.getServer());
        if (manager.of(faction).hiredGuards.remove(entity.getUUID())) manager.setDirty();
    }

    private static String guardFaction(Entity entity) {
        for (String tag : entity.getTags()) {
            if (tag.startsWith(GUARD_TAG_PREFIX)) return tag.substring(GUARD_TAG_PREFIX.length());
        }
        return null;
    }

    private void registerGuard(Mob mob, String faction) {
        mob.addTag(GUARD_TAG_PREFIX + faction);
        mob.setPersistenceRequired();
        if (of(faction).hiredGuards.add(mob.getUUID())) setDirty();
    }

    public static BlockPos garageSpawnPos(MinecraftServer server, String factionId, ServerLevel[] outLevel) {
        Buildings b = get(server).of(factionId);
        if (b.garagePos == null || b.garageDim == null) return null;
        ServerLevel lvl = server.getLevel(ResourceKey.create(Registries.DIMENSION, b.garageDim));
        if (lvl == null || !lvl.hasChunkAt(b.garagePos)) return null;
        if (!b.virtualGarage && !lvl.getBlockState(b.garagePos.below()).is(ModBlocks.GARAGE_PAD.get())) return null;
        if (outLevel != null && outLevel.length > 0) outLevel[0] = lvl;
        return b.garagePos;
    }

    public static void bindGarage(ServerLevel level, ServerPlayer player, String fac, BlockPos pos) {
        HqBuildingsManager mgr = get(level.getServer());
        Buildings b = mgr.of(fac);
        b.garageDim = level.dimension().location();
        b.garagePos = pos.immutable();
        b.virtualGarage = false;
        mgr.setDirty();
        player.sendSystemMessage(Component.literal("§a[АНГАР] Площадка спавна техники установлена на " + pos.toShortString() + "!"));
    }

    public static void bindBarracks(ServerLevel level, ServerPlayer player, String fac, BlockPos pos) {
        HqBuildingsManager mgr = get(level.getServer());
        Buildings b = mgr.of(fac);
        b.barracksDim = level.dimension().location();
        b.barracksPos = pos.immutable();
        b.virtualBarracks = false;
        mgr.setDirty();
        player.sendSystemMessage(Component.literal("§a[КАЗАРМА] Пост спавна охраны установлен на " + pos.toShortString() + "! ПКМ — управление охраной."));
    }

    public static String guardPanel(ServerPlayer player, BlockPos pos, java.util.List<Row> rows) {
        var server = player.getServer();
        String faction = FactionData.get(server).factionOf(player.getUUID());
        if (faction == null) return "Сначала вступите во фракцию.";
        var buildings = get(server).of(faction);
        int max = maxGuards(server, faction);
        int count = buildings.hiredGuards.size();
        boolean bound = pos.above().equals(buildings.barracksPos)
                && player.level().dimension().location().equals(buildings.barracksDim);
        boolean own = faction.equals(FactionData.get(server).hqOwnerAt(player.level().dimension().location(), pos));
        rows.add(new Row("Нанять стрелка", player.isCreative() ? "Бесплатно" : "350 кр.", "hire", "", bound && own && count < max));
        rows.add(new Row("Перепривязать пост", pos.toShortString(), "bind", "", own));
        if (bound && own) {
            var level = player.serverLevel();
            for (UUID id : buildings.hiredGuards) {
                if (!(level.getEntity(id) instanceof Mob mob) || !mob.isAlive()) continue;
                String weapon = mob.getMainHandItem().isEmpty() ? "без оружия" : mob.getMainHandItem().getHoverName().getString();
                rows.add(new Row("Уволить: " + mob.getName().getString(), weapon + " · "
                        + Math.round(mob.getHealth()) + "/" + Math.round(mob.getMaxHealth()) + " HP · "
                        + mob.blockPosition().toShortString(), "dismiss", id.toString(), true));
            }
        }
        return "Охрана казармы " + count + "/" + max + (bound ? "" : " · пост не привязан");
    }

    public static void guardAction(ServerPlayer player, BlockPos pos, String action, String argument) {
        var server = player.getServer();
        var dimension = player.level().dimension().location();
        String faction = FactionData.get(server).factionOf(player.getUUID());
        if (faction == null || !faction.equals(FactionData.get(server).hqOwnerAt(dimension, pos))) return;
        var manager = get(server);
        var buildings = manager.of(faction);
        if (action.equals("bind")) {
            bindBarracks(player.serverLevel(), player, faction, pos.above());
            for (UUID id : buildings.hiredGuards) {
                if (player.serverLevel().getEntity(id) instanceof Mob mob) {
                    EasyNpcSpawner.setHome(mob, pos.above());
                    mob.getNavigation().moveTo(pos.getX() + .5, pos.getY() + 1, pos.getZ() + .5, 1);
                }
            }
            return;
        }
        if (!pos.above().equals(buildings.barracksPos) || !dimension.equals(buildings.barracksDim)) return;
        if (action.equals("hire")) {
            tryHireGuard(player);
        } else if (action.equals("dismiss")) {
            UUID id;
            try { id = UUID.fromString(argument); }
            catch (IllegalArgumentException e) { return; }
            if (!buildings.hiredGuards.contains(id) || !(player.serverLevel().getEntity(id) instanceof Mob mob)
                    || !faction.equals(guardFaction(mob))) return;
            buildings.hiredGuards.remove(id);
            mob.discard();
            manager.setDirty();
        }
    }

    public static void tryHireGuard(ServerPlayer p) {
        spawnGuard(p.createCommandSourceStack());
    }

    public static boolean starterBaseReady(MinecraftServer server, String faction) {
        var state = FactionData.get(server).state(faction);
        if (state == null || state.hqDimension == null || state.hqCenter == null) return false;
        ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, state.hqDimension));
        if (level == null || !isHqBlock(level, state, state.hqDimension, state.hqCenter, ModBlocks.HQ_CONSOLE.get())) return false;

        Buildings buildings = get(server).of(faction);
        if (buildings.garagePos == null || starterBarracks(level, faction) == null
                || !isHqBlock(level, state, buildings.garageDim, buildings.garagePos.below(), ModBlocks.GARAGE_PAD.get())) {
            return false;
        }
        for (var entry : RadioTowerData.raw(level).entrySet()) {
            var tower = entry.getValue();
            if (faction.equals(tower.factionId) && tower.active()
                    && isHqBlock(level, state, state.hqDimension, BlockPos.of(entry.getKey()), ModBlocks.RADIO_TOWER.get())) {
                return true;
            }
        }
        return false;
    }

    public static BlockPos starterBarracks(ServerLevel level, String faction) {
        var state = FactionData.get(level.getServer()).state(faction);
        Buildings buildings = get(level.getServer()).of(faction);
        if (state == null || state.hqCenter == null || buildings.barracksPos == null) return null;
        return isHqBlock(level, state, buildings.barracksDim, buildings.barracksPos.below(), ModBlocks.BARRACKS_POST.get())
                ? buildings.barracksPos : null;
    }

    private static boolean isHqBlock(ServerLevel level, FactionData.FactionState state, ResourceLocation dimension,
                                     BlockPos pos, Block block) {
        if (!level.dimension().location().equals(dimension) || !dimension.equals(state.hqDimension)) return false;
        double dx = pos.getX() - state.hqCenter.getX();
        double dz = pos.getZ() - state.hqCenter.getZ();
        return dx * dx + dz * dz <= (double) state.hqRadius * state.hqRadius
                && level.hasChunkAt(pos) && level.getBlockState(pos).is(block);
    }

    public static void openConsole(ServerPlayer player, BlockPos consolePos) {
        FactionData factions = FactionData.get(player.getServer());
        String faction = factions.factionOf(player.getUUID());
        FactionData.FactionState state = factions.state(faction);
        if (state != null && consolePos.equals(state.hqCenter)
                && player.serverLevel().dimension().location().equals(state.hqDimension)) {
            grantStarterSupplies(player, faction);
            ContractManager.updateStarterDeployment(player.getServer(), faction);
        }
        sendState(player, true, consolePos);
    }

    private static void grantStarterSupplies(ServerPlayer player, String faction) {
        HqBuildingsManager manager = get(player.getServer());
        Buildings buildings = manager.of(faction);
        if (buildings.starterSuppliesClaimed) return;

        buildings.starterSuppliesClaimed = true;
        manager.setDirty();
        ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(ModBlocks.RADIO_TOWER_ITEM.get()));
        ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(ModBlocks.GARAGE_PAD_ITEM.get()));
        ItemHandlerHelper.giveItemToPlayer(player, new ItemStack(ModBlocks.BARRACKS_POST_ITEM.get()));
        player.sendSystemMessage(Component.literal("§a[КП] Выданы стартовые модули фракции: радиовышка, площадка ангара и пост казармы."));
        player.sendSystemMessage(Component.literal("§6[Первый рубеж] §fРазверните модули штаба и захватите точку, чтобы получить первый отряд."));
    }

    private static boolean canUseConsole(ServerPlayer player, BlockPos pos) {
        if (player.isSpectator()) return false;
        ServerLevel level = player.serverLevel();
        if (pos.closerToCenterThan(player.position(), 8) && level.hasChunkAt(pos)
                && level.getBlockState(pos).is(ModBlocks.HQ_CONSOLE.get())) return true;
        player.sendSystemMessage(Component.literal("§c[КП] Подойдите к штабному КП и откройте его снова."));
        return false;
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
                if (fac == null || !canUseConsole(p, consolePos)) return;
                ServerLevel level = p.serverLevel();
                fdata.setHq(fac, level.dimension().location(), consolePos, 64);
                ControlPointManager.syncAll(server);
                grantStarterSupplies(p, fac);
                ContractManager.updateStarterDeployment(server, fac);
                p.sendSystemMessage(Component.literal("§a[КП] Ядро штаба установлено на " + consolePos.toShortString() + " (r=64)."));
            }
            case "open_contracts", "open_field" -> {
                if (canUseConsole(p, consolePos)) {
                    var panel = action.equals("open_contracts") ? dev.frontline.net.OperationsPacket.Panel.CONTRACTS
                            : dev.frontline.net.OperationsPacket.Panel.FIELD;
                    dev.frontline.field.Operations.open(p, panel, consolePos);
                }
                return;
            }
            case "starter_contract" -> {
                if (canUseConsole(p, consolePos)) ContractManager.useStarterConsole(p, consolePos);
                return;
            }
            case "field_kit", "field_deposit", "field_rally", "field_airdrop", "field_convoy" -> {
                if (canUseConsole(p, consolePos)) FieldOpsManager.useConsole(p, action, consolePos);
                return;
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
                boolean physical = src.getLevel().getBlockState(pos.below()).is(ModBlocks.GARAGE_PAD.get());
                if (!physical && !p.isCreative()) {
                    src.sendFailure(Component.literal("Встаньте на площадку ангара внутри штаба."));
                    return 0;
                }
                b.garageDim = src.getLevel().dimension().location();
                b.garagePos = pos;
                b.virtualGarage = !physical;
                mgr.setDirty();
                src.sendSuccess(() -> Component.literal("§aТочка ангара (спавна техники) установлена на " + pos.toShortString()), false);
                return 1;
            }
            case "barracks" -> {
                boolean physical = src.getLevel().getBlockState(pos.below()).is(ModBlocks.BARRACKS_POST.get());
                if (!physical && !p.isCreative()) {
                    src.sendFailure(Component.literal("Встаньте на пост казармы внутри штаба."));
                    return 0;
                }
                b.barracksDim = src.getLevel().dimension().location();
                b.barracksPos = pos;
                b.virtualBarracks = !physical;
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
        if (active >= max) {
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
        if (!b.virtualBarracks && !lvl.getBlockState(b.barracksPos.below()).is(ModBlocks.BARRACKS_POST.get())) {
            if (!p.isCreative()) FactionData.get(server).addTreasury(fac, cost);
            src.sendFailure(Component.literal("Пост казармы утрачен. Закажите резервный в терминале."));
            return 0;
        }
        String preset = fac.toLowerCase() + "_guard";
        Mob mob = EasyNpcSpawner.spawnFieldInfantry(lvl, b.barracksPos, fac);
        if (mob == null) {
            if (!p.isCreative()) FactionData.get(server).addTreasury(fac, cost);
            src.sendFailure(Component.literal("Не удалось заспавнить пресет " + preset));
            return 0;
        }
        get(server).registerGuard(mob, fac);
        SquadCommandManager.assignEntityTeam(server, mob, fac);
        src.sendSuccess(() -> Component.literal("§aОхранник штаба (" + preset + ") направлен к казарме (" + (active + 1) + "/" + max + ")."), false);
        return 1;
    }

    public static HqBuildingsManager loadData(CompoundTag tag) {
        HqBuildingsManager mgr = new HqBuildingsManager();
        for (String fac : tag.getAllKeys()) {
            CompoundTag c = tag.getCompound(fac);
            Buildings b = new Buildings();
            b.starterSuppliesClaimed = c.getBoolean("starterSuppliesClaimed");
            b.virtualGarage = c.getBoolean("virtualGarage");
            b.virtualBarracks = c.getBoolean("virtualBarracks");
            b.garageLevel = Math.max(1, c.getInt("gLvl"));
            b.barracksLevel = Math.max(1, c.getInt("bLvl"));
            b.commsLevel = Math.max(1, c.getInt("cLvl"));
            for (Tag guard : c.getList("hiredGuards", Tag.TAG_INT_ARRAY)) {
                try {
                    b.hiredGuards.add(NbtUtils.loadUUID(guard));
                } catch (IllegalArgumentException ignored) {}
            }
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
            c.putBoolean("starterSuppliesClaimed", b.starterSuppliesClaimed);
            c.putBoolean("virtualGarage", b.virtualGarage);
            c.putBoolean("virtualBarracks", b.virtualBarracks);
            c.putInt("gLvl", b.garageLevel);
            c.putInt("bLvl", b.barracksLevel);
            c.putInt("cLvl", b.commsLevel);
            ListTag guards = new ListTag();
            for (UUID guard : b.hiredGuards) guards.add(NbtUtils.createUUID(guard));
            c.put("hiredGuards", guards);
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
