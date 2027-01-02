package dev.frontline.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.lwjgl.glfw.GLFW;
import xaero.map.WorldMapSession;
import xaero.map.highlight.AbstractHighlighter;
import xaero.map.highlight.HighlighterRegistry;

public final class ClientBootstrap {
    public static final KeyMapping KEY_MANUAL = new KeyMapping(
            "key.frontline.manual",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F4,
            "key.categories.frontline"
    );

    private static WorldMapSession lastSession;
    private static Object highlighter;
    private static boolean xaeroFailed;
    private static boolean unitMarkersFailed;

    private ClientBootstrap() {}

    public static void openManual() {
        Minecraft.getInstance().setScreen(new ManualScreen());
    }

    public static void init() {
        var modBus = FMLJavaModLoadingContext.get().getModEventBus();
        modBus.addListener(ClientBootstrap::onRegisterKeys);
        FrontlineHudOverlay.load();
        MinecraftForge.EVENT_BUS.addListener(FrontlineHudOverlay::register);
        MinecraftForge.EVENT_BUS.addListener(FrontlineHudOverlay::render);

        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onClientLogout);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onScreenOpening);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onClientTick);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onRegisterClientCommands);
        if (ModList.get().isLoaded("xaeroworldmap")) XaeroMapOrders.register();
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(KEY_MANUAL);
        event.register(FrontlineHudOverlay.KEY);
    }

    private static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("flmanual")
                .executes(ctx -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.execute(() -> mc.setScreen(new ManualScreen()));
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("flkeys")
                .executes(ctx -> {
                    int n = KeybindPreset.apply(Minecraft.getInstance(), true);
                    ctx.getSource().sendSuccess(() -> Component.literal("§a[FRONTLINE] Раскладка v2 применена (" + n + ")."), false);
                    return 1;
                })
                .then(Commands.literal("apply").executes(ctx -> {
                    int n = KeybindPreset.apply(Minecraft.getInstance(), true);
                    ctx.getSource().sendSuccess(() -> Component.literal("§a[FRONTLINE] Раскладка v2 применена (" + n + ")."), false);
                    return 1;
                }))
                .then(Commands.literal("reset").executes(ctx -> {
                    int n = KeybindPreset.resetToDefaults(Minecraft.getInstance(), true);
                    ctx.getSource().sendSuccess(() -> Component.literal("§e[FRONTLINE] Клавиши сброшены к дефолту (" + n + ")."), false);
                    return 1;
                })));
    }

    private static void onScreenOpening(ScreenEvent.Opening event) {
        if (event.getNewScreen() instanceof TitleScreen) {
            event.setNewScreen(new FrontlineTitleScreen());
        }
    }

    private static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientZones.clear();
        ClientUnitMarkers.clear();
        ClientMapOrders.clear();
        ClientTerminal.clear();
        ClientHq.clear();
        ClientCommand.clear();
        FrontlineHudOverlay.state = null;
        lastSession = null;
    }

    static void invalidateXaeroHashes() {
        if (!ModList.get().isLoaded("xaeroworldmap") || xaeroFailed) return;
        try {
            WorldMapSession session = WorldMapSession.getCurrentSession();
            if (session == null || session.getMapProcessor() == null) return;
            var mapWorld = session.getMapProcessor().getMapWorld();
            if (mapWorld == null || mapWorld.getCurrentDimension() == null) return;
            var handler = mapWorld.getCurrentDimension().getHighlightHandler();
            if (handler != null) handler.clearCachedHashes();
        } catch (Throwable ignored) {}
    }

    private static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();

        KeybindPreset.applyOnceIfNeeded(mc);
        FrontlineHudOverlay.tick(mc);

        while (KEY_MANUAL.consumeClick()) {
            if (mc.screen instanceof ManualScreen) {
                mc.setScreen(null);
            } else {
                mc.setScreen(new ManualScreen(mc.screen));
            }
        }

        if (!ModList.get().isLoaded("xaeroworldmap") || xaeroFailed) return;
        try {
            WorldMapSession session = WorldMapSession.getCurrentSession();
            if (session != null && !unitMarkersFailed) {
                try {
                    XaeroUnitMarkers.register();
                } catch (RuntimeException | LinkageError ex) {
                    unitMarkersFailed = true;
                    LogUtils.getLogger().warn("Could not register Frontline unit markers with Xaero's World Map.", ex);
                }
            }
            if (session == null || session == lastSession || session.getMapProcessor() == null) return;
            HighlighterRegistry registry = session.getMapProcessor().getHighlighterRegistry();
            if (registry == null) return;
            if (highlighter == null) highlighter = new XaeroWorldMapZones();
            registerSafely(registry, (AbstractHighlighter) highlighter);
            lastSession = session;
            invalidateXaeroHashes();
        } catch (Throwable ex) {
            xaeroFailed = true;
            LogUtils.getLogger().warn("Could not register Frontline highlighter with Xaero's World Map.", ex);
        }
    }

    @SuppressWarnings("unchecked")
    private static void registerSafely(HighlighterRegistry registry, AbstractHighlighter h)
            throws ReflectiveOperationException {
        if (registry.getHighlighters().contains(h)) return;
        try {
            registry.register(h);
        } catch (UnsupportedOperationException frozen) {
            Field f = HighlighterRegistry.class.getDeclaredField("highlighters");
            f.setAccessible(true);
            List<AbstractHighlighter> current = (List<AbstractHighlighter>) f.get(registry);
            List<AbstractHighlighter> updated = new ArrayList<>(current);
            updated.add(h);
            f.set(registry, Collections.unmodifiableList(updated));
        }
    }
}
