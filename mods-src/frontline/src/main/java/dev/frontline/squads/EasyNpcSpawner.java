package dev.frontline.squads;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

public final class EasyNpcSpawner {
    public static final String SQUAD_TAG = "fl_squad";

    private record Api(Object presetType, Object actor, Method resolve, Method decode, Method spawn,
                       Method getEntity, Method setFaction, Method removeStoredNpc, Field persistence, Method home, Method setHome) {}

    private static Api api;
    private static boolean initialized;

    private EasyNpcSpawner() {}

    public static boolean available() {
        ensureInit();
        return api != null;
    }

    private static void ensureInit() {
        if (initialized) return;
        initialized = true;
        if (!ModList.get().isLoaded("easy_npc")) return;
        try {
            String base = "de.markusbordihn.easynpc.";
            Class<?> handler = Class.forName(base + "handler.PresetHandler");
            Class<?> data = Class.forName(base + "data.preset.PresetData");
            Class<?> type = Class.forName(base + "data.preset.PresetType");
            Class<?> actor = Class.forName(base + "security.ActorSecurityContext");
            Class<?> permission = Class.forName(base + "security.CommandPermissionLevel");
            Class<?> npc = Class.forName(base + "entity.easynpc.EasyNPC");
            Class<?> faction = Class.forName(base + "entity.easynpc.data.FactionDataCapable");
            Class<?> navigation = Class.forName(base + "entity.easynpc.data.NavigationDataCapable");
            Class<?> storage = Class.forName(base + "entity.NPCEntityManager");
            api = new Api(type.getField("LOCAL").get(null),
                    actor.getConstructor(ServerPlayer.class, boolean.class, permission, boolean.class)
                            .newInstance(null, false, permission.getField("ALL").get(null), false),
                    handler.getMethod("resolveParentPresets", CompoundTag.class, ResourceLocation.class,
                            type, MinecraftServer.class),
                    data.getMethod("fromCompoundTag", ResourceLocation.class, type, CompoundTag.class),
                    handler.getMethod("importPresetAndGetEntity", ServerLevel.class, data, Vec3.class,
                            UUID.class, actor, ServerPlayer.class),
                    npc.getMethod("getEntity"), faction.getMethod("setFactionName", String.class),
                    storage.getMethod("removeNPC", UUID.class),
                    ObfuscationReflectionHelper.findField(Mob.class, "f_21353_"), navigation.getMethod("getHomePosition"),
                    navigation.getMethod("setHomePosition", BlockPos.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            LogUtils.getLogger().warn("Easy NPC preset spawning unavailable.", e);
        }
    }

    public static BlockPos home(Mob mob) {
        ensureInit();
        if (api == null || !api.home().getDeclaringClass().isInstance(mob)) return null;
        try {
            return (BlockPos) api.home().invoke(mob);
        } catch (ReflectiveOperationException | LinkageError e) {
            return null;
        }
    }

    public static void setHome(Mob mob, BlockPos pos) {
        ensureInit();
        if (api == null || !api.setHome().getDeclaringClass().isInstance(mob)) return;
        try {
            api.setHome().invoke(mob, pos);
        } catch (ReflectiveOperationException e) {
            LogUtils.getLogger().warn("Could not update NPC home", e);
        }
    }

    public static Mob spawn(ServerLevel level, String preset, BlockPos pos, String factionId) {
        return spawn(level, preset, pos, factionId, false);
    }

    public static Mob spawnFieldInfantry(ServerLevel level, BlockPos pos, String factionId) {
        return spawn(level, factionId + "_guard", pos, factionId, true);
    }

    private static Mob spawn(ServerLevel level, String preset, BlockPos pos, String factionId, boolean fieldInfantry) {
        ensureInit();
        if (api == null || preset == null || !preset.matches("[a-z0-9_-]{1,80}") || !level.hasChunkAt(pos)) {
            return null;
        }
        UUID id = UUID.randomUUID();
        try {
            var path = FMLPaths.CONFIGDIR.get().resolve("easy_npc/preset/humanoid").resolve(preset + ".npc.nbt");
            if (!Files.isRegularFile(path) || Files.size(path) > 1024 * 1024) {
                throw new IOException("Missing or oversized preset " + path.getFileName());
            }
            var key = ResourceLocation.fromNamespaceAndPath("easy_npc", "humanoid/" + preset);
            var root = (CompoundTag) api.resolve().invoke(null, NbtIo.readCompressed(path.toFile()), key,
                    api.presetType(), level.getServer());
            if (root == null) throw new IOException("Preset data unavailable");
            if (fieldInfantry) {
                // Retain the guard's loadout and combat goals while giving the tablet control of patrol movement.
                var objectives = root.getCompound("data").getCompound("ObjectiveData")
                        .getList("ObjectiveDataSet", Tag.TAG_COMPOUND);
                objectives.removeIf(goal -> switch (((CompoundTag) goal).getString("Type")) {
                    case "RANDOM_STROLL_AROUND_HOME", "MOVE_BACK_TO_HOME" -> true;
                    default -> false;
                });
            }
            Object parsed = api.decode().invoke(null, key, api.presetType(), root);
            var result = (Optional<?>) api.spawn().invoke(null, level, parsed, Vec3.atBottomCenterOf(pos),
                    id, api.actor(), null);
            if (result.isEmpty() || !(api.getEntity().invoke(result.get()) instanceof Mob mob)) {
                throw new IOException("Easy NPC refused the preset");
            }
            mob.getPersistentData().putString("FactionName", factionId);
            if (api.setFaction().getDeclaringClass().isInstance(mob)) {
                api.setFaction().invoke(mob, factionId);
            }
            api.persistence().setBoolean(mob, false);
            api.removeStoredNpc().invoke(null, id);
            mob.addTag(SQUAD_TAG);
            return mob;
        } catch (Exception e) {
            var partial = level.getEntity(id);
            if (partial != null) partial.discard();
            LogUtils.getLogger().warn("Failed to spawn Easy NPC preset '{}': {}", preset, e.getMessage());
            return null;
        }
    }

    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flsquad")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> {
                    boolean ok = available();
                    ctx.getSource().sendSuccess(() -> Component.literal("Easy NPC integration: " + (ok ? "§aOK" : "§cUNAVAILABLE")), false);
                    return ok ? 1 : 0;
                }))
                .then(Commands.literal("spawn")
                        .then(Commands.argument("preset", StringArgumentType.word())
                                .then(Commands.argument("faction", StringArgumentType.word())
                                        .executes(ctx -> {
                                            CommandSourceStack src = ctx.getSource();
                                            String preset = StringArgumentType.getString(ctx, "preset");
                                            String fac = StringArgumentType.getString(ctx, "faction");
                                            Mob mob = spawn(src.getLevel(), preset, BlockPos.containing(src.getPosition()), fac);
                                            if (mob == null) {
                                                src.sendFailure(Component.literal("Не удалось заспавнить пресет " + preset));
                                                return 0;
                                            }
                                            src.sendSuccess(() -> Component.literal("§aЗаспавнен боец " + preset + " (" + fac + ")"), true);
                                            return 1;
                                        })))));
    }
}
