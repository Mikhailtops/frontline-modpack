package dev.frontline.events;

import dev.frontline.factions.FactionData;
import dev.frontline.zones.ControlPointManager;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

final class EventSites {
    record Route(BlockPos start, BlockPos end) {}

    private EventSites() {}

    static List<ControlPointManager.PointState> cityPoints(MinecraftServer server, Random random) {
        var points = new ArrayList<ControlPointManager.PointState>();
        var dimension = server.overworld().dimension().location();
        for (var point : ControlPointManager.get(server).allStates().values()) {
            if (point.pos != null && dimension.equals(point.dimension)) points.add(point);
        }
        Collections.shuffle(points, random);
        return points;
    }

    static BlockPos citySite(MinecraftServer server, List<ControlPointManager.PointState> points, Random random) {
        ServerLevel level = server.overworld();
        var players = new ArrayList<ServerPlayer>();
        for (var player : server.getPlayerList().getPlayers()) {
            if (player.level() == level && !player.isSpectator() && player.isAlive()) players.add(player);
        }
        Collections.shuffle(players, random);
        for (var player : players) {
            BlockPos site = nearby(level, player.blockPosition(), 80, 260, 64, 1, random);
            if (site != null) return site;
        }
        for (var point : points) {
            BlockPos site = nearby(level, point.pos, 10, 45, 30, 1, random);
            if (site != null) return site;
        }
        return null;
    }

    static Route convoy(ServerLevel level, List<ControlPointManager.PointState> points, Random random) {
        for (int i = 0; i < points.size(); i++) {
            BlockPos from = points.get(i).pos;
            for (int j = i + 1; j < points.size(); j++) {
                BlockPos to = points.get(j).pos;
                Vec3 direction = new Vec3(to.getX() - from.getX(), 0, to.getZ() - from.getZ());
                if (direction.lengthSqr() < 36 * 36) continue;
                Vec3 axis = direction.normalize();
                for (int attempt = 0; attempt < 10; attempt++) {
                    double progress = 0.3 + random.nextDouble() * 0.4;
                    double shoulder = attempt == 0 ? 0 : random.nextDouble() * 12 - 6;
                    Vec3 between = Vec3.atBottomCenterOf(from).add(direction.scale(progress))
                            .add(-axis.z * shoulder, 0, axis.x * shoulder);
                    BlockPos start = surface(level, (int) Math.floor(between.x), (int) Math.floor(between.z), 2);
                    if (start == null) continue;
                    BlockPos end = start;
                    Vec3 center = Vec3.atBottomCenterOf(start);
                    for (int step = 1; step <= 28; step++) {
                        Vec3 next = center.add(axis.scale(step));
                        BlockPos safe = surface(level, (int) Math.floor(next.x), (int) Math.floor(next.z), 2);
                        if (safe == null || Math.abs(safe.getY() - end.getY()) > 1) break;
                        end = safe;
                    }
                    if (horizontalDistanceSquared(start, end) >= 12 * 12) return new Route(start, end);
                }
            }
        }
        return null;
    }

    static BlockPos nearby(ServerLevel level, BlockPos center, int min, int max, int attempts,
                           int clearance, Random random) {
        for (int i = 0; i < attempts; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double distance = min + random.nextDouble() * (max - min);
            BlockPos pos = surface(level, center.getX() + (int) Math.round(Math.cos(angle) * distance),
                    center.getZ() + (int) Math.round(Math.sin(angle) * distance), clearance);
            if (pos == null) continue;
            double distanceSquared = horizontalDistanceSquared(center, pos);
            if (distanceSquared >= min * min && distanceSquared <= max * max) return pos;
        }
        return null;
    }

    static BlockPos surface(ServerLevel level, int x, int z, int clearance) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        BlockPos pos = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        for (int dx = -clearance; dx <= clearance; dx++) {
            for (int dz = -clearance; dz <= clearance; dz++) {
                BlockPos adjacent = pos.offset(dx, 0, dz);
                if (!level.hasChunkAt(adjacent) || !openGround(level, adjacent)) return null;
            }
        }
        return outsideHq(level, pos, clearance + 12) ? pos : null;
    }

    private static boolean openGround(ServerLevel level, BlockPos pos) {
        if (!level.getWorldBorder().isWithinBounds(pos) || level.isOutsideBuildHeight(pos.above(2))) return false;
        BlockPos floor = pos.below();
        return level.getFluidState(floor).isEmpty()
                && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && level.getBlockState(pos).isAir()
                && level.getBlockState(pos.above()).isAir()
                && level.getBlockState(pos.above(2)).isAir();
    }

    static boolean outsideHq(ServerLevel level, BlockPos pos, int margin) {
        for (var faction : FactionData.get(level.getServer()).allStates().values()) {
            if (faction.hqCenter == null || !level.dimension().location().equals(faction.hqDimension)) continue;
            double radius = Math.max(64, faction.hqRadius) + (double) margin;
            if (horizontalDistanceSquared(pos, faction.hqCenter) <= radius * radius) return false;
        }
        return true;
    }

    private static double horizontalDistanceSquared(BlockPos a, BlockPos b) {
        double dx = (double) a.getX() - b.getX();
        double dz = (double) a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }
}
