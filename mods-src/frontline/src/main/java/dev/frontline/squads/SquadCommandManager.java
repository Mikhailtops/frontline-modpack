package dev.frontline.squads;

import dev.frontline.factions.FactionData;
import dev.frontline.garrison.GarrisonManager;
import dev.frontline.hq.HqBuildingsManager;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncCommandPacket;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.network.PacketDistributor;

public final class SquadCommandManager {
    public enum OrderType { HOLD, FOLLOW, MOVE, ATTACK }

    private static final class ActiveOrder {
        OrderType type = OrderType.HOLD;
        UUID ownerPlayer;
        BlockPos targetPos;
        UUID targetEntity;
    }

    private static final Map<String, ActiveOrder> ORDERS = new HashMap<>();
    private static int tickCounter = 0;

    private SquadCommandManager() {}

    public static void started(ServerStartedEvent event) {
        ensureTeams(event.getServer());
    }

    public static void loggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            String fac = FactionData.get(sp.getServer()).factionOf(sp.getUUID());
            if (fac != null) assignPlayerTeam(sp.getServer(), sp, fac);
        }
    }

    public static void ensureTeams(MinecraftServer server) {
        Scoreboard sb = server.getScoreboard();
        ensureTeam(sb, "fl_zk", "[ЗК] ", ChatFormatting.BLUE);
        ensureTeam(sb, "fl_vf", "[ВФ] ", ChatFormatting.RED);
        ensureTeam(sb, "fl_sd", "[СД] ", ChatFormatting.GREEN);
        ensureTeam(sb, "fl_garrison7", "[Г-7] ", ChatFormatting.GOLD);
    }

    private static void ensureTeam(Scoreboard sb, String name, String prefix, ChatFormatting color) {
        PlayerTeam team = sb.getPlayerTeam(name);
        if (team == null) team = sb.addPlayerTeam(name);
        team.setPlayerPrefix(Component.literal(prefix).withStyle(color));
        team.setColor(color);
        team.setAllowFriendlyFire(false);
    }

    public static void assignEntityTeam(MinecraftServer server, Entity entity, String factionId) {
        if (server == null || entity == null || factionId == null || factionId.isBlank()) return;
        ensureTeams(server);
        String teamName = "fl_" + factionId.toLowerCase();
        Scoreboard sb = server.getScoreboard();
        PlayerTeam team = sb.getPlayerTeam(teamName);
        if (team != null) {
            sb.addPlayerToTeam(entity.getStringUUID(), team);
        }
    }

    public static void assignPlayerTeam(MinecraftServer server, ServerPlayer player, String factionId) {
        if (server == null || player == null || factionId == null || factionId.isBlank()) return;
        ensureTeams(server);
        Scoreboard sb = server.getScoreboard();
        PlayerTeam team = sb.getPlayerTeam("fl_" + factionId.toLowerCase());
        if (team != null) {
            sb.addPlayerToTeam(player.getScoreboardName(), team);
        }
    }

    public static void sendState(ServerPlayer p, boolean openScreen) {
        MinecraftServer server = p.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(p.getUUID());
        int zk = countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + "zk");
        int vf = countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + "vf");
        int sd = countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + "sd");
        int g7 = countTag(server, GarrisonManager.GARRISON_TAG);
        int mySquad = fac == null ? 0 : countTag(server, HqBuildingsManager.GUARD_TAG_PREFIX + fac.toLowerCase());
        String curOrder = fac == null ? "—" : ORDERS.getOrDefault(fac.toLowerCase(), new ActiveOrder()).type.name();
        String fname = fac == null ? "Без фракции" : fdata.displayName(fac);
        ModNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> p),
                new SyncCommandPacket(openScreen, fac == null ? "" : fac, fname, curOrder, mySquad, zk, vf, sd, g7));
    }

    public static void handleAction(ServerPlayer p, String action) {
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
            case "HIRE" -> HqBuildingsManager.tryHireGuard(p);
        }
        applyOrderNow(server, key, ord);
        sendState(p, false);
    }

    private static Entity raycastEntity(ServerPlayer p, double range) {
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getViewVector(1.0f);
        Vec3 end = eye.add(look.scale(range));
        AABB box = p.getBoundingBox().expandTowards(look.scale(range)).inflate(2.0);
        EntityHitResult res = ProjectileUtil.getEntityHitResult(p, eye, end, box, e -> !e.isSpectator() && e.isPickable() && e != p, range * range);
        return res == null ? null : res.getEntity();
    }

    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (++tickCounter < 20) return;
        tickCounter = 0;
        MinecraftServer server = event.getServer();
        for (var e : ORDERS.entrySet()) {
            applyOrderNow(server, e.getKey(), e.getValue());
        }
    }

    private static void applyOrderNow(MinecraftServer server, String fac, ActiveOrder ord) {
        String tag = HqBuildingsManager.GUARD_TAG_PREFIX + fac;
        for (ServerLevel lvl : server.getAllLevels()) {
            for (Entity e : lvl.getAllEntities()) {
                if (!(e instanceof Mob mob) || !mob.isAlive() || !mob.getTags().contains(tag)) continue;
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
                    case MOVE, HOLD -> {
                        if (ord.targetPos != null && mob.blockPosition().distSqr(ord.targetPos) > 16.0) {
                            mob.getNavigation().moveTo(ord.targetPos.getX() + 0.5, ord.targetPos.getY(), ord.targetPos.getZ() + 0.5, 1.2);
                        }
                    }
                    case ATTACK -> {
                        if (ord.targetEntity != null) {
                            Entity tgt = lvl.getEntity(ord.targetEntity);
                            if (tgt instanceof LivingEntity le && le.isAlive()) {
                                mob.setTarget(le);
                                mob.getNavigation().moveTo(le, 1.3);
                            }
                        }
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
