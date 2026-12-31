package dev.frontline.client;

import dev.frontline.net.SyncZonesPacket;
import java.util.List;

public final class ClientZones {
    private static List<SyncZonesPacket.Zone> zones = List.of();
    private static int version = 0;

    private ClientZones() {}

    public static void update(List<SyncZonesPacket.Zone> next) {
        zones = next == null ? List.of() : List.copyOf(next);
        version++;
        ClientBootstrap.invalidateXaeroHashes();
    }

    public static void clear() {
        zones = List.of();
        version++;
    }

    public static List<SyncZonesPacket.Zone> all() {
        return zones;
    }

    public static int version() {
        return version;
    }

    public static SyncZonesPacket.Zone findAtChunk(String dimension, int chunkX, int chunkZ) {
        SyncZonesPacket.Zone best = null;
        for (SyncZonesPacket.Zone z : zones) {
            if (!z.dimension().equals(dimension)) continue;
            int dx = chunkX - z.chunkX();
            int dz = chunkZ - z.chunkZ();
            if (dx * dx + dz * dz <= z.radiusChunks() * z.radiusChunks()) {
                // Prefer HQ / ControlPoint over wide radio coverage ring
                if (best == null || z.kind() < best.kind()) {
                    best = z;
                }
            }
        }
        return best;
    }
}
