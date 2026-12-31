package dev.frontline.contracts;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.factions.FactionData;
import java.time.LocalDate;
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
import net.minecraftforge.event.server.ServerStartedEvent;

public final class ContractManager extends SavedData {
    private static final String NAME = "frontline_contracts";

    public static final class Active {
        public String contractId;
        public int progress;
        public long acceptedAtTick;
    }

    private final Map<String, Active> activeByFaction = new HashMap<>();
    private final Map<String, Integer> doneToday = new HashMap<>();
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
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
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

    private static int list(CommandSourceStack src) {
        src.sendSuccess(() -> Component.literal("§6=== Военные приказы (контракты) ==="), false);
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
        ContractManager mgr = get(src.getServer());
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
        return tag;
    }
}
