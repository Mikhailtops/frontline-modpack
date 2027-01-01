package dev.frontline.client;

import dev.frontline.net.SyncUnitMarkersPacket.Marker;
import java.util.Collections;
import java.util.Iterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import xaero.map.WorldMap;
import xaero.map.element.MapElementRenderHandler;
import xaero.map.element.render.ElementReader;
import xaero.map.element.render.ElementRenderInfo;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.element.render.ElementRenderProvider;
import xaero.map.element.render.ElementRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;

final class XaeroUnitMarkers extends ElementRenderer<Marker, XaeroUnitMarkers.Context, XaeroUnitMarkers> {
    private static final int OUTLINE = 0xFF171C24;
    private static MapElementRenderHandler registeredHandler;

    XaeroUnitMarkers() {
        super(new Context(), new Provider(), new Reader());
    }

    static void register() {
        var handler = WorldMap.mapElementRenderHandler;
        if (handler != null && handler != registeredHandler) {
            handler.add(new XaeroUnitMarkers());
            registeredHandler = handler;
        }
    }

    @Override
    public boolean shouldRender(ElementRenderLocation location, boolean shadow) {
        return location == ElementRenderLocation.WORLD_MAP && !shadow;
    }

    @Override
    public boolean shouldBeDimScaled() {
        return false;
    }

    @Override
    public void preRender(ElementRenderInfo info, MultiBufferSource.BufferSource buffers,
                          MultiTextureRenderTypeRendererProvider textures, boolean shadow) {
        context.dimension = info.mapDimension == null ? null : info.mapDimension.location();
    }

    @Override
    public void postRender(ElementRenderInfo info, MultiBufferSource.BufferSource buffers,
                           MultiTextureRenderTypeRendererProvider textures, boolean shadow) {}

    @Override
    public void renderElementShadow(Marker marker, boolean hovered, float scale, double offsetX, double offsetZ,
                                    ElementRenderInfo info, GuiGraphics graphics, MultiBufferSource.BufferSource buffers,
                                    MultiTextureRenderTypeRendererProvider textures) {}

    @Override
    public boolean renderElement(Marker marker, boolean hovered, double depth, float scale, double offsetX, double offsetZ,
                                 ElementRenderInfo info, GuiGraphics graphics, MultiBufferSource.BufferSource buffers,
                                 MultiTextureRenderTypeRendererProvider textures) {
        int color = ClientUnitMarkers.color();
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(offsetX, offsetZ, depth);
            switch (marker.kind()) {
                case INF -> {
                    graphics.fill(-3, -3, 3, 3, OUTLINE);
                    graphics.fill(-2, -2, 2, 2, color);
                }
                case APC -> {
                    graphics.fill(-5, -3, 5, 3, OUTLINE);
                    graphics.fill(-4, -2, 4, 2, color);
                }
                case TANK -> {
                    graphics.fill(-5, -4, 5, 4, OUTLINE);
                    graphics.fill(-3, -3, 3, 3, color);
                    graphics.fill(-1, -6, 1, -1, color);
                }
                case AIR -> {
                    for (int row = 0; row < 5; row++) {
                        graphics.fill(-row - 1, row - 3, row + 2, row - 2, OUTLINE);
                    }
                    for (int row = 0; row < 4; row++) {
                        graphics.fill(-row, row - 2, row + 1, row - 1, color);
                    }
                }
            }
        } finally {
            pose.popPose();
        }
        return true;
    }

    static final class Context {
        ResourceLocation dimension;
        Iterator<Marker> entries = Collections.emptyIterator();
    }

    private static final class Provider extends ElementRenderProvider<Marker, Context> {
        @Override
        public void begin(ElementRenderLocation location, Context context) {
            context.entries = context.dimension == null ? Collections.emptyIterator()
                    : ClientUnitMarkers.inDimension(context.dimension).iterator();
        }

        @Override
        public boolean hasNext(ElementRenderLocation location, Context context) {
            return context.entries.hasNext();
        }

        @Override
        public Marker getNext(ElementRenderLocation location, Context context) {
            return context.entries.next();
        }

        @Override
        public void end(ElementRenderLocation location, Context context) {
            context.entries = Collections.emptyIterator();
        }
    }

    private static final class Reader extends ElementReader<Marker, Context, XaeroUnitMarkers> {
        @Override public boolean isHidden(Marker marker, Context context) { return false; }
        @Override public double getRenderX(Marker marker, Context context, float partialTicks) { return marker.x() + 0.5; }
        @Override public double getRenderZ(Marker marker, Context context, float partialTicks) { return marker.z() + 0.5; }
        @Override public int getRenderBoxLeft(Marker marker, Context context, float scale) { return -6; }
        @Override public int getRenderBoxRight(Marker marker, Context context, float scale) { return 6; }
        @Override public int getRenderBoxTop(Marker marker, Context context, float scale) { return -6; }
        @Override public int getRenderBoxBottom(Marker marker, Context context, float scale) { return 6; }
        @Override public boolean isInteractable(ElementRenderLocation location, Marker marker) { return false; }
        @Override public int getInteractionBoxLeft(Marker marker, Context context, float scale) { return 0; }
        @Override public int getInteractionBoxRight(Marker marker, Context context, float scale) { return 0; }
        @Override public int getInteractionBoxTop(Marker marker, Context context, float scale) { return 0; }
        @Override public int getInteractionBoxBottom(Marker marker, Context context, float scale) { return 0; }
        @Override public int getLeftSideLength(Marker marker, Minecraft client) { return 0; }
        @Override public String getMenuName(Marker marker) { return marker.kind().name(); }
        @Override public String getFilterName(Marker marker) { return getMenuName(marker); }
        @Override public int getMenuTextFillLeftPadding(Marker marker) { return 0; }
        @Override public int getRightClickTitleBackgroundColor(Marker marker) { return 0; }
        @Override public boolean shouldScaleBoxWithOptionalScale() { return false; }
    }
}
