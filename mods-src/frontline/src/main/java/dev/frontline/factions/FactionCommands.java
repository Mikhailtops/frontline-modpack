package dev.frontline.factions;

import dev.frontline.zones.UnitMarkerSync;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.frontline.zones.ControlPointManager;
import dev.frontline.squads.SquadCommandManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraftforge.event.RegisterCommandsEvent;

public final class FactionCommands {
    private FactionCommands() {}

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("fl")
                .then(Commands.literal("faction")
                        .then(Commands.literal("list").executes(ctx -> list(ctx.getSource())))
                        .then(Commands.literal("join")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> join(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                        .then(Commands.literal("leave").executes(ctx -> leave(ctx.getSource())))
                        .then(Commands.literal("sethq")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .executes(ctx -> setHq(ctx.getSource(), StringArgumentType.getString(ctx, "id"), 48))
                                        .then(Commands.argument("radius", IntegerArgumentType.integer(8, 256))
                                                .executes(ctx -> setHq(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        IntegerArgumentType.getInteger(ctx, "radius"))))))
                        .then(Commands.literal("rename")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .then(Commands.argument("name", StringArgumentType.greedyString())
                                                .executes(ctx -> rename(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        StringArgumentType.getString(ctx, "name"))))))
                        .then(Commands.literal("treasury")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.literal("add")
                                        .then(Commands.argument("id", StringArgumentType.word())
                                                .then(Commands.argument("amount", IntegerArgumentType.integer())
                                                        .executes(ctx -> addTreasury(ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "id"),
                                                                IntegerArgumentType.getInteger(ctx, "amount")))))))
                        .then(Commands.literal("diplomacy")
                                .requires(s -> s.hasPermission(2))
                                .then(Commands.argument("a", StringArgumentType.word())
                                        .then(Commands.argument("b", StringArgumentType.word())
                                                .then(Commands.argument("relation", StringArgumentType.word())
                                                        .executes(ctx -> diplomacy(ctx.getSource(),
                                                                StringArgumentType.getString(ctx, "a"),
                                                                StringArgumentType.getString(ctx, "b"),
                                                                StringArgumentType.getString(ctx, "relation")))))))));
    }

    private static int list(CommandSourceStack src) {
        FactionData data = FactionData.get(src.getServer());
        src.sendSuccess(() -> Component.literal("§6=== Фракции Frontline ==="), false);
        for (FactionData.FactionState st : data.allStates().values()) {
            String hq = st.hqCenter == null ? "не задан" : (st.hqCenter.getX() + "," + st.hqCenter.getY() + "," + st.hqCenter.getZ() + " r=" + st.hqRadius);
            src.sendSuccess(() -> Component.literal("§e" + st.id + "§r (" + data.displayName(st.id) + ") | Казна: §a"
                    + st.treasury + "§r | Очки: §b" + st.controlPoints + "§r | Участников: " + st.members.size() + " | Штаб: " + hq), false);
        }
        return 1;
    }

    private static int join(CommandSourceStack src, String id) {
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.literal("Только для игрока."));
            return 0;
        }
        FactionData data = FactionData.get(src.getServer());
        if (!data.join(player.getUUID(), id)) {
            src.sendFailure(Component.literal("Неизвестная фракция: " + id));
            return 0;
        }
        SquadCommandManager.assignPlayerTeam(src.getServer(), player, data.factionOf(player.getUUID()));
        UnitMarkerSync.membershipChanged(player);
        src.sendSuccess(() -> Component.literal("§aВы вступили во фракцию: " + data.displayName(id)), false);
        return 1;
    }

    private static int leave(CommandSourceStack src) {
        if (!(src.getEntity() instanceof ServerPlayer player)) return 0;
        boolean ok = FactionData.get(src.getServer()).leave(player.getUUID());
        if (ok) {
            if (player.getTeam() != null && player.getTeam().getName().startsWith("fl_")) {
                src.getServer().getScoreboard().removePlayerFromTeam(player.getScoreboardName());
            }
            UnitMarkerSync.membershipChanged(player);
        }
        src.sendSuccess(() -> Component.literal(ok ? "Вы покинули фракцию." : "Вы не состоите во фракции."), false);
        return ok ? 1 : 0;
    }

    private static int setHq(CommandSourceStack src, String id, int radius) {
        FactionData data = FactionData.get(src.getServer());
        if (data.state(id) == null) {
            src.sendFailure(Component.literal("Неизвестная фракция: " + id));
            return 0;
        }
        var pos = net.minecraft.core.BlockPos.containing(src.getPosition());
        data.setHq(id, src.getLevel().dimension().location(), pos, radius);
        ControlPointManager.syncAll(src.getServer());
        src.sendSuccess(() -> Component.literal("§aШтаб " + data.displayName(id) + " установлен на "
                + pos.toShortString() + " (защита от взрывов r=" + radius + ")."), true);
        return 1;
    }

    private static int rename(CommandSourceStack src, String id, String name) {
        FactionData data = FactionData.get(src.getServer());
        if (data.state(id) == null) {
            src.sendFailure(Component.literal("Неизвестная фракция: " + id));
            return 0;
        }
        data.rename(id, name);
        src.sendSuccess(() -> Component.literal("§aФракция " + id + " переименована в: " + name), true);
        return 1;
    }

    private static int addTreasury(CommandSourceStack src, String id, int amount) {
        FactionData data = FactionData.get(src.getServer());
        if (data.state(id) == null) {
            src.sendFailure(Component.literal("Неизвестная фракция: " + id));
            return 0;
        }
        data.addTreasury(id, amount);
        src.sendSuccess(() -> Component.literal("§aКазна " + data.displayName(id) + ": " + data.state(id).treasury), true);
        return 1;
    }

    private static int diplomacy(CommandSourceStack src, String a, String b, String rel) {
        FactionData data = FactionData.get(src.getServer());
        if (data.state(a) == null || data.state(b) == null || a.equalsIgnoreCase(b)) {
            src.sendFailure(Component.literal("Укажите две разные существующие фракции."));
            return 0;
        }
        try {
            FactionData.Relation r = FactionData.Relation.valueOf(rel.toUpperCase());
            var rules = FactionConfig.get().diplomacy;
            if ((r == FactionData.Relation.TRUCE && !rules.allowTruces)
                    || (r == FactionData.Relation.ALLY && !rules.allowTemporaryAlliances)) {
                src.sendFailure(Component.literal("Этот вид соглашения отключён в настройках фракций."));
                return 0;
            }
            data.setRelation(a, b, r);
            for (var level : src.getServer().getAllLevels()) {
                for (var entity : level.getAllEntities()) {
                    if (entity instanceof Mob mob && FactionProtection.blocksCombat(mob, mob.getTarget(), false)) {
                        mob.setTarget(null);
                    }
                }
            }
            src.sendSuccess(() -> Component.literal("§aОтношения " + a + " ↔ " + b + " = " + r.name()), true);
            return 1;
        } catch (IllegalArgumentException e) {
            src.sendFailure(Component.literal("Ожидалось: war | truce | ally"));
            return 0;
        }
    }
}
