package dev.frontline.tech;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.frontline.factions.FactionData;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class TechManager extends SavedData {
    private static final String NAME = "frontline_tech";

    public record TierCost(int tier, String name, int controlPoints, int treasuryCredits) {}

    public static final TierCost[] TIERS = {
            new TierCost(1, "Базовый", 0, 0),
            new TierCost(2, "Броня и разведка", 15, 2000),
            new TierCost(3, "Ударные системы (РСЗО «Град»)", 35, 5000),
            new TierCost(4, "Превосходство (A-10 / тяжёлая броня)", 60, 10000)
    };

    private final Map<String, Integer> tierByFaction = new HashMap<>();

    public static TechManager get(MinecraftServer server) {
        return server.overworld().getDataStorage()
                .computeIfAbsent(TechManager::loadData, TechManager::new, NAME);
    }

    public static int tierOf(MinecraftServer server, String factionId) {
        if (factionId == null || factionId.isBlank()) return 1;
        return get(server).tierByFaction.getOrDefault(factionId.toLowerCase(), 1);
    }

    public static TierCost nextCost(int currentTier) {
        if (currentTier >= 4) return null;
        return TIERS[Math.max(1, currentTier)];
    }

    public static boolean tryUpgrade(ServerPlayer player) {
        MinecraftServer server = player.getServer();
        FactionData fdata = FactionData.get(server);
        String fac = fdata.factionOf(player.getUUID());
        if (fac == null) {
            player.sendSystemMessage(Component.literal("§cСначала вступите во фракцию: /fl faction join <zk|vf|sd>"));
            return false;
        }
        TechManager tm = get(server);
        int cur = tierOf(server, fac);
        TierCost next = nextCost(cur);
        if (next == null) {
            player.sendSystemMessage(Component.literal("§eУ фракции уже максимальный уровень технологий (Tier 4)."));
            return false;
        }
        FactionData.FactionState st = fdata.state(fac);
        if (!player.isCreative()) {
            if (st.controlPoints < next.controlPoints || st.treasury < next.treasuryCredits) {
                player.sendSystemMessage(Component.literal("§cДля Tier " + next.tier + " (" + next.name + ") нужно: §b"
                        + next.controlPoints + " очк.§c и §a" + next.treasuryCredits + " кр."));
                return false;
            }
            fdata.spendTreasury(fac, next.treasuryCredits);
        }
        tm.tierByFaction.put(fac.toLowerCase(), next.tier);
        tm.setDirty();
        server.getPlayerList().broadcastSystemMessage(
                Component.literal("§b[ТЕХНОЛОГИИ] Фракция «" + fdata.displayName(fac)
                        + "» открыла §eTier " + next.tier + ": " + next.name + "§b!"),
                false);
        return true;
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fltech")
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("upgrade").executes(ctx -> {
                    if (ctx.getSource().getEntity() instanceof ServerPlayer p) return tryUpgrade(p) ? 1 : 0;
                    return 0;
                }))
                .then(Commands.literal("set")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("tier", IntegerArgumentType.integer(1, 4))
                                .executes(ctx -> {
                                    if (!(ctx.getSource().getEntity() instanceof ServerPlayer p)) return 0;
                                    String fac = FactionData.get(ctx.getSource().getServer()).factionOf(p.getUUID());
                                    if (fac == null) return 0;
                                    int t = IntegerArgumentType.getInteger(ctx, "tier");
                                    TechManager tm = get(ctx.getSource().getServer());
                                    tm.tierByFaction.put(fac.toLowerCase(), t);
                                    tm.setDirty();
                                    ctx.getSource().sendSuccess(() -> Component.literal("§aУровень технологий фракции " + fac + ": Tier " + t), true);
                                    return 1;
                                }))));
    }

    private static int status(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer p)) return 0;
        String fac = FactionData.get(src.getServer()).factionOf(p.getUUID());
        if (fac == null) { src.sendFailure(Component.literal("Сначала вступите во фракцию.")); return 0; }
        int t = tierOf(src.getServer(), fac);
        TierCost next = nextCost(t);
        String msg = "§6[Технологии] §rТекущий: §bTier " + t + " (" + TIERS[t - 1].name + ")";
        if (next != null) {
            msg += " §7| Следующий: Tier " + next.tier + " (" + next.controlPoints + " очк., " + next.treasuryCredits + " кр.)";
        }
        String finalMsg = msg;
        src.sendSuccess(() -> Component.literal(finalMsg), false);
        return 1;
    }

    public static TechManager loadData(CompoundTag tag) {
        TechManager tm = new TechManager();
        for (String key : tag.getAllKeys()) {
            tm.tierByFaction.put(key, tag.getInt(key));
        }
        return tm;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        for (var e : tierByFaction.entrySet()) {
            tag.putInt(e.getKey(), e.getValue());
        }
        return tag;
    }
}
