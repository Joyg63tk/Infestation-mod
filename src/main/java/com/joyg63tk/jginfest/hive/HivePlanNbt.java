package com.joyg63tk.jginfest.hive;

import com.joyg63tk.jginfest.hive.plan.Box;
import com.joyg63tk.jginfest.hive.plan.Door;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.PlannedRoom;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import com.joyg63tk.jginfest.hive.plan.RoomType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Saves hive plans, rooms and tunnels to NBT (in the hive core and in world generation pieces). */
public final class HivePlanNbt {
    private HivePlanNbt() {}

    public static CompoundTag savePlan(HivePlan plan) {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Seed", plan.seed);
        tag.putIntArray("Origin", new int[]{plan.originX, plan.originY, plan.originZ});
        ListTag rooms = new ListTag();
        for (PlannedRoom r : plan.rooms) rooms.add(saveRoom(r));
        tag.put("Rooms", rooms);
        ListTag tunnels = new ListTag();
        for (PlannedTunnel t : plan.tunnels) tunnels.add(saveTunnel(t));
        tag.put("Tunnels", tunnels);
        return tag;
    }

    public static HivePlan loadPlan(CompoundTag tag) {
        int[] o = tag.getIntArray("Origin");
        HivePlan plan = new HivePlan(tag.getLong("Seed"), o[0], o[1], o[2]);
        for (Tag t : tag.getList("Rooms", Tag.TAG_COMPOUND)) plan.rooms.add(loadRoom((CompoundTag) t));
        for (Tag t : tag.getList("Tunnels", Tag.TAG_COMPOUND)) plan.tunnels.add(loadTunnel((CompoundTag) t));
        return plan;
    }

    public static CompoundTag saveRoom(PlannedRoom r) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", r.id);
        tag.putString("Type", r.type.id);
        tag.putInt("Tier", r.tier);
        tag.putLong("Seed", r.seed);
        tag.putIntArray("Pos", new int[]{r.cx, r.floorY, r.cz});
        tag.putIntArray("Size", new int[]{r.innerWidth, r.innerHeight, r.innerDepth});
        int[] doors = new int[r.doors.size() * 5];
        for (int i = 0; i < r.doors.size(); i++) System.arraycopy(door(r.doors.get(i)), 0, doors, i * 5, 5);
        tag.putIntArray("Doors", doors);
        return tag;
    }

    public static PlannedRoom loadRoom(CompoundTag tag) {
        int[] p = tag.getIntArray("Pos"), s = tag.getIntArray("Size");
        PlannedRoom r = new PlannedRoom(tag.getInt("Id"), RoomType.byId(tag.getString("Type")), tag.getInt("Tier"),
                tag.getLong("Seed"), p[0], p[1], p[2], s[0], s[1], s[2]);
        int[] d = tag.getIntArray("Doors");
        for (int i = 0; i + 4 < d.length; i += 5) {
            r.doors.add(new Door(d[i], d[i + 1], d[i + 2], d[i + 3], d[i + 4]));
            r.usedFaces[PlannedRoom.faceOf(d[i + 3], d[i + 4])] = true;
        }
        return r;
    }

    public static CompoundTag saveTunnel(PlannedTunnel t) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("Id", t.id);
        tag.putInt("Tier", t.tier);
        tag.putLong("Seed", t.seed);
        tag.putIntArray("Rooms", new int[]{t.roomA, t.roomB});
        tag.putIntArray("DoorA", door(t.doorA));
        tag.putIntArray("DoorB", door(t.doorB));
        tag.putIntArray("Ctrl", new int[]{t.ctrlX, t.ctrlY, t.ctrlZ});
        tag.putIntArray("Shape", new int[]{t.width, t.height, t.entrance ? 1 : 0, t.moundRadius, t.resinRadius, t.switchback ? 1 : 0});
        tag.putIntArray("Box", t.box.toArray());
        return tag;
    }

    public static PlannedTunnel loadTunnel(CompoundTag tag) {
        int[] rooms = tag.getIntArray("Rooms"), c = tag.getIntArray("Ctrl"), s = tag.getIntArray("Shape");
        return new PlannedTunnel(tag.getInt("Id"), tag.getInt("Tier"), tag.getLong("Seed"), rooms[0], rooms[1],
                loadDoor(tag.getIntArray("DoorA")), loadDoor(tag.getIntArray("DoorB")), c[0], c[1], c[2],
                s[0], s[1], s[2] == 1, s.length > 5 && s[5] == 1, s[3], s[4], Box.fromArray(tag.getIntArray("Box")));
    }

    private static int[] door(Door d) {
        return new int[]{d.x(), d.y(), d.z(), d.nx(), d.nz()};
    }

    private static Door loadDoor(int[] a) {
        return new Door(a[0], a[1], a[2], a[3], a[4]);
    }

    public static BoundingBox toBoundingBox(Box b) {
        return new BoundingBox(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }
}
