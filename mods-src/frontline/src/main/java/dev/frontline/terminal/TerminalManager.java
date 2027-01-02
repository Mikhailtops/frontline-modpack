package dev.frontline.terminal;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.economy.MarketEconomy;
import dev.frontline.factions.FactionData;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.items.WalletItem;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncTerminalPacket;
import dev.frontline.radio.RadioTowerData;
import dev.frontline.squads.SquadCommandManager;
import dev.frontline.tech.TechManager;
import dev.frontline.zones.ControlPointManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.commands.Commands;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.network.PacketDistributor;

public final class TerminalManager {
    public static final String REFRESH_ID = "__refresh__";

    public static boolean isAir(String id) {
        return Set.of("veh_ah6", "veh_mi28", "veh_f22", "veh_f35", "veh_su34").contains(id);
    }

    public static boolean isDrone(String id) {
        return id.startsWith("drone_") || id.equals("shahed") || id.equals("ew_reb");
    }

    public static boolean isSupply(String id) {
        return Set.of("rifle_supply", "heavy_supply", "first_aid", "ceramic_plate", "heavy_plate",
                "military_plate", "gas_mask", "night_vision", "night_vision_blue").contains(id);
    }

    public static final String UPGRADE_TECH_ID = "__upgrade_tech__";

    public record Offer(String id, String label, int cost, int cooldownSec, int minTier, String targetId,
                        boolean entitySpawn, int quantity) {
        public Offer(String id, String label, int cost, int cooldownSec, int minTier, String targetId, boolean entitySpawn) {
            this(id, label, cost, cooldownSec, minTier, targetId, entitySpawn, 1);
        }
    }

    private static final String RADIO_TOWER_OFFER_ID = "radio_tower";
    private static final Set<String> RESERVE_OFFERS = Set.of(RADIO_TOWER_OFFER_ID, "hq_console", "garage_pad", "barracks_post");
    private static final List<Offer> OFFERS = List.of(
            // Tier 1: infantry support, light transport, recon
            new Offer(RADIO_TOWER_OFFER_ID, "Радиовышка фракции", 700, 180, 1, "frontline:radio_tower", false),
            new Offer("rpg", "ПТРК / RPG-7", 600, 60, 1, "superbwarfare:rpg", false),
            new Offer("veh_truck", "Грузовик (SBW)", 1200, 180, 1, "superbwarfare:truck", true),
            new Offer("veh_pickup_hmg", "Пикап с пулемётом", 2000, 300, 1, "superbwarfare:sodayo_pick_up_hmg", true),
            new Offer("drone_recon", "Разведдрон (Skyfront)", 650, 90, 1, "skyfront:drone", true),
            new Offer("rifle_supply", "Патроны SBW ×32", 120, 45, 1, "superbwarfare:rifle_ammo", false, 32),
            new Offer("heavy_supply", "Тяжёлые патроны SBW ×16", 160, 60, 1, "superbwarfare:heavy_ammo", false, 16),
            new Offer("first_aid", "Бинты ×3", 60, 45, 1, "marbledsfirstaid:bandages", false, 3),
            new Offer("hq_console", "Резервный КП штаба", 200, 60, 1, "frontline:hq_console", false),
            new Offer("garage_pad", "Резервная площадка ангара", 350, 90, 1, "frontline:garage_pad", false),
            new Offer("barracks_post", "Резервный пост казармы", 250, 90, 1, "frontline:barracks_post", false),
            new Offer("flashbang", "Светошумовая граната", 120, 35, 1, "tacz_tactical_breaching:flashbang_grenade", false),
            new Offer("frag", "Осколочная граната", 220, 50, 2, "tacz_tactical_breaching:frag_grenade", false),
            new Offer("ceramic_plate", "Керамическая пластина", 160, 35, 1, "tacz_tactical_breaching:ceramic_plate", false),
            new Offer("heavy_plate", "Тяжёлая пластина", 290, 45, 2, "tacz_tactical_breaching:heavy_plate", false),
            new Offer("military_plate", "Армейская пластина", 390, 55, 3, "tacz_tactical_breaching:military_grade_plate", false),
            new Offer("gas_mask", "Противогаз", 180, 40, 1, "tacz_tactical_breaching:gas_mask", false),
            new Offer("handcuffs", "Наручники", 95, 25, 1, "tacz_tactical_breaching:handcuffs", false),
            new Offer("handcuff_key", "Ключ от наручников", 30, 15, 1, "tacz_tactical_breaching:handcuff_key", false),
            new Offer("night_vision", "Прибор ночного видения", 320, 65, 2, "night_vision_curios:night_vision_green", false),
            new Offer("night_vision_blue", "ПНВ с синей подсветкой", 350, 65, 2, "night_vision_curios:nightvision_blue", false),
            // Tier 2: IFVs, ATGM, FPV/thermal drones, EW
            new Offer("javelin", "ПТРК Javelin", 1800, 180, 2, "superbwarfare:javelin", false),
            new Offer("veh_lav", "БМП LAV-150", 5500, 600, 2, "superbwarfare:lav_150", true),
            new Offer("veh_bmp2", "БМП-2", 7500, 720, 2, "superbwarfare:bmp_2", true),
            new Offer("veh_bradley", "БМП M2 Bradley", 8000, 720, 2, "superbwarfare:bradley", true),
            new Offer("drone_fpv", "FPV-камикадзе", 900, 75, 2, "skyfront:fpv_drone", true),
            new Offer("drone_thermal", "Дрон-тепловизор", 1300, 120, 2, "skyfront:thermal_drone", true),
            new Offer("ew_reb", "Станция РЭБ (Skyfront)", 2000, 240, 2, "skyfront:reb", true),
            // Tier 3: MBTs, attack helis, AA, Shaheds, Grad MLRS
            new Offer("igla", "ПЗРК Игла 9К38", 1600, 180, 3, "superbwarfare:igla_9k38", false),
            new Offer("grad_beacon", "Маяк РСЗО «Град» (20 ракет)", 2400, 300, 3, "frontline:grad_beacon", false),
            new Offer("shahed", "Ударный Shahed (Skyfront)", 2800, 300, 3, "skyfront:shahed", true),
            new Offer("veh_t90a", "Танк Т-90А", 14000, 1200, 3, "superbwarfare:t_90a", true),
            new Offer("veh_m1a2", "Танк M1A2 Abrams", 15000, 1200, 3, "superbwarfare:m_1a_2", true),
            new Offer("veh_pantsir", "ЗРПК Панцирь (Ash)", 12000, 1080, 3, "ashvehicle:pa_pantsir", true),
            new Offer("veh_ah6", "Вертолёт AH-6", 9500, 900, 3, "superbwarfare:ah_6", true),
            new Offer("veh_mi28", "Ударный Ми-28", 16000, 1320, 3, "superbwarfare:mi_28", true),
            // Tier 4: Air superiority jets, A-10 airstrike, heavy TOS
            new Offer("airstrike_beacon", "Маяк авиаудара A-10", 3200, 420, 4, "frontline:airstrike_beacon", false),
            new Offer("veh_tos", "ТОС-1А «Солнцепёк»", 19000, 1500, 4, "ashvehicle:tos", true),
            new Offer("veh_f22", "Истребитель F-22", 24000, 1800, 4, "ashvehicle:f-22", true),
            new Offer("veh_f35", "Истребитель F-35A", 24000, 1800, 4, "ashvehicle:f-35a", true),
            new Offer("veh_su34", "Бомбардировщик Су-34", 26000, 1800, 4, "ashvehicle:su-34", true)
    );

    private static final Map<String, Long> COOLDOWN_UNTIL = new HashMap<>();

    private TerminalManager() {}

    public static List<Offer> offers() { return OFFERS; }

    public static void sendState(ServerPlayer player, boolean openScreen) {
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), state(player, openScreen));
    }

    public static SyncTerminalPacket state(ServerPlayer player, boolean openScreen) {
        MinecraftServer server = player.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(player.getUUID());
        boolean signal = fac != null && RadioTowerData.hasActiveSignal(server, fac);
        long treasury = fac != null ? fdata.state(fac).treasury : 0L;
        long controlPts = fac != null ? fdata.state(fac).controlPoints : 0L;
        String fname = fac != null ? fdata.displayName(fac) : "Без фракции";
        int tier = fac != null ? TechManager.tierOf(server, fac) : 1;
        int airDiscount = fac != null ? ControlPointManager.airstrikeDiscountPercent(server, fac) : 0;
        boolean ownsFactory = fac != null && ownsPoint(server, fac, "factory");

        List<SyncTerminalPacket.Entry> entries = new ArrayList<>();
        for (Offer o : OFFERS) {
            if (!offerAvailable(o) || (fac == null && !requiresSignal(o.id))) continue;
            int dyn = MarketEconomy.adjustPrice(server, o.id, o.cost);
            int price = dyn;
            if (o.entitySpawn && fac != null) {
                int vDisc = HqBuildingsManager.vehicleDiscountPercent(server, fac);
                if (vDisc > 0) price = Math.max(1, price * (100 - vDisc) / 100);
            }
            if (o.id.equals("airstrike_beacon") && airDiscount > 0) {
                price = Math.max(1, dyn * (100 - airDiscount) / 100);
            } else if (o.id.equals("grad_beacon") && ownsFactory) {
                price = Math.max(1, dyn * 75 / 100);
            }
            int cooldown = o.entitySpawn ? o.cooldownSec * HqBuildingsManager.vehicleCooldownPercent(server, fac) / 100 : o.cooldownSec;
            long remaining = COOLDOWN_UNTIL.getOrDefault(fac + "|" + o.id, 0L) - server.overworld().getGameTime();
            entries.add(new SyncTerminalPacket.Entry(o.id, o.label, price, o.entitySpawn, o.minTier, cooldown,
                    player.isCreative() ? 0 : (int) Math.max(0, (remaining + 19) / 20), MarketEconomy.multiplier(server, o.id)));
        }

        TechManager.TierCost next = TechManager.nextCost(tier);
        String nextLabel = next == null ? "" : ("Tier " + next.tier() + " (" + next.controlPoints() + " очк., " + next.treasuryCredits() + " кр.)");

        return new SyncTerminalPacket(openScreen, fname, signal, treasury, controlPts,
                WalletItem.totalInInventory(player), tier, nextLabel, List.copyOf(entries));
    }

    private static boolean ownsPoint(MinecraftServer server, String factionId, String pointId) {
        var ps = ControlPointManager.get(server).allStates().get(pointId);
        return ps != null && factionId.equalsIgnoreCase(ps.ownerFaction);
    }

    public static boolean requiresSignal(String offerId) {
        return !RESERVE_OFFERS.contains(offerId);
    }

    private static boolean offerAvailable(Offer offer) {
        ResourceLocation id = ResourceLocation.tryParse(offer.targetId);
        return id != null && (offer.entitySpawn ? BuiltInRegistries.ENTITY_TYPE.containsKey(id) : BuiltInRegistries.ITEM.containsKey(id));
    }

    public static void processOrder(ServerPlayer player, String offerId) {
        if (player.isSpectator() || !player.isAlive()) return;
        if (REFRESH_ID.equals(offerId)) {
            if (player.getInventory().contains(new ItemStack(dev.frontline.items.ModItems.TERMINAL.get()))) sendState(player, false);
            return;
        }
        if (UPGRADE_TECH_ID.equals(offerId)) {
            TechManager.tryUpgrade(player);
            sendState(player, false);
            return;
        }
        MinecraftServer server = player.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(player.getUUID());
        if (fac == null) {
            player.sendSystemMessage(Component.literal("§cСначала вступите во фракцию: /fl faction join <zk|vf|sd>"));
            return;
        }
        Offer offer = OFFERS.stream().filter(o -> o.id.equals(offerId)).findFirst().orElse(null);
        if (offer == null || !offerAvailable(offer)) return;
        if (requiresSignal(offer.id) && !RadioTowerData.hasActiveSignal(server, fac)) {
            player.sendSystemMessage(Component.literal("§c[СВЯЗЬ ПОТЕРЯНА] Для этого заказа нужна активная вышка. Резервные модули доступны без связи."));
            sendState(player, false);
            return;
        }

        int tier = TechManager.tierOf(server, fac);
        if (!player.isCreative() && tier < offer.minTier) {
            player.sendSystemMessage(Component.literal("§cТребуется уровень технологий §eTier " + offer.minTier + "§c!"));
            return;
        }

        long now = server.overworld().getGameTime();
        String cdKey = fac + "|" + offer.id;
        if (!player.isCreative() && COOLDOWN_UNTIL.getOrDefault(cdKey, 0L) > now) {
            long sec = (COOLDOWN_UNTIL.get(cdKey) - now) / 20L;
            player.sendSystemMessage(Component.literal("§eПозиция на перезарядке: ещё " + sec + " сек."));
            return;
        }

        int airDiscount = offer.id.equals("airstrike_beacon")
                ? ControlPointManager.airstrikeDiscountPercent(server, fac) : 0;
        int dyn = MarketEconomy.adjustPrice(server, offer.id, offer.cost);
        int price = dyn;
        if (offer.entitySpawn) {
            int vDisc = HqBuildingsManager.vehicleDiscountPercent(server, fac);
            if (vDisc > 0) price = Math.max(1, price * (100 - vDisc) / 100);
        }
        if (airDiscount > 0) price = Math.max(1, dyn * (100 - airDiscount) / 100);
        else if (offer.id.equals("grad_beacon") && ownsPoint(server, fac, "factory")) price = Math.max(1, dyn * 75 / 100);

        if (!player.isCreative() && !fdata.spendTreasury(fac, price)) {
            player.sendSystemMessage(Component.literal("§cНедостаточно кредитов в казне фракции! Нужно: " + price));
            return;
        }

        boolean delivered = offer.entitySpawn
                ? spawnVehicle(player, fac, offer.targetId, offer.label)
                : giveItem(player, offer.targetId, offer.quantity);
        if (!delivered) {
            if (!player.isCreative()) fdata.addTreasury(fac, price);
            player.sendSystemMessage(Component.literal("§cНе удалось выдать " + offer.targetId + " (средства возвращены)."));
            return;
        }
        if (!player.isCreative()) {
            long cdTicks = offer.cooldownSec * 20L;
            if (offer.entitySpawn) {
                cdTicks = cdTicks * HqBuildingsManager.vehicleCooldownPercent(server, fac) / 100L;
            }
            COOLDOWN_UNTIL.put(cdKey, now + cdTicks);
            MarketEconomy.recordBuy(server, offer.id);
            player.sendSystemMessage(Component.literal("§a[ТЕРМИНАЛ] Заказ выполнен: §f" + offer.label + " §7(-" + price + " из казны)"));
        } else {
            player.sendSystemMessage(Component.literal("§a[ТЕРМИНАЛ] Выдано (креатив): §f" + offer.label));
        }
        sendState(player, false);
    }

    private static boolean giveItem(ServerPlayer player, String id, int quantity) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return false;
        Item item = BuiltInRegistries.ITEM.get(rl);
        if (item == Items.AIR) return false;
        ItemStack stack = new ItemStack(item, Math.min(quantity, item.getMaxStackSize()));
        if (!player.getInventory().add(stack)) player.drop(stack, false);
        return true;
    }

    private static boolean spawnVehicle(ServerPlayer player, String factionId, String id, String label) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null) return false;
        EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(rl);
        if (type == EntityType.PIG && !id.equals("minecraft:pig")) return false;
        net.minecraft.server.level.ServerLevel[] targetLvl = {player.serverLevel()};
        net.minecraft.core.BlockPos garage = HqBuildingsManager.garageSpawnPos(player.getServer(), factionId, targetLvl);
        Entity entity = type.create(targetLvl[0]);
        if (entity == null) return false;
        if (garage != null) {
            entity.setPos(garage.getX() + 0.5, garage.getY() + 0.5, garage.getZ() + 0.5);
            player.sendSystemMessage(Component.literal("§7Техника доставлена на ангарную площадку: " + garage.toShortString()));
        } else {
            double yaw = Math.toRadians(player.getYRot());
            entity.setPos(player.getX() - Math.sin(yaw) * 4.0, player.getY() + 0.5, player.getZ() + Math.cos(yaw) * 4.0);
        }
        entity.setYRot(player.getYRot());
        SquadCommandManager.tagVehicle(player.getServer(), entity, factionId, label);
        return targetLvl[0].addFreshEntity(entity);
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flterminal")
                .then(Commands.literal("open").executes(ctx -> {
                    if (ctx.getSource().getEntity() instanceof ServerPlayer p) {
                        sendState(p, true);
                        return 1;
                    }
                    return 0;
                }))
                .then(Commands.literal("order")
                        .then(Commands.argument("id", StringArgumentType.word())
                                .executes(ctx -> {
                                    if (ctx.getSource().getEntity() instanceof ServerPlayer p) {
                                        processOrder(p, StringArgumentType.getString(ctx, "id"));
                                        return 1;
                                    }
                                    return 0;
                                }))));
    }
}
