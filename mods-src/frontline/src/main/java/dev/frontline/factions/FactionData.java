package dev.frontline.factions;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

public final class FactionData extends SavedData {
    private static final String NAME = "frontline_factions";

    public enum Relation {
        WAR, TRUCE, ALLY
    }

    public static final class FactionState {
        public final String id;
        public String customName;
        public long treasury;
        public long controlPoints;
        public ResourceLocation hqDimension;
        public BlockPos hqCenter;
        public int hqRadius;
        public final Set<UUID> members = new HashSet<>();

        FactionState(String id, long treasury, int hqRadius) {
            this.id = id;
            this.treasury = treasury;
            this.hqRadius = hqRadius;
        }
    }

    private final Map<String, FactionState> states = new HashMap<>();
    private final Map<UUID, String> playerFaction = new HashMap<>();
    private final Map<String, Relation> relations = new HashMap<>();

    public static FactionData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        FactionData data = overworld.getDataStorage().computeIfAbsent(FactionData::load, FactionData::new, NAME);
        data.ensureDefaults();
        return data;
    }

    private void ensureDefaults() {
        for (FactionConfig.FactionDef def : FactionConfig.all()) {
            states.computeIfAbsent(def.id.toLowerCase(),
                    id -> new FactionState(id, def.startingTreasury, def.hqCoreRadiusBlocks));
        }
    }

    private static String pairKey(String a, String b) {
        String x = a.toLowerCase();
        String y = b.toLowerCase();
        return x.compareTo(y) <= 0 ? x + "|" + y : y + "|" + x;
    }

    public FactionState state(String id) {
        ensureDefaults();
        return id == null ? null : states.get(id.toLowerCase());
    }

    public Map<String, FactionState> allStates() {
        ensureDefaults();
        return states;
    }

    public String displayName(String id) {
        FactionState st = state(id);
        if (st != null && st.customName != null && !st.customName.isBlank()) {
            return st.customName;
        }
        FactionConfig.FactionDef def = FactionConfig.def(id);
        return def != null ? def.displayName : String.valueOf(id);
    }

    public String factionOf(UUID playerId) {
        return playerId == null ? null : playerFaction.get(playerId);
    }

    public Set<String> onlineFactions(MinecraftServer server) {
        Set<String> active = new HashSet<>();
        for (var player : server.getPlayerList().getPlayers()) {
            String faction = factionOf(player.getUUID());
            if (faction != null && !player.isSpectator()) active.add(faction);
        }
        return active;
    }

    public boolean join(UUID playerId, String factionId) {
        FactionState target = state(factionId);
        if (target == null || FactionConfig.isAiOnly(target.id)) return false;
        String prev = playerFaction.put(playerId, target.id);
        if (prev != null && !prev.equals(target.id)) {
            FactionState old = states.get(prev);
            if (old != null) old.members.remove(playerId);
        }
        target.members.add(playerId);
        setDirty();
        return true;
    }

    public boolean leave(UUID playerId) {
        String prev = playerFaction.remove(playerId);
        if (prev == null) return false;
        FactionState old = states.get(prev);
        if (old != null) old.members.remove(playerId);
        setDirty();
        return true;
    }

    public void setHq(String factionId, ResourceLocation dimension, BlockPos center, int radius) {
        FactionState st = state(factionId);
        if (st == null) return;
        st.hqDimension = dimension;
        st.hqCenter = center.immutable();
        st.hqRadius = Math.max(8, radius);
        setDirty();
    }

    public String hqOwnerAt(ResourceLocation dimension, BlockPos pos) {
        if (dimension == null || pos == null) return null;
        for (FactionState st : states.values()) {
            if (st.hqRadius <= 0 || FactionConfig.isAiOnly(st.id)) continue;
            if (st.hqCenter != null && dimension.equals(st.hqDimension)) {
                double dx = pos.getX() - st.hqCenter.getX();
                double dz = pos.getZ() - st.hqCenter.getZ();
                if (dx * dx + dz * dz <= (double) st.hqRadius * st.hqRadius) {
                    return st.id;
                }
            }
        }
        return null;
    }

    public void rename(String factionId, String newName) {
        FactionState st = state(factionId);
        if (st == null) return;
        st.customName = newName;
        setDirty();
    }

    public void addTreasury(String factionId, long delta) {
        FactionState st = state(factionId);
        if (st == null) return;
        st.treasury = Math.max(0L, st.treasury + delta);
        setDirty();
    }

    public boolean spendTreasury(String factionId, long amount) {
        FactionState st = state(factionId);
        if (st == null || amount < 0 || st.treasury < amount) return false;
        st.treasury -= amount;
        setDirty();
        return true;
    }

    public void addControlPoints(String factionId, long delta) {
        FactionState st = state(factionId);
        if (st == null) return;
        st.controlPoints = Math.max(0L, st.controlPoints + delta);
        setDirty();
    }

    public Relation relation(String a, String b) {
        if (a == null || b == null) return Relation.WAR;
        if (a.equalsIgnoreCase(b)) return Relation.ALLY;
        return relations.getOrDefault(pairKey(a, b), Relation.WAR);
    }

    public void setRelation(String a, String b, Relation rel) {
        if (a == null || b == null || a.equalsIgnoreCase(b)) return;
        relations.put(pairKey(a, b), rel);
        setDirty();
    }

    public static FactionData load(CompoundTag tag) {
        FactionData data = new FactionData();
        CompoundTag stTag = tag.getCompound("states");
        for (String key : stTag.getAllKeys()) {
            CompoundTag t = stTag.getCompound(key);
            FactionState st = new FactionState(key, t.getLong("treasury"), t.getInt("hqRadius"));
            if (t.contains("customName")) st.customName = t.getString("customName");
            st.controlPoints = t.getLong("controlPoints");
            if (t.contains("hqDim") && t.contains("hqPos")) {
                st.hqDimension = ResourceLocation.tryParse(t.getString("hqDim"));
                st.hqCenter = BlockPos.of(t.getLong("hqPos"));
            }
            ListTag members = t.getList("members", Tag.TAG_STRING);
            for (Tag m : members) {
                try {
                    UUID id = UUID.fromString(m.getAsString());
                    st.members.add(id);
                    data.playerFaction.put(id, key);
                } catch (IllegalArgumentException ignored) {}
            }
            data.states.put(key, st);
        }
        CompoundTag relTag = tag.getCompound("relations");
        for (String key : relTag.getAllKeys()) {
            try {
                data.relations.put(key, Relation.valueOf(relTag.getString(key)));
            } catch (IllegalArgumentException ignored) {}
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        CompoundTag stTag = new CompoundTag();
        for (FactionState st : states.values()) {
            CompoundTag t = new CompoundTag();
            if (st.customName != null && !st.customName.isBlank()) t.putString("customName", st.customName);
            t.putLong("treasury", st.treasury);
            t.putLong("controlPoints", st.controlPoints);
            t.putInt("hqRadius", st.hqRadius);
            if (st.hqDimension != null && st.hqCenter != null) {
                t.putString("hqDim", st.hqDimension.toString());
                t.putLong("hqPos", st.hqCenter.asLong());
            }
            ListTag members = new ListTag();
            for (UUID u : st.members) {
                members.add(StringTag.valueOf(u.toString()));
            }
            t.put("members", members);
            stTag.put(st.id, t);
        }
        tag.put("states", stTag);
        CompoundTag relTag = new CompoundTag();
        for (var e : relations.entrySet()) {
            relTag.putString(e.getKey(), e.getValue().name());
        }
        tag.put("relations", relTag);
        return tag;
    }
}
