package dev.frontline.client;

import com.mojang.math.Axis;
import dev.frontline.mixin.XaeroMapAccess;
import dev.frontline.net.MapOrdersPacket.Action;
import dev.frontline.net.MapOrdersPacket.Group;
import dev.frontline.net.MapOrdersPacket.Request;
import dev.frontline.net.ModNetwork;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import xaero.map.gui.GuiMap;

final class XaeroMapOrders {
    private static final int PANEL_WIDTH = 254;
    private static final int TOP = 8;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ORDER_Y = TOP + BUTTON_HEIGHT + 4;
    private static final List<Action> ACTIONS = List.of(Action.MOVE, Action.ATTACK_MOVE, Action.HOLD);
    private static GuiMap activeMap;
    private static boolean active;
    private static UUID selected;
    private static Action action = Action.MOVE;
    private static int capturedButton = -1;
    private static long nextUpdate;

    private XaeroMapOrders() {}

    static void register() {
        var bus = MinecraftForge.EVENT_BUS;
        bus.addListener(XaeroMapOrders::render);
        bus.addListener(XaeroMapOrders::pressed);
        bus.addListener(XaeroMapOrders::released);
        bus.addListener(XaeroMapOrders::tick);
    }

    private static boolean available(GuiMap map) {
        var net = Minecraft.getInstance().getConnection();
        return map instanceof XaeroMapAccess && net != null && ModNetwork.MAP_ORDERS.isRemotePresent(net.getConnection());
    }

    private static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var screen = Minecraft.getInstance().screen;
        if (screen != activeMap) {
            activeMap = screen instanceof GuiMap map ? map : null;
            active = false;
            selected = null;
            capturedButton = -1;
            ClientMapOrders.clear();
        }
        if (active && activeMap != null && available(activeMap) && Util.getMillis() >= nextUpdate) refresh();
    }

    private static void refresh() {
        nextUpdate = Util.getMillis() + 1000;
        ModNetwork.MAP_ORDERS.sendToServer(Request.snapshot());
    }

    private static ResourceLocation dimension(GuiMap map) {
        var view = (XaeroMapAccess) map;
        var client = Minecraft.getInstance();
        var rendered = view.frontline$renderedDimension();
        var processor = map.getMapProcessor();
        if (client.level == null || rendered == null || processor == null || processor.getMapWorld() == null
                || !rendered.equals(client.level.dimension()) || !rendered.equals(processor.getMapWorld().getCurrentDimensionId())) return null;
        return rendered.location();
    }

    private static MapProjection projection(GuiMap map) {
        if (dimension(map) == null) return null;
        var view = (XaeroMapAccess) map;
        var window = Minecraft.getInstance().getWindow();
        double scale = view.frontline$scale();
        if (!Double.isFinite(scale) || scale <= 0 || window.getWidth() <= 0 || window.getHeight() <= 0) return null;
        return new MapProjection(view.frontline$cameraX(), view.frontline$cameraZ(), scale, window.getWidth(), window.getHeight(),
                map.width, map.height);
    }

    private static List<Group> groups(GuiMap map) {
        var snapshot = ClientMapOrders.snapshot;
        return snapshot != null && snapshot.dimension().equals(dimension(map)) ? snapshot.groups() : List.of();
    }

    private static int left(GuiMap map) { return (map.width - PANEL_WIDTH) / 2; }

    private static void render(ScreenEvent.Render.Post event) {
        if (!(event.getScreen() instanceof GuiMap map) || !available(map)) return;
        GuiGraphics g = event.getGuiGraphics();
        int left = left(map);
        button(g, left + 72, TOP, 110, active ? "ПРИКАЗЫ · ВКЛ" : "ПРИКАЗЫ", active);
        if (!active) return;

        var projection = projection(map);
        var groups = groups(map);
        var chosen = groups.stream().filter(group -> group.id().equals(selected)).findFirst().orElse(null);
        if (chosen == null) selected = null;
        int team = ClientMapOrders.snapshot == null ? TacUi.ACCENT_BLUE : 0xFF000000 | ClientMapOrders.snapshot.color();
        if (projection != null) {
            if (chosen != null && chosen.target() != null) drawRoute(g, projection, chosen, team);
            for (Group group : groups) drawMarker(g, map, projection, group, team);
        }
        for (int i = 0; i < ACTIONS.size(); i++) {
            var order = ACTIONS.get(i);
            button(g, left + i * 85, ORDER_Y, 84, label(order), action == order);
        }
        g.fill(left, ORDER_Y + 23, left + PANEL_WIDTH, ORDER_Y + 49, 0xF018202C);
        var font = Minecraft.getInstance().font;
        String title = projection == null ? "Открой карту текущего измерения"
                : chosen != null ? name(chosen) + " · " + chosen.size() + " · ПКМ — цель"
                : groups.isEmpty() ? "Нет доступных отрядов поблизости" : "ЛКМ по значку — выбрать отряд";
        g.drawCenteredString(font, title, left + PANEL_WIDTH / 2, ORDER_Y + 31, TacUi.TEXT_MAIN);
        if (ClientMapOrders.feedbackUntil > Util.getMillis()) {
            String feedback = ClientMapOrders.feedback;
            int w = font.width(feedback) + 14;
            int x = (map.width - w) / 2;
            int y = map.height - 43;
            g.fill(x, y - 4, x + w, y + 13, 0xF018202C);
            g.drawCenteredString(font, feedback, map.width / 2, y, ClientMapOrders.accepted ? TacUi.ACCENT_OK : TacUi.ACCENT_WARN);
        }
    }

    private static void button(GuiGraphics g, int x, int y, int width, String text, boolean selected) {
        g.fill(x, y, x + width, y + BUTTON_HEIGHT, selected ? 0xFA28435C : 0xF018202C);
        TacUi.drawBorder(g, x, y, width, BUTTON_HEIGHT, selected ? TacUi.ACCENT_BLUE : TacUi.BORDER_MID);
        g.drawCenteredString(Minecraft.getInstance().font, text, x + width / 2, y + 6, TacUi.TEXT_MAIN);
    }

    private static void drawMarker(GuiGraphics g, GuiMap map, MapProjection p, Group group, int team) {
        int x = (int) Math.round(p.screenX(group.position().getX() + 0.5));
        int y = (int) Math.round(p.screenY(group.position().getZ() + 0.5));
        if (x < 0 || x >= map.width || y < 0 || y >= map.height) return;
        boolean chosen = group.id().equals(selected);
        int size = chosen ? 10 : 8;
        g.fill(x - size, y - size, x + size + 1, y + size + 1, 0xFF131A25);
        TacUi.drawBorder(g, x - size, y - size, size * 2 + 1, size * 2 + 1, chosen ? 0xFFFFFFFF : team);
        g.drawCenteredString(Minecraft.getInstance().font, symbol(group), x, y - 4, team);
    }

    private static void drawRoute(GuiGraphics g, MapProjection p, Group group, int team) {
        double x = p.screenX(group.position().getX() + 0.5), y = p.screenY(group.position().getZ() + 0.5);
        double tx = p.screenX(group.target().getX() + 0.5), ty = p.screenY(group.target().getZ() + 0.5);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.mulPose(Axis.ZP.rotation((float) Math.atan2(ty - y, tx - x)));
        g.fill(0, -1, (int) Math.hypot(tx - x, ty - y), 1, team);
        pose.popPose();
        int cx = (int) Math.round(tx), cy = (int) Math.round(ty);
        g.fill(cx - 4, cy - 1, cx + 5, cy + 1, team);
        g.fill(cx - 1, cy - 4, cx + 1, cy + 5, team);
    }

    private static void pressed(ScreenEvent.MouseButtonPressed.Pre event) {
        if (!(event.getScreen() instanceof GuiMap map) || !available(map)) return;
        double x = event.getMouseX(), y = event.getMouseY();
        int left = left(map);
        int mouse = event.getButton();
        if (mouse == 0 && within(x, y, left + 72, TOP, 110, BUTTON_HEIGHT)) {
            activeMap = map;
            active = !active;
            selected = null;
            ClientMapOrders.clear();
            if (active) { map.closeRightClick(); refresh(); }
        } else if (!active || ((XaeroMapAccess) map).frontline$rightClickMenu() != null) {
            return;
        } else if (within(x, y, left, ORDER_Y, PANEL_WIDTH, BUTTON_HEIGHT)) {
            if (mouse == 0) action = ACTIONS.get(Math.min(2, (int) ((x - left) / 85)));
        } else if (within(x, y, left + 72, TOP, 110, BUTTON_HEIGHT)) {
            // The mode switch is not terrain.
        } else if (within(x, y, left, ORDER_Y + 23, PANEL_WIDTH, 26)) {
            // Toolbar status is not terrain.
        } else if (!orderClick(map, mouse, x, y)) {
            return;
        }
        capturedButton = mouse;
        event.setCanceled(true);
    }

    private static boolean orderClick(GuiMap map, int mouse, double x, double y) {
        MapProjection p = projection(map);
        if (p == null) return false;
        var groups = groups(map);
        if (mouse == 1 && selected != null && groups.stream().anyMatch(group -> group.id().equals(selected))) {
            ModNetwork.MAP_ORDERS.sendToServer(new Request(action, selected, dimension(map), p.blockX(x), p.blockZ(y)));
            return true;
        }
        if (mouse != 0) return false;
        var nearby = new ArrayList<Group>();
        for (Group group : groups) if (distanceSq(group, p, x, y) <= 100) nearby.add(group);
        if (nearby.isEmpty()) return false;
        nearby.sort(Comparator.<Group>comparingDouble(group -> distanceSq(group, p, x, y)).thenComparing(Group::id));
        int current = -1;
        for (int i = 0; i < nearby.size(); i++) if (nearby.get(i).id().equals(selected)) current = i;
        selected = nearby.get((current + 1) % nearby.size()).id();
        return true;
    }

    private static double distanceSq(Group group, MapProjection p, double x, double y) {
        double dx = x - p.screenX(group.position().getX() + 0.5), dy = y - p.screenY(group.position().getZ() + 0.5);
        return dx * dx + dy * dy;
    }

    private static void released(ScreenEvent.MouseButtonReleased.Pre event) {
        if (event.getScreen() == activeMap && event.getButton() == capturedButton) {
            capturedButton = -1;
            event.setCanceled(true);
        }
    }

    private static boolean within(double x, double y, int left, int top, int width, int height) {
        return x >= left && x < left + width && y >= top && y < top + height;
    }

    private static String label(Action order) {
        return switch (order) {
            case MOVE -> "Выдвинуться";
            case ATTACK_MOVE -> "С огнём";
            case HOLD -> "Удерживать";
            case SNAPSHOT -> "";
        };
    }

    private static String name(Group group) {
        return switch (group.kind()) {
            case INF -> "Пехота";
            case APC -> "БМП-отряд";
            case TANK -> "Танковый взвод";
            case AIR -> "Авиазвено";
        };
    }

    private static String symbol(Group group) {
        return switch (group.kind()) {
            case INF -> "П";
            case APC -> "Б";
            case TANK -> "Т";
            case AIR -> "А";
        };
    }
}
