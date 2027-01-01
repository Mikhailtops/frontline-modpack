package dev.frontline.client;

import dev.frontline.net.SyncZonesPacket;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.map.highlight.ChunkHighlighter;

final class XaeroWorldMapZones extends ChunkHighlighter {
    XaeroWorldMapZones() {
        super(true);
    }

    // Verified Xaero World Map 1.39.12 format: 0xBB_GG_RR_AA (R and B swapped!)
    private static int toXaeroColor(int rgb, int alpha) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return ((b & 0xFF) << 24) | ((g & 0xFF) << 16) | ((r & 0xFF) << 8) | (alpha & 0xFF);
    }

    @Override
    public boolean regionHasHighlights(ResourceKey<Level> dimension, int regionX, int regionZ) {
        if (dimension == null) return false;
        String dim = dimension.location().toString();
        int minCx = regionX << 5;
        int minCz = regionZ << 5;
        int maxCx = minCx + 31;
        int maxCz = minCz + 31;
        for (SyncZonesPacket.Zone z : ClientZones.all()) {
            if (!z.dimension().equals(dim)) continue;
            if (z.chunkX() + z.radiusChunks() >= minCx && z.chunkX() - z.radiusChunks() <= maxCx
                    && z.chunkZ() + z.radiusChunks() >= minCz && z.chunkZ() - z.radiusChunks() <= maxCz) {
                return true;
            }
        }
        return false;
    }

    @Override
    public int calculateRegionHash(ResourceKey<Level> dimension, int regionX, int regionZ) {
        if (!regionHasHighlights(dimension, regionX, regionZ)) return 0;
        long hash = 17L * 31L + ClientZones.version();
        for (SyncZonesPacket.Zone z : ClientZones.all()) {
            hash = hash * 31L + z.id().hashCode();
            hash = hash * 31L + z.rgb();
            hash = hash * 31L + z.radiusChunks();
            hash = hash * 31L + z.chunkX();
            hash = hash * 31L + z.chunkZ();
        }
        return (int) (hash ^ (hash >>> 32));
    }

    @Override
    public boolean chunkIsHighlit(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return dimension != null && ClientZones.findAtChunk(dimension.location().toString(), chunkX, chunkZ) != null;
    }

    @Override
    protected int[] getColors(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        if (dimension == null) return null;
        SyncZonesPacket.Zone z = ClientZones.findAtChunk(dimension.location().toString(), chunkX, chunkZ);
        if (z == null) return null;
        int fillAlpha = switch (z.kind()) {
            case SyncZonesPacket.KIND_HQ -> 0x45;
            case SyncZonesPacket.KIND_POINT -> 0x55;
            case SyncZonesPacket.KIND_EVENT -> 0x88;
            default -> 0x1F;
        };
        int borderAlpha = z.kind() == SyncZonesPacket.KIND_RADIO ? 0x40 : 0xB0;
        int fill = toXaeroColor(z.rgb(), fillAlpha);
        int border = toXaeroColor(z.rgb(), borderAlpha);
        return new int[]{fill, border, border, border, border};
    }

    @Override
    public Component getChunkHighlightSubtleTooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        if (dimension == null) return null;
        SyncZonesPacket.Zone z = ClientZones.findAtChunk(dimension.location().toString(), chunkX, chunkZ);
        return z == null ? null : Component.literal(z.label());
    }

    @Override
    public Component getChunkHighlightBluntTooltip(ResourceKey<Level> dimension, int chunkX, int chunkZ) {
        return getChunkHighlightSubtleTooltip(dimension, chunkX, chunkZ);
    }

    @Override
    public void addMinimapBlockHighlightTooltips(List<Component> list, ResourceKey<Level> dimension,
                                                 int blockX, int blockZ, int width) {
        if (dimension == null) return;
        SyncZonesPacket.Zone z = ClientZones.findAtChunk(dimension.location().toString(), blockX >> 4, blockZ >> 4);
        if (z != null) list.add(Component.literal(z.label()));
    }
}
