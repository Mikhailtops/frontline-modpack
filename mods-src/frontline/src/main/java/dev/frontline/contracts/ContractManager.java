package dev.frontline.contracts;

import dev.frontline.net.OperationsPacket.Row;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.factions.FactionConfig;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.zones.ControlPointManager;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;

public final class ContractManager extends SavedData {
    private static final String NAME = "frontline_contracts";
    private static final String STARTER_TITLE = "Первый рубеж";

    private enum StarterStage { SETUP, CAPTURE, REWARD, CLAIMED }

    public static final class Active {
        public String contractId;
        public int progress;
        public long acceptedAtTick;
    }

    private final Map<String, Active> activeByFaction = new HashMap<>();
    private final Map<String, Integer> doneToday = new HashMap<>();
    private final Map<String, StarterStage> starterByFaction = new HashMap<>();
    private String lastDate = LocalDate.now().toString();

    public static ContractManager get(MinecraftServer server) {
        ContractManager m = server.overworld().getDataStorage()
                .computeIfAbsent(ContractManager::loadData, ContractManager::new, NAME);
        m.rolloverDay();
        return m;
    }

    public static void started(ServerStartedEvent event) {
        ContractConfig.load();
    }

    private void rolloverDay() {
        String today = LocalDate.now().toString();
        if (!today.equals(lastDate)) {
            lastDate = today;
            doneToday.clear();
            setDirty();
        }
    }

    private StarterStage starterStage(String faction) {
        return starterByFaction.getOrDefault(faction, StarterStage.SETUP);
    }

    private void setStarterStage(String faction, StarterStage stage) {
        starterByFaction.put(faction, stage);
        setDirty();
    }

    public static void onModulePlaced(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var block = event.getPlacedBlock();
        if (block.is(ModBlocks.RADIO_TOWER.get()) || block.is(ModBlocks.GARAGE_PAD.get())
                || block.is(ModBlocks.BARRACKS_POST.get())) {
            MinecraftServer server = player.getServer();
            updateStarterDeployment(server, FactionData.get(server).factionOf(player.getUUID()));
        }
    }

    public static void updateStarterDeployment(MinecraftServer server, String faction) {
        if (faction == null || FactionConfig.isAiOnly(faction)) return;
        ContractManager manager = get(server);
        if (manager.starterStage(faction) == StarterStage.SETUP && HqBuildingsManager.starterBaseReady(server, faction)) {
            manager.setStarterStage(faction, StarterStage.CAPTURE);
            tellFaction(server, faction, "Штаб развёрнут. Захватите контрольную точку с карты (M).");
        }
    }

    public static void controlPointCaptured(MinecraftServer server, String faction) {
        progress(server, faction, "CAPTURE_POINT", 1);
        updateStarterDeployment(server, faction);
        ContractManager manager = get(server);
        if (manager.starterStage(faction) == StarterStage.CAPTURE) {
            manager.setStarterStage(faction, StarterStage.REWARD);
            tellFaction(server, faction, "Рубеж взят. Заберите двух бойцов через «Первый контракт» в КП штаба.");
        }
    }

    public static void useStarterConsole(ServerPlayer player, BlockPos consolePos) {
        MinecraftServer server = player.getServer();
        FactionData factions = FactionData.get(server);
        String faction = factions.factionOf(player.getUUID());
        if (faction == null) return;
        updateStarterDeployment(server, faction);
        ContractManager manager = get(server);
        if (manager.starterStage(faction) != StarterStage.REWARD) {
            player.sendSystemMessage(manager.starterStatus(server, faction));
            return;
        }

        var level = player.serverLevel();
        var hq = factions.state(faction);
        if (!consolePos.equals(hq.hqCenter) || !level.dimension().location().equals(hq.hqDimension)) {
            player.sendSystemMessage(Component.literal("§eЗабрать отряд можно в КП своего штаба."));
            return;
        }
        BlockPos barracks = HqBuildingsManager.starterBarracks(level, faction);
        if (barracks == null) {
            player.sendSystemMessage(Component.literal("§eДля приёма отряда нужен пост казармы в штабе."));
            return;
        }
        if (!SquadCommandManager.deployStarterInfantry(level, faction, barracks)) {
            player.sendSystemMessage(Component.literal("§eНе удалось вывести отряд. Освободите место у казармы и попробуйте снова."));
            return;
        }
        manager.setStarterStage(faction, StarterStage.CLAIMED);
        tellFaction(server, faction, "Два бойца у казармы. Управляйте ими с планшета приказов.");
    }

    private Component starterStatus(MinecraftServer server, String faction) {
        String objective = switch (starterStage(faction)) {
            case SETUP -> "1/3. Установите КП, работающую вышку, ангар и казарму в границах штаба.";
            case CAPTURE -> ControlPointManager.get(server).allStates().values().stream().anyMatch(point -> point.pos != null)
                    ? "2/3. Захватите любую контрольную точку с карты (M)."
                    : "2/3. На карте пока не размещено ни одной контрольной точки.";
            case REWARD -> "3/3. Заберите двух бойцов через «Первый контракт» в КП своего штаба.";
            case CLAIMED -> "Выполнен. Фракция получила двух бойцов.";
        };
        return Component.literal("§6[" + STARTER_TITLE + "] §f" + objective);
    }

    private static void tellFaction(MinecraftServer server, String faction, String message) {
        FactionData factions = FactionData.get(server);
        Component notice = Component.literal("§6[" + STARTER_TITLE + "] §f" + message);
        for (ServerPlayer member : server.getPlayerList().getPlayers()) {
            if (faction.equals(factions.factionOf(member.getUUID()))) member.sendSystemMessage(notice);
        }
    }

    public static void progress(MinecraftServer server, String factionId, String type, int amount) {
        if (factionId == null || factionId.isBlank() || amount <= 0) return;
        ContractManager mgr = get(server);
        Active act = mgr.activeByFaction.get(factionId.toLowerCase());
        if (act == null) return;
        ContractConfig.Def def = ContractConfig.def(act.contractId);
        if (def == null || !def.type.equalsIgnoreCase(type)) return;

        act.progress += amount;
        mgr.setDirty();
        if (act.progress >= def.targetCount) {
            mgr.activeByFaction.remove(factionId.toLowerCase());
            mgr.doneToday.merge(factionId.toLowerCase(), 1, Integer::sum);
            mgr.setDirty();
            FactionData fdata = FactionData.get(server);
            fdata.addTreasury(factionId, def.rewardTreasury);
            fdata.addControlPoints(factionId, def.rewardControlPoints);
            server.getPlayerList().broadcastSystemMessage(
                    Component.literal("§a[ПРИКАЗ ВЫПОЛНЕН] Фракция «" + fdata.displayName(factionId)
                            + "»: " + def.title + " (§e+" + def.rewardTreasury + " кр., +" + def.rewardControlPoints + " очк.§a)"),
                    false);
        }
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flcontract")
                .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                .then(Commands.literal("gui").executes(ctx -> {
                    var player = ctx.getSource().getPlayerOrException();
                    dev.frontline.field.Operations.open(player, dev.frontline.net.OperationsPacket.Panel.CONTRACTS, BlockPos.ZERO);
                    return 1;
                }))
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("starter").executes(ctx -> starter(ctx.getSource())))
                .then(Commands.literal("abandon").executes(ctx -> abandon(ctx.getSource())))
                .then(Commands.literal("accept")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> accept(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("reload").requires(s -> s.hasPermission(2)).executes(ctx -> {
                    ContractConfig.load();
                    ctx.getSource().sendSuccess(() -> Component.literal("§aКонфиг приказов перезагружен."), true);
                    return 1;
                })));
    }

    public static String board(ServerPlayer player, BlockPos pos, java.util.List<Row> rows) {
        var server = player.getServer();
        var faction = FactionData.get(server).factionOf(player.getUUID());
        if (faction == null) return "Вступите во фракцию, чтобы принимать задания.";
        var manager = get(server);
        updateStarterDeployment(server, faction);
        int done = manager.doneToday.getOrDefault(faction, 0);
        int limit = ContractConfig.get().dailyLimitPerFaction;
        var active = manager.activeByFaction.get(faction);
        rows.add(new Row("Первый контракт", manager.starterStatus(server, faction).getString().replaceAll("§.", ""),
                "starter", "", manager.starterStage(faction) == StarterStage.REWARD && canClaimAt(player, pos)));
        for (var definition : ContractConfig.all()) {
            boolean current = active != null && active.contractId.equals(definition.id);
            String progress = (current ? active.progress : 0) + "/" + definition.targetCount;
            String reward = progress + " · " + definition.rewardTreasury + " кр. · " + definition.rewardControlPoints + " очк.";
            if (current) {
                long grace = cancelRemaining(server, active);
                rows.add(new Row("Активен: " + definition.title, reward, "", "", false));
                rows.add(new Row("Отменить контракт", grace > 0 ? "Без штрафа ещё " + grace + " с" : "Льготное время истекло",
                        "cancel", definition.id, grace > 0));
            } else {
                rows.add(new Row(definition.title, reward, "accept", definition.id, active == null && done < limit));
            }
        }
        return "Выполнено сегодня: " + done + "/" + limit;
    }

    private static long cancelRemaining(MinecraftServer server, Active active) {
        return Math.max(0, ContractConfig.get().cancelGraceSeconds
                - (server.overworld().getGameTime() - active.acceptedAtTick) / 20);
    }

    private static boolean canClaimAt(ServerPlayer player, BlockPos pos) {
        return player.serverLevel().hasChunkAt(pos)
                && player.serverLevel().getBlockState(pos).is(ModBlocks.HQ_CONSOLE.get())
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) <= 64;
    }

    public static void boardAction(ServerPlayer player, BlockPos pos, String action, String argument) {
        var source = player.createCommandSourceStack();
        if (action.equals("accept")) accept(source, argument);
        if (action.equals("starter") && canClaimAt(player, pos)) useStarterConsole(player, pos);
        if (action.equals("cancel")) {
            var faction = FactionData.get(player.getServer()).factionOf(player.getUUID());
            var active = get(player.getServer()).activeByFaction.get(faction);
            if (active != null && active.contractId.equals(argument) && cancelRemaining(player.getServer(), active) > 0) abandon(source);
        }
    }

    private static int list(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("§6=== Военные приказы (контракты) ==="), false);
        src.sendSuccess(() -> Component.literal("§e" + STARTER_TITLE + "§r — автоматически, один раз на фракцию. /flcontract starter"), false);
        for (ContractConfig.Def d : ContractConfig.all()) {
            src.sendSuccess(() -> Component.literal("§e" + d.id + "§r — " + d.title
                    + " (цель: " + d.targetCount + ") | награда: §a" + d.rewardTreasury + " кр.§r / §b+" + d.rewardControlPoints + " очк."), false);
        }
        return 1;
    }

    private static int status(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        String fac = FactionData.get(src.getServer()).factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        updateStarterDeployment(src.getServer(), fac);
        ContractManager mgr = get(src.getServer());
        src.sendSuccess(() -> mgr.starterStatus(src.getServer(), fac), false);
        Active a = mgr.activeByFaction.get(fac.toLowerCase());
        int used = mgr.doneToday.getOrDefault(fac.toLowerCase(), 0);
        if (a == null) {
            src.sendSuccess(() -> Component.literal("Нет активного приказа. Выполнено сегодня: "
                    + used + "/" + ContractConfig.get().dailyLimitPerFaction), false);
        } else {
            ContractConfig.Def d = ContractConfig.def(a.contractId);
            String title = d != null ? d.title : a.contractId;
            int target = d != null ? d.targetCount : 1;
            src.sendSuccess(() -> Component.literal("§6Активный приказ: §f" + title
                    + " §7(" + a.progress + "/" + target + ") | Сегодня: "
                    + used + "/" + ContractConfig.get().dailyLimitPerFaction), false);
        }
        return 1;
    }

    private static int starter(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer player)) return 0;
        MinecraftServer server = src.getServer();
        String faction = FactionData.get(server).factionOf(player.getUUID());
        if (faction == null) {
            src.sendFailure(Component.literal("Сначала вступите во фракцию."));
            return 0;
        }
        updateStarterDeployment(server, faction);
        src.sendSuccess(() -> get(server).starterStatus(server, faction), false);
        return 1;
    }

    private static int accept(CommandSourceStack src, String id) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        String fac = FactionData.get(src.getServer()).factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        ContractConfig.Def d = ContractConfig.def(id);
        if (d == null) { src.sendFailure(Component.literal("Неизвестный приказ: " + id)); return 0; }
        ContractManager mgr = get(src.getServer());
        if (mgr.activeByFaction.containsKey(fac.toLowerCase())) {
            src.sendFailure(Component.literal("У фракции уже есть активный приказ (/flcontract status)."));
            return 0;
        }
        int used = mgr.doneToday.getOrDefault(fac.toLowerCase(), 0);
        if (used >= ContractConfig.get().dailyLimitPerFaction) {
            src.sendFailure(Component.literal("Дневной лимит приказов исчерпан."));
            return 0;
        }
        Active a = new Active();
        a.contractId = d.id;
        a.progress = 0;
        a.acceptedAtTick = src.getServer().overworld().getGameTime();
        mgr.activeByFaction.put(fac.toLowerCase(), a);
        mgr.setDirty();
        src.sendSuccess(() -> Component.literal("§aПринят приказ: §f" + d.title), false);
        return 1;
    }

    private static int abandon(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        String fac = FactionData.get(src.getServer()).factionOf(p.getUUID());
        if (fac == null) return 0;
        ContractManager mgr = get(src.getServer());
        Active removed = mgr.activeByFaction.remove(fac.toLowerCase());
        if (removed == null) {
            src.sendFailure(Component.literal("Нет активного приказа."));
            return 0;
        }
        long elapsedSec = (src.getServer().overworld().getGameTime() - removed.acceptedAtTick) / 20L;
        if (elapsedSec > ContractConfig.get().cancelGraceSeconds) {
            FactionData.get(src.getServer()).addControlPoints(fac, -2);
            src.sendSuccess(() -> Component.literal("§eПриказ отменён (-2 очка контроля)."), false);
        } else {
            src.sendSuccess(() -> Component.literal("§7Приказ отменён без штрафа."), false);
        }
        mgr.setDirty();
        return 1;
    }

    public static ContractManager loadData(CompoundTag tag) {
        ContractManager mgr = new ContractManager();
        if (tag.contains("date")) mgr.lastDate = tag.getString("date");
        CompoundTag act = tag.getCompound("active");
        for (String fac : act.getAllKeys()) {
            CompoundTag c = act.getCompound(fac);
            Active a = new Active();
            a.contractId = c.getString("id");
            a.progress = c.getInt("progress");
            a.acceptedAtTick = c.getLong("acceptedAt");
            mgr.activeByFaction.put(fac, a);
        }
        CompoundTag done = tag.getCompound("doneToday");
        for (String fac : done.getAllKeys()) mgr.doneToday.put(fac, done.getInt(fac));
        CompoundTag starter = tag.getCompound("starter");
        for (String fac : starter.getAllKeys()) {
            try {
                mgr.starterByFaction.put(fac, StarterStage.valueOf(starter.getString(fac)));
            } catch (IllegalArgumentException ignored) {}
        }
        return mgr;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        tag.putString("date", lastDate);
        CompoundTag act = new CompoundTag();
        for (var e : activeByFaction.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putString("id", e.getValue().contractId);
            c.putInt("progress", e.getValue().progress);
            c.putLong("acceptedAt", e.getValue().acceptedAtTick);
            act.put(e.getKey(), c);
        }
        tag.put("active", act);
        CompoundTag done = new CompoundTag();
        for (var e : doneToday.entrySet()) done.putInt(e.getKey(), e.getValue());
        tag.put("doneToday", done);
        CompoundTag starter = new CompoundTag();
        starterByFaction.forEach((faction, stage) -> starter.putString(faction, stage.name()));
        tag.put("starter", starter);
        return tag;
    }
}
