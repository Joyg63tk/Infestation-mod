package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import com.joyg63tk.jginfest.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The hive's livestock: a flat, wide aphid that lives in a grazer pen, sips sap from the moss and nylium and
 * beads glowing honeydew from two tail tubes. The hive's Foragers milk it (a hive that loses its Grazers grows
 * slower, see {@link HiveWorkers#foodFactor}), and a player can fill a glass bottle from one with a full bead.
 * <p>
 * Like the workers it never fights and runs from players, unless they carry a Royal Pheromone Gland. Such a player
 * can lure it with its food or lead it on a lead, and once it is leaveDistance blocks from its pen it leaves the
 * hive for good: the hive counts it as lost and it stays where it was taken.
 */
public class Grazer extends HiveWorker {
    /** Cargo values: honeydew beaded on its tail tubes and ready to bottle. */
    public static final int CARGO_HONEYDEW = 1;

    /** Ticks until the honeydew bead is full again. */
    private int honeydewTicks;
    /** The player currently luring it, set by its tempt goal. */
    @Nullable
    private Player temptedBy;

    public Grazer(EntityType<? extends Grazer> type, Level level) {
        super(type, level, "grazer", "graze");
        this.xpReward = 3;
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.GRAZER;
    }

    @Override
    protected void applyStats() {
        setStats(InfestationConfig.GRAZER_HEALTH.get(), InfestationConfig.GRAZER_ARMOR.get(), InfestationConfig.GRAZER_SPEED.get());
    }

    @Override
    protected void registerWorkGoals() {
        goalSelector.addGoal(3, new CalmTemptGoal(this));
        goalSelector.addGoal(5, new GrazeGoal());
    }

    public boolean hasHoneydew() {
        return cargo() == CARGO_HONEYDEW;
    }

    private static int honeydewDelay() {
        return Math.max(1, (int) Math.round(InfestationConfig.GRAZER_HONEYDEW_MINUTES.get() * 1200));
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!hasHoneydew() && --honeydewTicks <= 0) setCargo(CARGO_HONEYDEW);
        if ((tickCount + getId()) % 20 == 0 && hiveCore() != null && ledAway()) leaveHive();
    }

    /** True once a player has led or lured it far enough from its pen that it leaves its hive. */
    private boolean ledAway() {
        if (!isLeashed() && temptedBy == null) return false;
        BlockPos home = getRestrictCenter();
        if (!hasRestriction() || home == null) home = hiveCore();
        if (home == null) return false;
        double d = InfestationConfig.GRAZER_LEAVE_DISTANCE.get();
        return home.distSqr(blockPosition()) > d * d;
    }

    // ------------------------------------------------------------------ honeydew

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.GLASS_BOTTLE) && hasHoneydew()) {
            if (!level().isClientSide) {
                setCargo(0);
                honeydewTicks = honeydewDelay();
                ItemStack filled = ItemUtils.createFilledResult(held, player, new ItemStack(ModItems.HONEYDEW_BOTTLE.get()));
                player.setItemInHand(hand, filled);
                level().playSound(null, blockPosition(), SoundEvents.BOTTLE_FILL, SoundSource.NEUTRAL, 1.0f, 0.9f);
                gameEvent(GameEvent.FLUID_PICKUP, player);
            }
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return super.mobInteract(player, hand);
    }

    // ------------------------------------------------------------------ lure

    /** Items from the temptItems config, read once per config change. */
    private static List<? extends String> temptSource;
    private static final Set<Item> TEMPT_ITEMS = new HashSet<>();

    static boolean tempts(ItemStack stack) {
        List<? extends String> list = InfestationConfig.GRAZER_TEMPT_ITEMS.get();
        if (list != temptSource) {
            synchronized (TEMPT_ITEMS) {
                TEMPT_ITEMS.clear();
                for (String raw : list) {
                    String id = raw.trim();
                    boolean tag = id.startsWith("#");
                    ResourceLocation rl = ResourceLocation.tryParse(tag ? id.substring(1) : id);
                    if (rl == null) continue;
                    if (tag) {
                        BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, rl))
                                .ifPresent(set -> set.stream().map(Holder::value).forEach(TEMPT_ITEMS::add));
                    } else {
                        BuiltInRegistries.ITEM.getOptional(rl).filter(i -> i != Items.AIR).ifPresent(TEMPT_ITEMS::add);
                    }
                }
                temptSource = list;
            }
        }
        return TEMPT_ITEMS.contains(stack.getItem());
    }

    /** Follows a player holding its food, but only a player it does not run from (one with a Royal Pheromone Gland). */
    private static final class CalmTemptGoal extends TemptGoal {
        private final Grazer grazer;

        CalmTemptGoal(Grazer grazer) {
            super(grazer, 1.0, Grazer::tempts, false);
            this.grazer = grazer;
        }

        @Override
        public boolean canUse() {
            return super.canUse() && player != null && !HiveMobs.isIntruder(player);
        }

        @Override
        public void start() {
            super.start();
            grazer.temptedBy = player;
        }

        @Override
        public void stop() {
            super.stop();
            grazer.temptedBy = null;
        }
    }

    // ------------------------------------------------------------------ grazing

    /** Stops now and then on moss or nylium and sips sap with its beak (the graze animation). */
    private final class GrazeGoal extends Goal {
        private int ticks;

        GrazeGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            return getRandom().nextInt(200) == 0 && onGrazingGround();
        }

        @Override
        public void start() {
            ticks = 80 + getRandom().nextInt(120);
            getNavigation().stop();
            setWorking(true);
        }

        @Override
        public boolean canContinueToUse() {
            return ticks > 0 && getLastHurtByMob() == null;
        }

        @Override
        public void tick() {
            ticks--;
            // Sap speeds the next bead along.
            if (!hasHoneydew() && ticks % 20 == 0) honeydewTicks -= 20;
        }

        @Override
        public void stop() {
            setWorking(false);
        }
    }

    private boolean onGrazingGround() {
        BlockState below = level().getBlockState(blockPosition().below());
        return below.is(BlockTags.NYLIUM) || below.is(Blocks.MOSS_BLOCK) || below.is(Blocks.GRASS_BLOCK)
                || below.is(BlockTags.DIRT) || below.is(Blocks.HONEY_BLOCK);
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("HoneydewTicks", honeydewTicks);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        honeydewTicks = tag.getInt("HoneydewTicks");
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public float getVoicePitch() {
        return 0.5f + getRandom().nextFloat() * 0.15f;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        playSound(SoundEvents.SILVERFISH_STEP, 0.2f, 0.6f);
    }
}
