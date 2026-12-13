package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.block.entity.HiveCoreBlockEntity;
import com.joyg63tk.jginfest.entity.ai.RouteWalker;
import com.joyg63tk.jginfest.hive.HiveRoutes;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.hive.plan.PlannedTunnel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;

/**
 * The hive's food gatherer, part ant, part crab, part spider. By day it walks out of an entrance, finds leaves, grass, flowers, ripe crops or
 * berries within forageRadius of the mouth, cuts a piece with its big claw, and carries it home in its pincers where anyone can
 * see it. The hive's growth runs on its Foragers (see {@link HiveWorkers#foodFactor}); following one home
 * is the easiest way to find a hive.
 * <p>
 * Ripe crops it takes are replanted at once (the plant stays and regrows). A Forager killed on the way home
 * drops the crop it carried.
 */
public class Forager extends HiveWorker {
    /** Cargo values: a cut leaf or plant, or a crop. */
    public static final int CARGO_LEAF = 1, CARGO_CROP = 2;

    private ItemStack cargoItem = ItemStack.EMPTY;
    /** Ticks it rests inside the hive after a delivery before going out again. */
    private int restTicks;

    public Forager(EntityType<? extends Forager> type, Level level) {
        super(type, level, "forager");
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.FORAGER;
    }

    @Override
    protected void applyStats() {
        setStats(InfestationConfig.FORAGER_HEALTH.get(), InfestationConfig.FORAGER_ARMOR.get(), InfestationConfig.FORAGER_SPEED.get());
    }

    @Override
    protected void registerWorkGoals() {
        goalSelector.addGoal(4, new ForageGoal());
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (restTicks > 0) restTicks--;
    }

    /** Foragers go out in daylight; in dimensions without a day (the Nether, the End) at any time. */
    private boolean foragingHours() {
        return level().dimensionType().hasFixedTime() || level().isDay();
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide && !cargoItem.isEmpty()) {
            spawnAtLocation(cargoItem.copy());
            cargoItem = ItemStack.EMPTY;
        }
    }

    // ------------------------------------------------------------------ what it gathers

    /** What it would carry home from this block: 0 if nothing, else a cargo value. */
    private int harvestable(BlockState state) {
        if (state.is(BlockTags.LEAVES) || state.is(BlockTags.FLOWERS) || state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.FERN) || state.is(Blocks.LARGE_FERN)) return CARGO_LEAF;
        if (!InfestationConfig.FORAGERS_HARVEST_CROPS.get()) return 0;
        if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) return CARGO_CROP;
        if (state.getBlock() instanceof SweetBerryBushBlock && state.getValue(SweetBerryBushBlock.AGE) >= 2) return CARGO_CROP;
        return 0;
    }

    /** Takes its piece of the plant at {@code pos}. Returns false if the plant is no longer there. */
    private boolean harvest(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        int kind = harvestable(state);
        if (kind == 0) return false;
        boolean grief = EventHooks.canEntityGrief(level, this);
        if (kind == CARGO_CROP) {
            if (!grief) return false;
            if (state.getBlock() instanceof CropBlock crop) {
                cargoItem = pickCrop(level, pos, state);
                level.setBlock(pos, crop.getStateForAge(0), Block.UPDATE_ALL);
            } else {
                cargoItem = new ItemStack(Items.SWEET_BERRIES, 1 + getRandom().nextInt(2));
                level.setBlock(pos, state.setValue(SweetBerryBushBlock.AGE, 1), Block.UPDATE_ALL);
            }
            level.playSound(null, pos, SoundEvents.CROP_BREAK, SoundSource.NEUTRAL, 0.8f, 1.2f);
        } else {
            boolean cut = grief && InfestationConfig.FORAGERS_CUT_PLANTS.get() && !state.is(BlockTags.LEAVES);
            if (cut) level.destroyBlock(pos, false, this);
            else level.playSound(null, pos, SoundEvents.GROWING_PLANT_CROP, SoundSource.NEUTRAL, 0.8f, 1.4f);
            cargoItem = ItemStack.EMPTY;
        }
        setCargo(kind);
        return true;
    }

    /** One stack of a ripe crop's harvest, not its seeds (unless seeds are all it gives). */
    private ItemStack pickCrop(ServerLevel level, BlockPos pos, BlockState state) {
        List<ItemStack> drops = Block.getDrops(state, level, pos, null);
        ItemStack seed = new ItemStack(state.getBlock().asItem());
        for (ItemStack drop : drops) if (!drop.isEmpty() && !ItemStack.isSameItem(drop, seed)) return drop.copy();
        for (ItemStack drop : drops) if (!drop.isEmpty()) return drop.copy();
        return ItemStack.EMPTY;
    }

    /** Looks at one random spot within reach of the mouth for something to gather. */
    @Nullable
    private BlockPos sample(ServerLevel level, BlockPos mouth, int radius) {
        int x = mouth.getX() + getRandom().nextInt(radius * 2 + 1) - radius;
        int z = mouth.getZ() + getRandom().nextInt(radius * 2 + 1) - radius;
        if (!level.isLoaded(new BlockPos(x, mouth.getY(), z))) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos pos = new BlockPos(x, y + dy, z);
            if (harvestable(level.getBlockState(pos)) != 0) return pos;
        }
        return null;
    }

    // ------------------------------------------------------------------ the foraging trip

    /** Out of the hive, find food, cut it, carry it home, rest; repeat. */
    private final class ForageGoal extends Goal {
        private static final int OUT = 0, SEARCH = 1, GO_TARGET = 2, HARVEST = 3, HOME = 4, DELIVER = 5, DONE = 6;
        private static final int SEARCH_TICKS = 60, SAMPLES_PER_TICK = 4, SEARCH_ROUNDS = 3;
        private static final int TARGET_TIMEOUT = 600, HARVEST_TICKS = 30, DELIVER_TICKS = 20;
        private final RouteWalker walker = new RouteWalker(Forager.this);
        private int phase = DONE;
        private int ticks;
        private int rounds;
        @Nullable
        private BlockPos mouth, target;

        ForageGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if ((tickCount + getId()) % 20 != 0) return false;
            HiveCoreBlockEntity core = core();
            if (core == null || core.entrances().isEmpty()) return false;
            if (!core.inside(blockPosition())) return true; // out in the world: carry on, or head home
            return cargo() != 0 || (restTicks <= 0 && foragingHours());
        }

        @Override
        public boolean canContinueToUse() {
            return phase != DONE && core() != null;
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void start() {
            HiveCoreBlockEntity core = core();
            if (core == null) {
                phase = DONE;
                return;
            }
            ticks = 0;
            rounds = 0;
            target = null;
            boolean inside = core.inside(blockPosition());
            List<PlannedTunnel> entrances = core.entrances();
            if (inside && cargo() != 0) {
                phase = DELIVER;
            } else if (inside) {
                PlannedTunnel e = entrances.get(getRandom().nextInt(entrances.size()));
                mouth = mouthOf(e);
                walker.set(core.routeOut(blockPosition(), e));
                phase = OUT;
            } else {
                mouth = mouthOf(HiveRoutes.nearestEntrance(entrances, blockPosition()));
                int r = InfestationConfig.FORAGE_RADIUS.get() + 16;
                boolean near = mouth.distSqr(blockPosition()) < (double) r * r;
                if (cargo() == 0 && foragingHours() && near) phase = SEARCH;
                else goHome(core);
            }
        }

        private BlockPos mouthOf(PlannedTunnel e) {
            return HiveRoutes.tunnelPoint(e, 1.0);
        }

        private void goHome(HiveCoreBlockEntity core) {
            walker.set(core.routeIn(blockPosition(), getRandom()));
            phase = HOME;
            ticks = 0;
        }

        @Override
        public void stop() {
            setWorking(false);
            getNavigation().stop();
            walker.clear();
            phase = DONE;
        }

        @Override
        public void tick() {
            HiveCoreBlockEntity core = core();
            ServerLevel level = level() instanceof ServerLevel l ? l : null;
            if (core == null || level == null) {
                phase = DONE;
                return;
            }
            ticks++;
            switch (phase) {
                case OUT -> {
                    if (walker.tick(1.0)) {
                        phase = SEARCH;
                        ticks = 0;
                    }
                }
                case SEARCH -> search(level, core);
                case GO_TARGET -> {
                    if (target == null) {
                        phase = SEARCH;
                        return;
                    }
                    double dx = target.getX() + 0.5 - getX(), dz = target.getZ() + 0.5 - getZ();
                    if (dx * dx + dz * dz <= 4 && Math.abs(target.getY() - getY()) <= 3) {
                        getNavigation().stop();
                        setWorking(true);
                        phase = HARVEST;
                        ticks = 0;
                    } else if (ticks > TARGET_TIMEOUT) {
                        phase = SEARCH;
                        ticks = 0;
                    } else if (getNavigation().isDone() || ticks % 40 == 0) {
                        getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
                    }
                }
                case HARVEST -> {
                    if (target != null) getLookControl().setLookAt(Vec3.atCenterOf(target));
                    if (ticks < HARVEST_TICKS) return;
                    setWorking(false);
                    if (target != null && harvest(level, target)) goHome(core);
                    else {
                        phase = SEARCH;
                        ticks = 0;
                    }
                }
                case HOME -> {
                    if (walker.tick(1.0)) {
                        phase = DELIVER;
                        ticks = 0;
                    }
                }
                case DELIVER -> {
                    setWorking(true);
                    if (ticks < DELIVER_TICKS) return;
                    setWorking(false);
                    setCargo(0);
                    cargoItem = ItemStack.EMPTY;
                    restTicks = 400 + getRandom().nextInt(800);
                    phase = DONE;
                }
                default -> { }
            }
        }

        private void search(ServerLevel level, HiveCoreBlockEntity core) {
            if (!foragingHours() || mouth == null) {
                goHome(core);
                return;
            }
            int radius = InfestationConfig.FORAGE_RADIUS.get();
            for (int i = 0; i < SAMPLES_PER_TICK; i++) {
                BlockPos found = sample(level, mouth, radius);
                if (found != null && !core.inside(found)) {
                    target = found;
                    phase = GO_TARGET;
                    ticks = 0;
                    return;
                }
            }
            if (ticks < SEARCH_TICKS) return;
            // Nothing nearby: wander a little further out and look again, then give up for this trip.
            ticks = 0;
            if (++rounds >= SEARCH_ROUNDS) {
                goHome(core);
                return;
            }
            int r = Math.max(4, radius / 2);
            getNavigation().moveTo(mouth.getX() + getRandom().nextInt(r * 2 + 1) - r, mouth.getY(),
                    mouth.getZ() + getRandom().nextInt(r * 2 + 1) - r, 1.0);
        }
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (!cargoItem.isEmpty()) tag.put("CargoItem", cargoItem.save(registryAccess()));
        tag.putInt("Rest", restTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        cargoItem = tag.contains("CargoItem") ? ItemStack.parseOptional(registryAccess(), tag.getCompound("CargoItem")) : ItemStack.EMPTY;
        restTicks = tag.getInt("Rest");
    }
}
