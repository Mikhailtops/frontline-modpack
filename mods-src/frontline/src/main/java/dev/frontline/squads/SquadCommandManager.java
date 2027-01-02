package dev.frontline.squads;

import dev.frontline.airstrike.AirborneDropManager;
import dev.frontline.blocks.ModBlocks;
import dev.frontline.factions.FactionData;
import dev.frontline.garrison.GarrisonManager;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.items.ModItems;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.MapOrdersPacket;
import dev.frontline.net.SyncUnitMarkersPacket.Kind;
import dev.frontline.net.SyncCommandPacket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.network.PacketDistributor;

public final class SquadCommandManager {
    public enum OrderType { HOLD, FOLLOW, MOVE, ATTACK, ATTACK_MOVE }

    public static final String VEH_TAG_PREFIX = "fl_veh_";
    public static final String INFANTRY_TAG_PREFIX = "fl_infantry_";
    private static final String STARTER_FLAG = "fl_starter_v1";
    private static final String MANUAL_FLAG = "fl_manual_v1";

    private static final class ActiveOrder {
        OrderType type = OrderType.HOLD;
        UUID ownerPlayer;
        BlockPos targetPos;
        UUID targetEntity;
        ResourceKey<Level> dimension;
    }

    private static final Map<String, ActiveOrder> ORDERS = new HashMap<>();
    private static int tickCounter = 0;

    private SquadCommandManager() {}

    public static void started(ServerStartedEvent event) {
        ORDERS.clear();
        ensureTeams(event.getServer());
    }

    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        String fac = FactionData.get(sp.getServer()).factionOf(sp.getUUID());
        if (fac != null) assignPlayerTeam(sp.getServer(), sp, fac);

        // Give one-time starter kit so players never need admin /give commands!
        var pdata = sp.getPersistentData();
        if (!pdata.getBoolean(STARTER_FLAG)) {
            pdata.putBoolean(STARTER_FLAG, true);
            giveOrDrop(sp, new ItemStack(ModItems.TERMINAL.get()));
            giveOrDrop(sp, new ItemStack(ModItems.COMMAND_TABLET.get()));
            giveOrDrop(sp, new ItemStack(ModItems.WALLET.get()));
            giveOrDrop(sp, new ItemStack(ModBlocks.HQ_CONSOLE_ITEM.get()));
            sp.sendSystemMessage(Component.literal("§a[FRONTLINE] §fВыдан стартовый набор: Терминал, Планшет приказов, Кошелёк и КП штаба."));
        }
        if (!pdata.getBoolean(MANUAL_FLAG)) {
            pdata.putBoolean(MANUAL_FLAG, true);
            giveOrDrop(sp, new ItemStack(ModItems.FIELD_MANUAL.get()));
            sp.sendSystemMessage(Component.literal("§e[FRONTLINE] §fВыдан §aПолевой справочник§f (ПКМ или §bF4§f / §b/flmanual§f)."));
        }
    }

    private static void giveOrDrop(ServerPlayer sp, ItemStack stack) {
        if (!sp.getInventory().add(stack)) sp.drop(stack, false);
    }

    public static void onMount(EntityMountEvent event) {
        if (!event.isMounting()) return;
        if (!(event.getEntityMounting() instanceof ServerPlayer sp)) return;
        Entity veh = event.getEntityBeingMounted();
        if (veh == null) return;
        ResourceLocation rl = BuiltInRegistries.ENTITY_TYPE.getKey(veh.getType());
        if (rl == null) return;
        String ns = rl.getNamespace();
        if (!ns.equals("superbwarfare") && !ns.equals("ashvehicle") && !ns.equals("skyfront")) return;
        String fac = FactionData.get(sp.getServer()).factionOf(sp.getUUID());
        if (fac != null) {
            String prev = veh.getPersistentData().getString("fl_vehicle_faction");
            boolean captured = !prev.isBlank() && !prev.equalsIgnoreCase(fac);
            tagVehicle(sp.getServer(), veh, fac, veh.getType().getDescription().getString());
            if (captured) {
                sp.sendSystemMessage(Component.literal("§e[IFF] §fТехника захвачена у §c[" + factionTag(prev)
                        + "]§f → §a[" + factionTag(fac) + "]§f!"));
            }
        }
    }

    public static void ensureTeams(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        // Stealth IFF: allies see team tags, enemies must spot visually by helmet/armband/patch/thermal!
        ensureTeam(sb, "fl_zk", "[ЗК] ", ChatFormatting.BLUE, Team.Visibility.HIDE_FOR_OTHER_TEAMS);
        ensureTeam(sb, "fl_vf", "[ВФ] ", ChatFormatting.RED, Team.Visibility.HIDE_FOR_OTHER_TEAMS);
        ensureTeam(sb, "fl_sd", "[СД] ", ChatFormatting.GREEN, Team.Visibility.HIDE_FOR_OTHER_TEAMS);
        ensureTeam(sb, "fl_garrison7", "[Г-7] ", ChatFormatting.GOLD, Team.Visibility.ALWAYS);
    }

    private static void ensureTeam(Scoreboard sb, String name, String prefix, ChatFormatting color, Team.Visibility vis) {
        PlayerTeam team = sb.getPlayerTeam(name);
        if (team == null) team = sb.addPlayerTeam(name);
        team.setPlayerPrefix(Component.literal(prefix).withStyle(color));
        team.setColor(color);
        team.setAllowFriendlyFire(false);
        team.setNameTagVisibility(vis);
    }

    public static ChatFormatting factionColor(String factionId) {
        if (factionId == null) return ChatFormatting.GRAY;
        return switch (factionId.toLowerCase()) {
            case "zk" -> ChatFormatting.BLUE;
            case "vf" -> ChatFormatting.RED;
            case "sd" -> ChatFormatting.GREEN;
            case "garrison7" -> ChatFormatting.GOLD;
            default -> ChatFormatting.WHITE;
        };
    }

    public static String factionTag(String factionId) {
        if (factionId == null) return "?";
        return switch (factionId.toLowerCase()) {
            case "zk" -> "ЗК";
            case "vf" -> "ВФ";
            case "sd" -> "СД";
            case "garrison7" -> "Г-7";
            default -> factionId.toUpperCase();
        };
    }

    public static void assignEntityTeam(MinecraftServer server, Entity entity, String factionId) {
        if (server == null || entity == null || factionId == null || factionId.isBlank()) return;
        ensureTeams(server);
        PlayerTeam team = server.getScoreboard().getPlayerTeam("fl_" + factionId.toLowerCase());
        if (team != null) server.getScoreboard().addPlayerToTeam(entity.getStringUUID(), team);
    }

    public static void assignPlayerTeam(MinecraftServer server, ServerPlayer player, String factionId) {
        if (server == null || player == null || factionId == null || factionId.isBlank()) return;
        ensureTeams(server);
        PlayerTeam team = server.getScoreboard().getPlayerTeam("fl_" + factionId.toLowerCase());
        if (team != null) server.getScoreboard().addPlayerToTeam(player.getScoreboardName(), team);
    }

    public static boolean deployStarterInfantry(ServerLevel level, String faction, BlockPos barracks) {
        var positions = new ArrayList<BlockPos>(2);
        for (BlockPos column : BlockPos.spiralAround(barracks, 3, Direction.EAST, Direction.SOUTH)) {
            for (int height = -1; height <= 1; height++) {
                BlockPos pos = column.offset(0, height, 0);
                if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) continue;
                BlockPos floor = pos.below();
                if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)) continue;
                AABB space = AABB.ofSize(Vec3.atBottomCenterOf(pos).add(0, 1, 0), 0.8, 2, 0.8);
                if (level.noCollision(space) && !level.containsAnyLiquid(space)
                        && level.getEntities((Entity) null, space, Entity::isAlive).isEmpty()) {
                    positions.add(pos.immutable());
                    break;
                }
            }
            if (positions.size() == 2) break;
        }
        if (positions.size() < 2) return false;

        var infantry = new ArrayList<Mob>(2);
        for (BlockPos pos : positions) {
            Mob mob = EasyNpcSpawner.spawnFieldInfantry(level, pos, faction);
            if (mob == null) {
                infantry.forEach(Entity::discard);
                return false;
            }
            infantry.add(mob);
        }
        for (Mob mob : infantry) {
            mob.addTag(INFANTRY_TAG_PREFIX + faction);
            mob.setPersistenceRequired();
            assignEntityTeam(level.getServer(), mob, faction);
        }
        return true;
    }

    public static void tagVehicle(MinecraftServer server, Entity vehicle, String factionId, String label) {
        if (server == null || vehicle == null || factionId == null || factionId.isBlank()) return;
        // Strip old faction vehicle tags if re-claimed!
        for (String old : new String[]{"zk", "vf", "sd", "garrison7"}) {
            vehicle.removeTag(VEH_TAG_PREFIX + old);
        }
        vehicle.addTag(VEH_TAG_PREFIX + factionId.toLowerCase());
        vehicle.getPersistentData().putString("fl_vehicle_faction", factionId.toLowerCase());
        assignEntityTeam(server, vehicle, factionId);
        ChatFormatting col = factionColor(factionId);
        vehicle.setCustomName(Component.literal("[" + factionTag(factionId) + "] ").withStyle(col)
                .append(Component.literal(label).withStyle(ChatFormatting.WHITE)));
        vehicle.setCustomNameVisible(true);
    }

    public static void sendState(ServerPlayer p, boolean openScreen) {
        MinecraftServer server = p.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(p.getUUID());
        int zk = countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + "zk");
        int vf = countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + "vf");
        int sd = countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + "sd");
        int g7 = countTag(server, GarrisonManager.GARRISON_TAG);
        int zkV = countTag(server, VEH_TAG_PREFIX + "zk");
        int vfV = countTag(server, VEH_TAG_PREFIX + "vf");
        int sdV = countTag(server, VEH_TAG_PREFIX + "sd");
        int g7V = countTag(server, VEH_TAG_PREFIX + "garrison7");
        int mySquad = fac == null ? 0 : countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + fac.toLowerCase())
                + countTag(server, INFANTRY_TAG_PREFIX + fac);
        String curOrder = fac == null ? "—" : ORDERS.getOrDefault(fac.toLowerCase(), new ActiveOrder()).type.name();
        String fname = fac == null ? "Без фракции" : fdata.displayName(fac);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                new SyncCommandPacket(openScreen, fac == null ? "" : fac, fname, curOrder, mySquad,
                        zk, vf, sd, g7, zkV, vfV, sdV, g7V));
    }

    public static void handleAction(ServerPlayer p, String action) {
        switch (action) {
            case "ARMS_APC" -> { CombinedArmsManager.request(p, "apc"); return; }
            case "ARMS_TANK" -> { CombinedArmsManager.request(p, "tank"); return; }
            case "ARMS_AIR" -> { CombinedArmsManager.request(p, "air"); return; }
        }
        MinecraftServer server = p.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(p.getUUID());
        if (fac == null) {
            p.sendSystemMessage(Component.literal("§cСначала выберите фракцию через КП (Штабной терминал)."));
            return;
        }
        String key = fac.toLowerCase();
        ActiveOrder ord = ORDERS.computeIfAbsent(key, k -> new ActiveOrder());
        ord.ownerPlayer = p.getUUID();
        ord.dimension = p.serverLevel().dimension();

        switch (action) {
            case "FOLLOW" -> {
                ord.type = OrderType.FOLLOW;
                ord.targetEntity = null;
                p.sendSystemMessage(Component.literal("§a[ПРИКАЗ] Отряд: §fСЛЕДОВАТЬ ЗА МНОЙ"));
            }
            case "HOLD" -> {
                ord.type = OrderType.HOLD;
                ord.targetPos = p.blockPosition().immutable();
                ord.targetEntity = null;
                p.sendSystemMessage(Component.literal("§e[ПРИКАЗ] Отряд: §fДЕРЖАТЬ ПОЗИЦИЮ (" + ord.targetPos.toShortString() + ")"));
            }
            case "MOVE" -> {
                HitResult hit = p.pick(120.0, 0.0f, false);
                ord.type = OrderType.MOVE;
                ord.targetPos = hit instanceof BlockHitResult bhr ? bhr.getBlockPos().above() : p.blockPosition();
                ord.targetEntity = null;
                p.sendSystemMessage(Component.literal("§b[ПРИКАЗ] Отряд: §fВЫДВИНУТЬСЯ В " + ord.targetPos.toShortString()));
            }
            case "ATTACK" -> {
                Entity aimed = raycastEntity(p, 96.0);
                if (aimed instanceof LivingEntity le) {
                    ord.type = OrderType.ATTACK;
                    ord.targetEntity = le.getUUID();
                    p.sendSystemMessage(Component.literal("§c[ПРИКАЗ] Отряд: §fАТАКОВАТЬ ЦЕЛЬ (" + le.getName().getString() + ")"));
                } else {
                    p.sendSystemMessage(Component.literal("§eНаведите прицел на врага и нажмите «АТАКОВАТЬ»."));
                }
            }
            case "AIRBORNE" -> {
                HitResult hit = p.pick(120.0, 0.0f, false);
                BlockPos target = hit instanceof BlockHitResult bhr ? bhr.getBlockPos().above() : p.blockPosition();
                AirborneDropManager.requestDrop(p, target);
            }
            case "TAG_VEH" -> {
                Entity target = p.getVehicle() != null ? p.getVehicle() : raycastEntity(p, 64.0);
                if (target != null && !target.getTags().contains(CombinedArmsManager.UNIT_TAG)) {
                    tagVehicle(server, target, fac, target.getType().getDescription().getString());
                    p.sendSystemMessage(Component.literal("§a[IFF] Техника помечена: §f[" + factionTag(fac) + "] "
                            + target.getType().getDescription().getString()));
                } else {
                    p.sendSystemMessage(Component.literal("§eСядьте в технику или наведите на неё прицел (до 64м)."));
                }
            }
            case "HIRE" -> HqBuildingsManager.tryHireGuard(p);
        }
        applyOrderNow(server, key, ord);
        sendState(p, false);
    }

    static MapOrdersPacket.Group mapGroup(ServerLevel level, String faction) {
        Vec3 positions = Vec3.ZERO;
        int count = 0;
        for (Entity e : level.getAllEntities()) {
            if (e instanceof Mob mob && mob.isAlive() && canCommand(mob, faction)) {
                count++;
                positions = positions.add(mob.position());
            }
        }
        if (count == 0) return null;
        ActiveOrder order = ORDERS.get(faction);
        BlockPos target = order != null && level.dimension().equals(order.dimension)
                && (order.type == OrderType.MOVE || order.type == OrderType.ATTACK_MOVE || order.type == OrderType.HOLD)
                ? order.targetPos : null;
        return new MapOrdersPacket.Group(MapOrdersPacket.INFANTRY, Kind.INF, BlockPos.containing(positions.scale(1.0 / count)), count, target);
    }

    static boolean issueMapOrder(ServerPlayer player, String faction, BlockPos target, MapOrdersPacket.Action action) {
        if (mapGroup(player.serverLevel(), faction) == null) return false;
        ActiveOrder order = new ActiveOrder();
        order.ownerPlayer = player.getUUID();
        order.targetPos = target;
        order.dimension = player.serverLevel().dimension();
        order.type = switch (action) {
            case MOVE -> OrderType.MOVE;
            case ATTACK_MOVE -> OrderType.ATTACK_MOVE;
            case HOLD -> OrderType.HOLD;
            case SNAPSHOT -> throw new IllegalArgumentException("A snapshot is not an order");
        };
        ORDERS.put(faction, order);
        applyOrderNow(player.getServer(), faction, order);
        return true;
    }

    private static Entity raycastEntity(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        AABB box = p.getBoundingBox().expandTowards(look.scale(range)).inflate(2.0);
        EntityHitResult res = ProjectileUtil.getEntityHitResult(p, eye, end, box,
                e -> !e.isSpectator() && e.isPickable() && e != p, range * range);
        return res == null ? null : res.getEntity();
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (++tickCounter < 20) return;
        tickCounter = 0;
        if (ORDERS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (ServerLevel lvl : server.getAllLevels()) {
            for (Entity e : lvl.getAllEntities()) {
                if (!(e instanceof Mob mob) || !mob.isAlive()) continue;
                for (var entry : ORDERS.entrySet()) {
                    if (!canCommand(mob, entry.getKey())) continue;
                    applyOrderToMob(server, lvl, mob, entry.getValue());
                    break;
                }
            }
        }
    }

    private static void applyOrderNow(MinecraftServer server, String fac, ActiveOrder ord) {
        for (ServerLevel lvl : server.getAllLevels()) {
            for (Entity e : lvl.getAllEntities()) {
                if (!(e instanceof Mob mob) || !mob.isAlive() || !canCommand(mob, fac)) continue;
                applyOrderToMob(server, lvl, mob, ord);
            }
        }
    }

    private static boolean canCommand(Mob mob, String faction) {
        return mob.getTags().contains(HqBuildingsManager.GUARD_TAG_PREFIX + faction)
                || mob.getTags().contains(INFANTRY_TAG_PREFIX + faction);
    }

    private static void applyOrderToMob(MinecraftServer server, ServerLevel lvl, Mob mob, ActiveOrder ord) {
        if (ord.dimension != null && !ord.dimension.equals(lvl.dimension())) return;
        switch (ord.type) {
            case FOLLOW -> {
                ServerPlayer owner = ord.ownerPlayer == null ? null : server.getPlayerList().getPlayer(ord.ownerPlayer);
                if (owner != null && owner.level() == lvl) {
                    double dSq = mob.distanceToSqr(owner);
                    if (dSq > 25.0 && dSq < 120.0 * 120.0) {
                        mob.getNavigation().moveTo(owner, 1.25);
                    }
                }
            }
            case MOVE, ATTACK_MOVE, HOLD -> {
                if (ord.type == OrderType.ATTACK_MOVE && mob.getTarget() != null && mob.getTarget().isAlive()
                        && mob.distanceToSqr(mob.getTarget()) < 24 * 24) return;
                if (ord.targetPos != null && mob.blockPosition().distSqr(ord.targetPos) > 16.0) {
                    mob.getNavigation().moveTo(ord.targetPos.getX() + 0.5, ord.targetPos.getY(), ord.targetPos.getZ() + 0.5, 1.2);
                } else if (ord.type == OrderType.HOLD && mob.getTarget() == null) {
                    mob.getNavigation().stop();
                }
            }
            case ATTACK -> {
                if (ord.targetEntity != null) {
                    Entity tgt = lvl.getEntity(ord.targetEntity);
                    if (tgt instanceof LivingEntity le && le.isAlive() && !mob.isAlliedTo(le)) {
                        mob.setTarget(le);
                        mob.getNavigation().moveTo(le, 1.3);
                    }
                }
            }
        }
    }

    private static int countTag(MinecraftServer server, String tag) {
        int n = 0;
        for (ServerLevel lvl : server.getAllLevels()) {
            for (Entity e : lvl.getAllEntities()) {
                if (e.isAlive() && e.getTags().contains(tag)) n++;
            }
        }
        return n;
    }
}
