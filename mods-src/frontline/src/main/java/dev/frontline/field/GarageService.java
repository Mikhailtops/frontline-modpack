package dev.frontline.field;

import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.CombinedArmsManager;
import dev.frontline.terminal.TerminalManager;
import java.lang.reflect.Method;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class GarageService {
    private static final int IRON_COST = 8;

    private record VehicleApi(Class<?> type, Method health, Method maxHealth, Method setHealth) {
        static VehicleApi connect() {
            try {
                var type = Class.forName("com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity");
                return new VehicleApi(type, type.getMethod("getHealth"), type.getMethod("getMaxHealth"),
                        type.getMethod("setHealth", float.class));
            } catch (ReflectiveOperationException | LinkageError e) {
                return null;
            }
        }
    }

    private static final class Bridge {
        private static final VehicleApi api = VehicleApi.connect();
    }

    private GarageService() {}

    public record Health(float current, float max) {}

    public static Health health(Entity entity) {
        var api = Bridge.api;
        if (api == null || !api.type.isInstance(entity)) return null;
        try {
            return new Health((float) api.health.invoke(entity), (float) api.maxHealth.invoke(entity));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static boolean access(ServerPlayer player, BlockPos pos, String faction) {
        if (faction == null) return false;
        var buildings = HqBuildingsManager.get(player.getServer()).of(faction);
        return pos.above().equals(buildings.garagePos)
                && player.level().dimension().location().equals(buildings.garageDim)
                && faction.equals(FactionData.get(player.getServer()).hqOwnerAt(buildings.garageDim, pos));
    }

    private static Entity nearest(ServerPlayer player, BlockPos pos, String faction) {
        var center = Vec3.atCenterOf(pos);
        return player.serverLevel().getEntities((Entity) null, new AABB(pos).inflate(16), entity -> {
            if (!entity.isAlive() || !faction.equals(CombinedArmsManager.factionOf(entity))) return false;
            var health = health(entity);
            return health != null && health.current > 0 && health.current < health.max;
        }).stream().min(Comparator.comparingDouble(entity -> entity.distanceToSqr(center))).orElse(null);
    }

    public static String panel(ServerPlayer player, BlockPos pos, List<Row> rows) {
        var server = player.getServer();
        String faction = FactionData.get(server).factionOf(player.getUUID());
        if (!access(player, pos, faction)) return "Площадка должна быть привязана к вашему штабу.";
        boolean signal = RadioTowerData.hasActiveSignal(server, faction);
        int discount = HqBuildingsManager.vehicleDiscountPercent(server, faction);
        var vehicle = nearest(player, pos, faction);
        rows.add(new Row("Ремонт ближайшей техники", vehicle == null ? "Нет повреждённой техники рядом"
                : vehicle.getName().getString() + " · " + IRON_COST + " железа", "repair", "",
                vehicle != null && (player.isCreative() || countIron(player) >= IRON_COST)));
        var catalog = TerminalManager.state(player, false);
        for (var offer : catalog.entries()) {
            if (!offer.vehicle()) continue;
            String price = player.isCreative() ? "Креатив" : offer.cost() + " кр.";
            rows.add(new Row(offer.label(), price + " · T" + offer.minTier() + " · КД "
                    + offer.cooldownSec() + " с" + (offer.remainingSec() > 0 ? " · осталось " + offer.remainingSec() + " с" : ""),
                    "order", offer.id(), signal && (player.isCreative() || (catalog.techTier() >= offer.minTier()
                    && offer.remainingSec() == 0 && catalog.treasury() >= offer.cost()))));
        }
        var ai = new java.util.ArrayList<Row>();
        CombinedArmsManager.commandPanel(player, ai, false);
        for (var row : ai) rows.add(new Row(row.label(), row.detail(), row.action(), row.argument(), signal && row.enabled()));
        return (signal ? "Связь активна" : "Связь потеряна") + " · скидка ангара " + discount + "%";
    }

    public static void action(ServerPlayer player, BlockPos pos, String action, String argument) {
        var f = FactionData.get(player.getServer()).factionOf(player.getUUID());
        if (!access(player, pos, f)) return;
        switch (action) {
            case "order" -> {
                if (TerminalManager.offers().stream().anyMatch(o -> o.id().equals(argument) && o.entitySpawn())) {
                    TerminalManager.processOrder(player, argument);
                }
            }
            case "dispatch" -> {
                if (RadioTowerData.hasActiveSignal(player.getServer(), f)) CombinedArmsManager.request(player, argument);
            }
            case "repair" -> repair(player, pos, f);
            default -> {}
        }
    }

    private static int countIron(ServerPlayer player) {
        return player.getInventory().items.stream().filter(stack -> stack.is(Items.IRON_INGOT))
                .mapToInt(stack -> stack.getCount()).sum();
    }

    private static void repair(ServerPlayer player, BlockPos pos, String faction) {
        var entity = nearest(player, pos, faction);
        if (entity == null || (!player.isCreative() && countIron(player) < IRON_COST)) return;
        var health = health(entity);
        if (health == null) return;
        try {
            Bridge.api.setHealth.invoke(entity, Math.min(health.max, health.current + health.max / 4));
        } catch (ReflectiveOperationException e) {
            return;
        }
        if (!player.isCreative()) {
            int remaining = IRON_COST;
            for (var stack : player.getInventory().items) {
                if (!stack.is(Items.IRON_INGOT)) continue;
                int used = Math.min(stack.getCount(), remaining);
                stack.shrink(used);
                remaining -= used;
                if (remaining == 0) break;
            }
            player.getInventory().setChanged();
        }
    }
}
