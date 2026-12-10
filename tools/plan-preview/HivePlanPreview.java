import com.joyg63tk.jginfest.hive.plan.*;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;

/**
 * Dev tool: renders a hive plan at each tier, without starting Minecraft. The top row is the view from
 * above; the bottom row is a side view (x across, height up), so stacked floors and switchback ramps show.
 * Usage (from the repo root):
 *   javac -d build/preview src/main/java/com/joyg63tk/jginfest/hive/plan/*.java tools/plan-preview/HivePlanPreview.java
 *   java -cp build/preview HivePlanPreview [seed] [multiplier] [out.png]
 * The terrain is a fake rolling surface around y=70, and the core sits about 52 blocks under it.
 */
public class HivePlanPreview {
    static final Map<RoomType, Color> COLORS = Map.of(
            RoomType.QUEEN_CHAMBER, new Color(0xE0B040),
            RoomType.BROOD_CHAMBER, new Color(0xB8D890),
            RoomType.TUNNEL_JUNCTION, new Color(0x8C7A66),
            RoomType.MUSHROOM_FARM, new Color(0xC04848),
            RoomType.MINERAL_STOCKPILE, new Color(0x60A8D8),
            RoomType.SCAVENGER_STASH, new Color(0xE8E0D0),
            RoomType.GUARD_POST, new Color(0x9050B0),
            RoomType.LARDER, new Color(0xF09030),
            RoomType.GRAZER_PEN, new Color(0x58A858));

    public static void main(String[] args) throws Exception {
        long seed = args.length > 0 ? Long.parseLong(args[0]) : 12345L;
        double mult = args.length > 1 ? Double.parseDouble(args[1]) : 1.0;
        String out = args.length > 2 ? args[2] : "hive-preview.png";
        PlannerSettings.HeightSampler terrain = (x, z) -> 70 + (int) (6 * Math.sin(x / 37.0) + 5 * Math.cos(z / 29.0));
        PlannerSettings settings = PlannerSettings.defaults(mult, -58, terrain);
        int coreY = 18;
        HivePlan plan = HivePlanner.plan(settings, seed, 0, coreY, 0);

        int span = 0, minY = coreY, maxY = 80;
        for (PlannedRoom r : plan.rooms) {
            span = Math.max(span, Math.max(Math.max(Math.abs(r.box.minX()), Math.abs(r.box.maxX())), Math.max(Math.abs(r.box.minZ()), Math.abs(r.box.maxZ()))));
            minY = Math.min(minY, r.box.minY());
        }
        for (PlannedTunnel t : plan.tunnels) {
            span = Math.max(span, Math.max(Math.max(Math.abs(t.box.minX()), Math.abs(t.box.maxX())), Math.max(Math.abs(t.box.minZ()), Math.abs(t.box.maxZ()))));
            minY = Math.min(minY, t.box.minY());
        }
        span += 4;
        minY -= 4;
        int scale = Math.max(1, 420 / span);
        int panel = (2 * span + 1) * scale;
        int sideH = (maxY - minY + 1) * scale;
        BufferedImage img = new BufferedImage(panel * 4 + 30, panel + sideH + 70, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0x202020));
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        String[] names = {"Burrow", "Nest", "Hive", "Fortress"};
        for (int tier = 1; tier <= 4; tier++) {
            int ox = (tier - 1) * (panel + 10), oy = 30, sy = oy + panel + 30;
            g.setColor(new Color(0x303030));
            g.fillRect(ox, oy, panel, panel);
            g.fillRect(ox, sy, panel, sideH);
            // Side view: ground line.
            g.setColor(new Color(0x4A6A3A));
            for (int x = -span; x <= span; x++) {
                int top = terrain.topSolidY(x, 0);
                g.fillRect(ox + (x + span) * scale, sy + (maxY - top) * scale, scale, scale);
            }
            for (PlannedTunnel t : plan.tunnels) {
                if (t.tier > tier || !t.entrance) continue;
                g.setColor(new Color(0x5A3A20));
                int rr = t.resinRadius * scale;
                g.fillOval(ox + (t.doorB.x() + span) * scale - rr, oy + (t.doorB.z() + span) * scale - rr, 2 * rr, 2 * rr);
            }
            for (PlannedTunnel t : plan.tunnels) {
                if (t.tier > tier) continue;
                int da = HiveGeometry.corridorDepth(plan.rooms.get(t.roomA), t.doorA, tier);
                int db = t.roomB >= 0 ? HiveGeometry.corridorDepth(plan.rooms.get(t.roomB), t.doorB, tier) : 0;
                HiveGeometry.TunnelShape s = HiveGeometry.tunnelShape(t, da, db);
                g.setColor(t.entrance ? new Color(0xD0A060) : t.switchback ? new Color(0xC070C0) : new Color(0x907050));
                for (long p : s.tube) {
                    int x = HiveGeometry.x(p), y = HiveGeometry.y(p), z = HiveGeometry.z(p);
                    g.fillRect(ox + (x + span) * scale, oy + (z + span) * scale, scale, scale);
                    g.fillRect(ox + (x + span) * scale, sy + (maxY - y) * scale, scale, scale);
                }
            }
            for (PlannedRoom r : plan.rooms) {
                if (r.tier > tier) continue;
                HiveGeometry.RoomShape s = HiveGeometry.roomShape(r, tier);
                g.setColor(COLORS.get(r.type));
                for (int[] col : s.columns) g.fillRect(ox + (col[0] + span) * scale, oy + (col[1] + span) * scale, scale, scale);
                for (long p : s.interior) g.fillRect(ox + (HiveGeometry.x(p) + span) * scale, sy + (maxY - HiveGeometry.y(p)) * scale, scale, scale);
            }
            g.setColor(Color.WHITE);
            int ramps = 0;
            for (PlannedTunnel t : plan.tunnels) if (t.switchback && t.tier <= tier) ramps++;
            g.drawString("Tier " + tier + " " + names[tier - 1] + ": " + plan.roomCount(tier) + " rooms, " + ramps + " switchbacks", ox + 4, 18);
            g.drawString("from above", ox + 4, oy + 14);
            g.drawString("side view", ox + 4, sy + 14);
        }
        ImageIO.write(img, "png", new File(out));
        int floors = 0;
        System.out.println("rooms=" + plan.rooms.size() + " tunnels=" + plan.tunnels.size() + " skipped=" + plan.skippedRooms + " -> " + out);
        StringBuilder ys = new StringBuilder();
        for (PlannedRoom r : plan.rooms) ys.append(r.floorY).append(' ');
        System.out.println("floors: " + ys);
    }
}
