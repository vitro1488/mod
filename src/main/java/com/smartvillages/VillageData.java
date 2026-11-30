package com.smartvillages;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.List;

public class VillageData extends SavedData {
    public static final String NAME = "smartvillages_data";
    public static final int NONE = -9999;
    public final List<Village> villages = new ArrayList<>();

    public static class Village {
        public BlockPos center = BlockPos.ZERO;
        public BlockPos chest;
        public int surfaceY;
        public boolean abandoned, hadVillagers, fenceDone, officeDone, bunkerDone, evac;
        public int fenceIdx, officeIdx, bunkerIdx, zeroChecks;
        public int officeY = NONE, bunkerY = NONE;
        public int houses, houseIdx, houseY = NONE, bunkerD = 15;
        // не сохраняется
        public boolean siege;
        public int armyStart, calm;
        public float threshold;
        public long lastCull, lastBuild;
        public int pop;

        CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putLong("c", center.asLong());
            if (chest != null) t.putLong("ch", chest.asLong());
            t.putInt("sy", surfaceY);
            t.putBoolean("ab", abandoned);
            t.putBoolean("had", hadVillagers);
            t.putBoolean("fd", fenceDone);
            t.putBoolean("od", officeDone);
            t.putBoolean("bd", bunkerDone);
            t.putBoolean("ev", evac);
            t.putInt("fi", fenceIdx);
            t.putInt("oi", officeIdx);
            t.putInt("bi", bunkerIdx);
            t.putInt("oy", officeY);
            t.putInt("by", bunkerY);
            t.putInt("bdp", bunkerD);
            t.putInt("hs", houses);
            t.putInt("hix", houseIdx);
            t.putInt("hy", houseY);
            return t;
        }

        static Village load(CompoundTag t) {
            Village v = new Village();
            v.center = BlockPos.of(t.getLong("c"));
            if (t.contains("ch")) v.chest = BlockPos.of(t.getLong("ch"));
            v.surfaceY = t.getInt("sy");
            v.abandoned = t.getBoolean("ab");
            v.hadVillagers = t.getBoolean("had");
            v.fenceDone = t.getBoolean("fd");
            v.officeDone = t.getBoolean("od");
            v.bunkerDone = t.getBoolean("bd");
            v.evac = t.getBoolean("ev");
            v.fenceIdx = t.getInt("fi");
            v.officeIdx = t.getInt("oi");
            v.bunkerIdx = t.getInt("bi");
            v.officeY = t.getInt("oy");
            v.bunkerY = t.getInt("by");
            v.bunkerD = t.contains("bdp") ? t.getInt("bdp") : 15;
            v.houses = t.getInt("hs");
            v.houseIdx = t.getInt("hix");
            v.houseY = t.contains("hy") ? t.getInt("hy") : NONE;
            return v;
        }
    }

    public static VillageData load(CompoundTag tag, HolderLookup.Provider reg) {
        VillageData d = new VillageData();
        ListTag l = tag.getList("v", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) d.villages.add(Village.load(l.getCompound(i)));
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (Village v : villages) l.add(v.save());
        tag.put("v", l);
        return tag;
    }

    public static VillageData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(VillageData::new, VillageData::load, (DataFixTypes) null), NAME);
    }
}
