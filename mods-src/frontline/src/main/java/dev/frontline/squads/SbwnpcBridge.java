package dev.frontline.squads;

import dev.frontline.net.MapOrdersPacket.Action;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.ForgeEventFactory;

/** Calls the pinned sbwnpc beta API without making it a classloading dependency. */
final class SbwnpcBridge {
    private static final String PACKAGE = "com.sbwnpc.squad.";

    private final Object squads;
    private final Object vehicles;
    private final Object claims;
    private final EntityType<?> npcType;
    private final Method manager;
    private final Method createSquad;
    private final Method deleteSquad;
    private final Method issueOrderAt;
    private final Method getSquad;
    private final Method squadId;
    private final Method squadOwner;
    private final Method squadObjective;
    private final Method squadObjectiveDimension;
    private final Method setFaction;
    private final Method setNpcClass;
    private final Method setRank;
    private final Method setAssignedVehicle;
    private final Method modelOf;
    private final Method fuelAndArm;
    private final Method seatOf;
    private final Method seatCount;
    private final Method changeSeat;
    private final Method claimDriver;
    private final Method claimGunner;
    private final Method releaseClaim;
    private final Constructor<?> area;
    private final Constructor<?> issuedCommand;
    private final Object attack;
    private final Object move;
    private final Object defend;
    private final Object tacticalAttack;
    private final Object tacticalMove;
    private final Object tacticalDefend;
    private final Object playerCommand;
    private final Object autonomousCommand;
    private final Object regular;
    private final Object tankCrew;
    private final Object helicopterPilot;
    private final Object helicopterGunner;
    private final Object rifleman;

    SbwnpcBridge() throws ReflectiveOperationException {
        Class<?> faction = type("npc.SquadFaction");
        Class<?> npcClass = type("npc.NpcClass");
        Class<?> rank = type("npc.NpcRank");
        Class<?> npc = type("entity.NpcEntity");
        Class<?> squadManager = type("squad.SquadManager");
        Class<?> order = type("squad.SquadOrder");
        Class<?> tacticalOrder = type("ai.coordination.TacticalOrder");
        Class<?> goal = type("ai.coordination.ObjectiveKey");
        Class<?> command = type("ai.tactics.IssuedCommand");
        Class<?> source = type("ai.tactics.CommandSource");
        Class<?> vehicleApi = type("integration.sbw.SbwVehicles");
        Class<?> claimApi = type("entity.ai.VehicleTransportClaims");
        Class<?> entityApi = type("init.ModEntities");

        squads = squadManager.getField("Companion").get(null);
        vehicles = vehicleApi.getField("INSTANCE").get(null);
        claims = claimApi.getField("INSTANCE").get(null);
        npcType = (EntityType<?>) ((Supplier<?>) entityApi.getMethod("getNPC")
                .invoke(entityApi.getField("INSTANCE").get(null))).get();
        manager = squads.getClass().getMethod("get", ServerLevel.class);
        createSquad = squadManager.getMethod("create", ServerLevel.class, UUID.class, faction, List.class, List.class, rank);
        deleteSquad = squadManager.getMethod("deleteSquad", ServerLevel.class, UUID.class);
        issueOrderAt = squadManager.getMethod("issueOrderAt", ServerLevel.class, UUID.class, order, BlockPos.class, command);
        var squad = type("squad.Squad");
        getSquad = squadManager.getMethod("get", UUID.class);
        squadId = squad.getMethod("getId");
        squadOwner = squad.getMethod("getOwner");
        squadObjective = squad.getMethod("getObjective");
        squadObjectiveDimension = squad.getMethod("getObjectiveDimension");
        setFaction = npc.getMethod("setSpawnFaction", faction);
        setNpcClass = npc.getMethod("setNpcClass", npcClass);
        setRank = npc.getMethod("setNpcRank", rank);
        setAssignedVehicle = npc.getMethod("setAssignedVehicleId", UUID.class);
        modelOf = vehicleApi.getMethod("modelOf", Entity.class);
        fuelAndArm = vehicleApi.getMethod("fuelAndArm", Entity.class, type("domain.port.VehicleModel"));
        seatOf = vehicleApi.getMethod("seatOf", Entity.class, Entity.class);
        seatCount = vehicleApi.getMethod("seatCount", Entity.class);
        changeSeat = vehicleApi.getMethod("changeSeat", Entity.class, Entity.class, int.class);
        claimDriver = claimApi.getMethod("claimDriver", UUID.class, UUID.class);
        claimGunner = claimApi.getMethod("claimCombatGunner", UUID.class, UUID.class);
        releaseClaim = claimApi.getMethod("release", UUID.class);
        area = type("ai.coordination.ObjectiveKey$Area").getConstructor(String.class, int.class, int.class, int.class);
        issuedCommand = command.getConstructor(UUID.class, UUID.class, tacticalOrder, goal, source);
        attack = order.getField("ATTACK").get(null);
        move = order.getField("MOVE").get(null);
        defend = order.getField("DEFEND").get(null);
        tacticalAttack = tacticalOrder.getField("ATTACK").get(null);
        tacticalMove = tacticalOrder.getField("MOVE").get(null);
        tacticalDefend = tacticalOrder.getField("DEFEND").get(null);
        playerCommand = source.getField("PLAYER").get(null);
        autonomousCommand = source.getField("AUTONOMOUS").get(null);
        regular = rank.getField("REGULAR").get(null);
        tankCrew = npcClass.getField("TANK_CREW").get(null);
        helicopterPilot = npcClass.getField("HELICOPTER_PILOT").get(null);
        helicopterGunner = npcClass.getField("HELICOPTER_GUNNER").get(null);
        rifleman = npcClass.getField("RIFLEMAN").get(null);
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(PACKAGE + name);
    }

    void prepareVehicle(Entity vehicle) throws ReflectiveOperationException {
        Object model = modelOf.invoke(vehicles, vehicle);
        if (model == null) throw new IllegalStateException("sbwnpc does not have a vehicle model for " + vehicle.getType());
        fuelAndArm.invoke(vehicles, vehicle, model);
    }

    int seats(Entity vehicle) throws ReflectiveOperationException {
        return (int) seatCount.invoke(vehicles, vehicle);
    }

    Mob createCrew(ServerLevel level, Entity vehicle, Object faction, boolean air, boolean driver, boolean turret)
            throws ReflectiveOperationException {
        if (!(npcType.create(level) instanceof Mob crew)) throw new IllegalStateException("sbwnpc NPC factory returned no crew");
        Vec3 pos = vehicle.position();
        crew.moveTo(pos.x, pos.y + 0.4, pos.z, vehicle.getYRot(), 0);
        setFaction.invoke(crew, faction);
        Object role = tankCrew;
        if (air) role = driver ? helicopterPilot : (turret ? helicopterGunner : rifleman);
        setNpcClass.invoke(crew, role);
        setRank.invoke(crew, regular);
        ForgeEventFactory.onFinalizeSpawn(crew, level, level.getCurrentDifficultyAt(crew.blockPosition()),
                MobSpawnType.MOB_SUMMONED, null, null);
        setAssignedVehicle.invoke(crew, vehicle.getUUID());
        crew.setPersistenceRequired();
        return crew;
    }

    void mount(Mob crew, Entity vehicle, int seat) throws ReflectiveOperationException {
        if (!crew.startRiding(vehicle, true)) throw new IllegalStateException("sbwnpc crew could not board");
        if ((int) seatOf.invoke(vehicles, vehicle, crew) != seat) changeSeat.invoke(vehicles, vehicle, crew, seat);
        if ((int) seatOf.invoke(vehicles, vehicle, crew) != seat) throw new IllegalStateException("sbwnpc crew seat is unavailable");
        claim(crew, vehicle, seat);
    }

    void claim(Entity crew, Entity vehicle, int seat) throws ReflectiveOperationException {
        Method method = seat == 0 ? claimDriver : claimGunner;
        if (!Boolean.TRUE.equals(method.invoke(claims, vehicle.getUUID(), crew.getUUID()))) {
            throw new IllegalStateException("sbwnpc crew station was already claimed");
        }
    }

    int seat(Entity vehicle, Entity crew) throws ReflectiveOperationException {
        return (int) seatOf.invoke(vehicles, vehicle, crew);
    }

    void release(Entity crew) throws ReflectiveOperationException {
        releaseClaim.invoke(claims, crew.getUUID());
    }

    UUID create(ServerLevel level, UUID owner, Object faction, List<UUID> crew) throws ReflectiveOperationException {
        Object squad = createSquad.invoke(manager.invoke(squads, level), level, owner, faction, crew, null, regular);
        return (UUID) squadId.invoke(squad);
    }

    void attackMove(ServerLevel level, UUID squad, UUID owner, BlockPos target, boolean air, boolean autonomous)
            throws ReflectiveOperationException {
        issue(level, squad, owner, target, air ? attack : move, tacticalAttack, autonomous);
    }

    record OwnedSquad(BlockPos target) {}

    OwnedSquad readOwned(ServerLevel level, UUID squad, UUID player) throws ReflectiveOperationException {
        Object nativeSquad = getSquad.invoke(manager.invoke(squads, level), squad);
        if (nativeSquad == null || !player.equals(squadOwner.invoke(nativeSquad))) return null;
        Object dimension = squadObjectiveDimension.invoke(nativeSquad);
        return new OwnedSquad(level.dimension().equals(dimension) ? (BlockPos) squadObjective.invoke(nativeSquad) : null);
    }

    void mapOrder(ServerLevel level, UUID squad, UUID owner, BlockPos target, boolean air, Action action)
            throws ReflectiveOperationException {
        switch (action) {
            case MOVE -> issue(level, squad, owner, target, move, tacticalMove, false);
            case ATTACK_MOVE -> attackMove(level, squad, owner, target, air, false);
            // Tank and APC rosters use MOVE to reach the defensive waypoint, then hold it.
            case HOLD -> issue(level, squad, owner, target, air ? defend : move, tacticalDefend, false);
            case SNAPSHOT -> throw new IllegalArgumentException("A snapshot is not an order");
        }
    }

    private void issue(ServerLevel level, UUID squad, UUID owner, BlockPos target,
                       Object order, Object tactical, boolean autonomous) throws ReflectiveOperationException {
        Object goal = area.newInstance(level.dimension().location().toString(), target.getX(), target.getY(), target.getZ());
        Object command = issuedCommand.newInstance(UUID.randomUUID(), owner, tactical, goal,
                autonomous ? autonomousCommand : playerCommand);
        // The native ground roster accepts MOVE. Target acquisition and weapons are independent of that order.
        issueOrderAt.invoke(manager.invoke(squads, level), level, squad, order, target, command);
    }

    void delete(ServerLevel level, UUID squad) throws ReflectiveOperationException {
        deleteSquad.invoke(manager.invoke(squads, level), level, squad);
    }
}
