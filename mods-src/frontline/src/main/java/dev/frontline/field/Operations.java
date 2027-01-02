package dev.frontline.field;

import dev.frontline.contracts.ContractManager;
import dev.frontline.events.EventManager;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.items.ModItems;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.OperationsPacket.Panel;
import dev.frontline.net.OperationsPacket.Request;
import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.net.OperationsPacket.State;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.CombinedArmsManager;
import dev.frontline.terminal.TerminalManager;
import dev.frontline.terminal.TradeIn;
import dev.frontline.zones.ControlPointConfig;
import dev.frontline.zones.ControlPointManager;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.PacketDistributor;

public final class Operations {
    private static final WeakHashMap<ServerPlayer, Session> sessions = new WeakHashMap<>();
    private static final WeakHashMap<ServerPlayer, Integer> nextRequest = new WeakHashMap<>();
    private static final WeakHashMap<ServerPlayer, java.util.EnumMap<Panel, Integer>> nextRefresh = new WeakHashMap<>();

    private record Session(Panel panel, BlockPos pos, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> dimension) {}

    private Operations() {}

    public static void open(ServerPlayer player, Panel panel, BlockPos pos) {
        if (!allowed(player, panel, pos)) return;
        sessions.put(player, new Session(panel, pos.immutable(), player.level().dimension()));
        send(player, panel, pos, true);
    }

    public static void handle(ServerPlayer player, Request request) {
        if (!allowed(player, request.panel(), request.pos())) return;
        var panel = request.panel();
        var pos = request.pos();
        boolean passive = panel == Panel.HUD || panel == Panel.COMMAND || panel == Panel.SELL;
        if (!passive && !new Session(panel, pos, player.level().dimension()).equals(sessions.get(player))) return;
        int now = player.getServer().getTickCount();
        if (request.action().isEmpty()) {
            var refresh = nextRefresh.computeIfAbsent(player, ignored -> new java.util.EnumMap<>(Panel.class));
            if (now < refresh.getOrDefault(panel, 0)) return;
            refresh.put(panel, now + 10);
        } else {
            if (now < nextRequest.getOrDefault(player, 0)) return;
            nextRequest.put(player, now + 4);
            switch (panel) {
                case RADIO -> RadioTowerData.panelAction(player, pos, request.action(), request.argument());
                case BARRACKS -> HqBuildingsManager.guardAction(player, pos, request.action(), request.argument());
                case GARAGE -> GarageService.action(player, pos, request.action(), request.argument());
                case CONTRACTS -> ContractManager.boardAction(player, pos, request.action(), request.argument());
                case FIELD -> FieldOpsManager.useConsole(player, request.action(), pos);
                case SELL -> TradeIn.sell(player, request.action(), request.argument());
                default -> {}
            }
        }
        send(player, panel, pos, false);
    }

    private static boolean allowed(ServerPlayer player, Panel panel, BlockPos pos) {
        if (player.isSpectator() || !player.isAlive()) return false;
        if (panel == Panel.HUD || panel == Panel.COMMAND) return true;
        if (panel == Panel.CONTRACTS && pos.equals(BlockPos.ZERO)) return true;
        if (panel == Panel.SELL) {
            if (player.getInventory().contains(new net.minecraft.world.item.ItemStack(ModItems.TERMINAL.get()))) return true;
            var factions = FactionData.get(player.getServer());
            var faction = factions.state(factions.factionOf(player.getUUID()));
            var level = player.serverLevel();
            return faction != null && faction.hqCenter != null && level.dimension().location().equals(faction.hqDimension)
                    && player.distanceToSqr(Vec3.atCenterOf(faction.hqCenter)) <= 64 && level.hasChunkAt(faction.hqCenter)
                    && level.getBlockState(faction.hqCenter).is(ModBlocks.HQ_CONSOLE.get());
        }
        var level = player.serverLevel();
        if (!level.hasChunkAt(pos) || player.distanceToSqr(Vec3.atCenterOf(pos)) > 64) return false;
        var block = level.getBlockState(pos);
        return switch (panel) {
            case RADIO -> block.is(ModBlocks.RADIO_TOWER.get());
            case BARRACKS -> block.is(ModBlocks.BARRACKS_POST.get());
            case GARAGE -> block.is(ModBlocks.GARAGE_PAD.get());
            case POINT -> block.is(ModBlocks.CONTROL_POINT_BEACON.get());
            case CONTRACTS, FIELD -> block.is(ModBlocks.HQ_CONSOLE.get());
            default -> false;
        };
    }

    private static void send(ServerPlayer player, Panel panel, BlockPos pos, boolean open) {
        List<Row> rows = new ArrayList<>();
        String summary = switch (panel) {
            case RADIO -> RadioTowerData.panel(player, pos, rows);
            case BARRACKS -> HqBuildingsManager.guardPanel(player, pos, rows);
            case GARAGE -> GarageService.panel(player, pos, rows);
            case POINT -> point(player, pos, rows);
            case CONTRACTS -> ContractManager.board(player, pos, rows);
            case FIELD -> FieldOpsManager.panel(player, rows);
            case COMMAND -> CombinedArmsManager.commandPanel(player, rows, true);
            case HUD -> hud(player, rows);
            case SELL -> TradeIn.panel(player, rows);
        };
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new State(panel, pos, open, summary, List.copyOf(rows.subList(0, Math.min(rows.size(), 80)))));
    }

    private static String point(ServerPlayer player, BlockPos pos, List<Row> rows) {
        var level = player.serverLevel();
        var state = ControlPointManager.get(level.getServer()).allStates().values().stream()
                .filter(p -> pos.equals(p.pos) && level.dimension().location().equals(p.dimension)).findFirst().orElse(null);
        if (state == null) return "Маяк пока не привязан к контрольной точке.";
        var definition = ControlPointConfig.def(state.id);
        var factions = FactionData.get(level.getServer());
        var config = ControlPointConfig.get();
        rows.add(new Row("Владелец", state.ownerFaction == null || state.ownerFaction.isBlank()
                ? "Нейтральная" : factions.displayName(state.ownerFaction)));
        rows.add(new Row("Захват", state.progressTicks + " / " + Math.max(5, config.captureTimeSeconds) + " с"));
        if (definition == null) return state.id;
        rows.add(new Row("Доход за " + config.tickIncomeIntervalSeconds + " с",
                definition.incomeCredits + " кр. · " + definition.fuelMinutesPerTick + " мин топлива · "
                + definition.controlPointsPerTick + " очк."));
        if (definition.unlocksAirstrikeDiscountPercent > 0) {
            rows.add(new Row("Бонус аэродрома", "Авиаудар −" + definition.unlocksAirstrikeDiscountPercent + "%"));
        } else if (state.id.equals("factory")) {
            rows.add(new Row("Бонус завода", "Маяк «Град» −25%"));
        }
        return definition.displayName;
    }

    private static String hud(ServerPlayer player, List<Row> rows) {
        var server = player.getServer();
        var factions = FactionData.get(server);
        String id = factions.factionOf(player.getUUID());
        if (id == null) return "";
        var state = factions.state(id);
        var points = ControlPointManager.get(server).allStates().values();
        long controlled = points.stream().filter(p -> id.equals(p.ownerFaction)).count();
        rows.add(new Row(state.treasury + " кр. · точек: " + controlled,
                RadioTowerData.hasActiveSignal(server, id) ? "Связь" : "Связь потеряна"));
        var capture = points.stream().filter(p -> player.level().dimension().location().equals(p.dimension)
                && p.progressTicks > 0 && (id.equals(p.capturingFaction) || id.equals(p.ownerFaction))).findFirst();
        rows.add(new Row(capture.map(p -> "Захват: " + p.id + " · "
                + Math.max(0, ControlPointConfig.get().captureTimeSeconds - p.progressTicks) + " с")
                .orElseGet(() -> EventManager.panelTimer(server)), ""));
        return factions.displayName(id);
    }
}
