package com.joyg63tk.jginfest.command;

import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.hive.HiveAwake;
import com.joyg63tk.jginfest.hive.HiveRegistry;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.hive.HiveSimulation;
import com.joyg63tk.jginfest.hive.plan.HivePlan;
import com.joyg63tk.jginfest.hive.plan.HivePlanner;
import com.joyg63tk.jginfest.hive.plan.PlannerSettings;
import com.joyg63tk.jginfest.registry.ModBlocks;
import com.joyg63tk.jginfest.world.HiveStructure;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

/**
 * Test commands for hive generation (operators only):
 * <ul>
 *   <li>/jginfest hive spawn &lt;tier&gt; : plans and builds a hive under you (tier 5 adds the End city over it)</li>
 *   <li>/jginfest hive grow : raises the nearest hive one tier (stand-in until growth is driven by mobs)</li>
 *   <li>/jginfest hive info : tier, build queue and simulation state of the nearest hive</li>
 *   <li>/jginfest hive discover : marks the nearest hive discovered, so it starts growing</li>
 *   <li>/jginfest hive simulate &lt;days&gt; : runs that many in-game days of hive time at once</li>
 * </ul>
 * Use /locate structure jginfest:hive to find naturally generated hives.
 */
public final class HiveCommands {
    private static final int SEARCH_CHUNKS = 8;

    private HiveCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("jginfest").requires(s -> s.hasPermission(2))
                .then(Commands.literal("hive")
                        .then(Commands.literal("spawn")
                                .then(Commands.argument("tier", IntegerArgumentType.integer(1, 5))
                                        .executes(ctx -> spawn(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "tier")))))
                        .then(Commands.literal("grow").executes(ctx -> grow(ctx.getSource())))
                        .then(Commands.literal("info").executes(ctx -> info(ctx.getSource())))
                        .then(Commands.literal("discover").executes(ctx -> discover(ctx.getSource())))
                        .then(Commands.literal("simulate")
                                .then(Commands.argument("days", IntegerArgumentType.integer(1, 100))
                                        .executes(ctx -> simulate(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "days")))))));
    }

    private static int spawn(CommandSourceStack source, int tier) {
        ServerLevel level = source.getLevel();
        BlockPos at = BlockPos.containing(source.getPosition());
        int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()) - 1;
        int minY = level.getMinBuildHeight() + 8;
        int floorY = Math.max(minY + 4, ground - 52);
        PlannerSettings settings = HiveStructure.settings(minY,
                (x, z) -> level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1 : ground,
                (x, z) -> level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1 : ground);
        HivePlan plan = HivePlanner.plan(settings, level.getRandom().nextLong(), at.getX(), floorY, at.getZ());
        int[] c = plan.corePos();
        BlockPos corePos = new BlockPos(c[0], c[1], c[2]);
        level.setBlock(corePos, ModBlocks.HIVE_CORE.get().defaultBlockState(), Block.UPDATE_ALL);
        if (!(level.getBlockEntity(corePos) instanceof HiveCoreBlockEntity core)) {
            source.sendFailure(Component.literal("Could not place the hive core."));
            return 0;
        }
        core.initialize(plan, tier, HiveCoreBlockEntity.allPartsUpTo(plan, tier));
        int built = core.buildQueued(level, Integer.MAX_VALUE);
        int waiting = core.queued();
        source.sendSuccess(() -> Component.literal("Built a tier " + tier + " hive with " + plan.roomCount(Math.min(4, tier))
                + " rooms (" + built + " parts) under " + corePos.getX() + " " + corePos.getY() + " " + corePos.getZ()
                + (waiting > 0 ? "; " + waiting + " parts wait for their chunks to load." : ".")), true);
        return 1;
    }

    private static int grow(CommandSourceStack source) {
        HiveCoreBlockEntity core = nearestCore(source);
        if (core == null) {
            source.sendFailure(Component.literal("No hive core within " + SEARCH_CHUNKS + " chunks."));
            return 0;
        }
        if (!core.grow()) {
            source.sendFailure(Component.literal("That hive is already tier 5, the highest."));
            return 0;
        }
        int built = core.buildQueued(source.getLevel(), Integer.MAX_VALUE);
        source.sendSuccess(() -> Component.literal("Hive grew to tier " + core.displayTier() + "; built " + built + " parts"
                + (core.queued() > 0 ? ", " + core.queued() + " wait for their chunks to load." : ".")), true);
        return 1;
    }

    private static int info(CommandSourceStack source) {
        HiveCoreBlockEntity core = nearestCore(source);
        if (core == null) {
            source.sendFailure(Component.literal("No hive core within " + SEARCH_CHUNKS + " chunks."));
            return 0;
        }
        HivePlan plan = core.plan();
        BlockPos p = core.getBlockPos();
        String planned = plan == null ? "no plan" : plan.roomCount(4) + " rooms planned up to tier 4";
        HiveRegistry registry = HiveRegistry.get(source.getLevel());
        HiveRegistry.Record r = registry.ensure(p, core.displayTier());
        String sim = (r.discovered ? "discovered" : "undiscovered (dormant)")
                + ", queen " + core.queenStatus()
                + (HiveAwake.isAwake(source.getLevel(), p) ? ", awake" : ", asleep")
                + ", growth " + String.format("%.1f", r.growth / 24000.0) + " days"
                + ", " + r.attackers.size() + " attackers remembered"
                + ", growth speed x" + String.format("%.2f", r.growthFactor() * HiveWorkers.foodFactor(r))
                + ", workers " + HiveWorkers.population(r, HiveWorkers.Kind.WEAVER) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.WEAVER, r.tier) + " weavers "
                + "(" + core.liveWorkers(HiveWorkers.Kind.WEAVER) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.FORAGER) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.FORAGER, r.tier) + " foragers "
                + "(" + core.liveWorkers(HiveWorkers.Kind.FORAGER) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.CORPSE_BEETLE) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.CORPSE_BEETLE, r.tier) + " corpse beetles "
                + "(" + core.liveWorkers(HiveWorkers.Kind.CORPSE_BEETLE) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.SPITTER) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.SPITTER, r.tier) + " spitters "
                + "(" + core.liveWorkers(HiveWorkers.Kind.SPITTER) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.LURKER) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.LURKER, r.tier) + " lurkers "
                + "(" + core.liveWorkers(HiveWorkers.Kind.LURKER) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.SWARMLING) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.SWARMLING, r.tier) + " swarmlings "
                + "(" + core.liveWorkers(HiveWorkers.Kind.SWARMLING) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.GRAZER) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.GRAZER, r.tier) + " grazers "
                + "(" + core.liveWorkers(HiveWorkers.Kind.GRAZER) + " out), "
                + HiveWorkers.population(r, HiveWorkers.Kind.REPLETE) + "/" + HiveWorkers.wanted(HiveWorkers.Kind.REPLETE, r.tier) + " repletes "
                + "(" + core.liveWorkers(HiveWorkers.Kind.REPLETE) + " out), " + core.repairJobs() + " repair jobs"
                + infrastructure(r, registry.clock());
        source.sendSuccess(() -> Component.literal("Hive core at " + p.getX() + " " + p.getY() + " " + p.getZ()
                + ": tier " + core.displayTier() + (core.hasEndCity() ? " (" + core.cityStatus() + ")" : "") + ", " + planned + ", " + core.queued() + " parts queued; " + sim
                + ". " + registry.hives().size() + " hives and " + registry.spreadSites().size()
                + " spread sites in this dimension."), false);
        return 1;
    }

    private static String infrastructure(HiveRegistry.Record r, long clock) {
        if (r.infrastructure.isEmpty()) return ", no structures yet";
        StringBuilder out = new StringBuilder();
        for (HiveRegistry.Infrastructure i : r.infrastructure.values()) {
            out.append(out.length() == 0 ? ", structures: " : ", ").append(i.type.getSerializedName());
            if (!i.isUp()) out.append(" (down, back in ")
                    .append(String.format("%.1f", Math.max(0, i.downUntil - clock) / 24000.0)).append(" days)");
        }
        return out.toString();
    }

    private static int discover(CommandSourceStack source) {
        HiveCoreBlockEntity core = nearestCore(source);
        if (core == null) {
            source.sendFailure(Component.literal("No hive core within " + SEARCH_CHUNKS + " chunks."));
            return 0;
        }
        HiveRegistry registry = HiveRegistry.get(source.getLevel());
        registry.ensure(core.getBlockPos(), core.displayTier()).discovered = true;
        registry.setDirty();
        source.sendSuccess(() -> Component.literal("The hive is discovered and will now grow."), true);
        return 1;
    }

    private static int simulate(CommandSourceStack source, int days) {
        HiveSimulation.simulate(source.getLevel(), days * 24000L);
        HiveRegistry registry = HiveRegistry.get(source.getLevel());
        source.sendSuccess(() -> Component.literal("Ran " + days + " days of hive time. " + registry.hives().size()
                + " hives, " + registry.spreadSites().size() + " spread sites waiting to be built."), true);
        return 1;
    }

    @Nullable
    private static HiveCoreBlockEntity nearestCore(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos at = BlockPos.containing(source.getPosition());
        HiveCoreBlockEntity best = null;
        double bestDist = Double.MAX_VALUE;
        int ccx = at.getX() >> 4, ccz = at.getZ() >> 4;
        for (int cx = ccx - SEARCH_CHUNKS; cx <= ccx + SEARCH_CHUNKS; cx++) {
            for (int cz = ccz - SEARCH_CHUNKS; cz <= ccz + SEARCH_CHUNKS; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be instanceof HiveCoreBlockEntity core) {
                        double d = be.getBlockPos().distSqr(at);
                        if (d < bestDist) {
                            bestDist = d;
                            best = core;
                        }
                    }
                }
            }
        }
        return best;
    }
}
