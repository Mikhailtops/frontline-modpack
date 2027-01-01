package dev.frontline.client;

import dev.frontline.net.SyncUnitMarkersPacket;
import dev.frontline.net.SyncUnitMarkersPacket.Marker;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class ClientUnitMarkers {
    private static Map<ResourceLocation, List<Marker>> markers = Map.of();
    private static int rgb;

    private ClientUnitMarkers() {}

    public static void update(SyncUnitMarkersPacket packet) {
        Map<ResourceLocation, List<Marker>> next = new HashMap<>();
        for (Marker marker : packet.markers()) {
            next.computeIfAbsent(marker.dimension(), ignored -> new ArrayList<>()).add(marker);
        }
        next.replaceAll((dim, entries) -> {
            entries.sort(Comparator.comparing(Marker::kind));
            return List.copyOf(entries);
        });
        rgb = packet.rgb();
        markers = Map.copyOf(next);
    }

    public static void clear() {
        markers = Map.of();
    }

    static List<Marker> inDimension(ResourceLocation dimension) {
        return markers.getOrDefault(dimension, List.of());
    }

    static int color() {
        return 0xFF000000 | rgb;
    }
}
