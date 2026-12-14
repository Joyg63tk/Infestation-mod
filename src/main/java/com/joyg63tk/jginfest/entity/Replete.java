package com.joyg63tk.jginfest.entity;

import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.hive.HiveLoot;
import com.joyg63tk.jginfest.hive.HiveWorkers;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Living storage: a fleshy, barnacle-shaped honeypot arthropod that crawls about the hive's scavenger stash on
 * small front legs, dragging its swollen crop. Hand it an accepted item (tradeInputs, gold by default) and it
 * spreads its ring of mandibles, heaves twice and brings up something from its crop (tradeOutputs).
 * <p>
 * It never fights and is too slow to run, but hurting it raises the alarm like any worker. Killed, it spills
 * deathRolls picks of its trade goods on top of its loot table.
 */
public class Replete extends HiveWorker {
    /** Length of the trade animation, and the tick in it when the goods come up. */
    private static final int TRADE_TICKS = 36, HAND_OVER_AT = 24;

    private int tradeTicks;
    @Nullable
    private Player customer;
    /** How many trades are paid for and waiting (a player can pay for a few in a row). */
    private int paidTrades;

    public Replete(EntityType<? extends Replete> type, Level level) {
        super(type, level, "replete", "trade");
        this.xpReward = 4;
    }

    @Override
    public HiveWorkers.Kind kind() {
        return HiveWorkers.Kind.REPLETE;
    }

    @Override
    protected void applyStats() {
        setStats(InfestationConfig.REPLETE_HEALTH.get(), InfestationConfig.REPLETE_ARMOR.get(), InfestationConfig.REPLETE_SPEED.get());
    }

    @Override
    protected void registerWorkGoals() {}

    @Override
    protected boolean fleesPlayers() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    // ------------------------------------------------------------------ trading

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        Payment payment = paymentFor(held);
        if (payment == null) return super.mobInteract(player, hand);
        if (held.getCount() < payment.count()) return InteractionResult.PASS;
        if (!level().isClientSide) {
            if (paidTrades >= 4) return InteractionResult.CONSUME; // its crop can only work so fast
            if (!player.getAbilities().instabuild) held.shrink(payment.count());
            paidTrades++;
            customer = player;
            if (tradeTicks <= 0) startTrade();
            level().playSound(null, blockPosition(), SoundEvents.HONEY_DRINK, SoundSource.NEUTRAL, 0.8f, 0.7f);
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    private void startTrade() {
        tradeTicks = TRADE_TICKS;
        getNavigation().stop();
        setWorking(true);
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (tradeTicks <= 0) return;
        getNavigation().stop();
        if (customer != null) getLookControl().setLookAt(customer, 10f, 10f);
        tradeTicks--;
        if (tradeTicks == TRADE_TICKS - HAND_OVER_AT && level() instanceof ServerLevel level) handOver(level);
        if (tradeTicks == 0) {
            paidTrades = Math.max(0, paidTrades - 1);
            if (paidTrades > 0) startTrade();
            else {
                setWorking(false);
                customer = null;
            }
        }
    }

    private void handOver(ServerLevel level) {
        Random rnd = new Random(level.getRandom().nextLong());
        List<ItemStack> goods = HiveLoot.rollList(InfestationConfig.REPLETE_TRADE_OUTPUTS.get(),
                InfestationConfig.REPLETE_TRADE_ROLLS.get(), rnd);
        Vec3 to = customer != null && customer.isAlive() ? customer.position() : position().add(getLookAngle());
        for (ItemStack stack : goods) BehaviorUtils.throwItem(this, stack, to.add(0, 1, 0));
        level.playSound(null, blockPosition(), SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 1.0f, 0.6f);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel level) {
            // Paid trades it never finished come back, and its crop spills.
            Random rnd = new Random(level.getRandom().nextLong());
            for (ItemStack stack : HiveLoot.rollList(InfestationConfig.REPLETE_TRADE_OUTPUTS.get(),
                    InfestationConfig.REPLETE_DEATH_ROLLS.get() + paidTrades, rnd)) {
                spawnAtLocation(stack);
            }
            paidTrades = 0;
        }
    }

    // ------------------------------------------------------------------ payment config

    /** One tradeInputs entry: the items it covers and how many one trade takes. */
    private record Payment(Set<Item> items, int count) {}

    private static List<? extends String> paymentSource;
    private static List<Payment> payments = List.of();

    @Nullable
    private static Payment paymentFor(ItemStack stack) {
        if (stack.isEmpty()) return null;
        List<? extends String> list = InfestationConfig.REPLETE_TRADE_INPUTS.get();
        if (list != paymentSource) {
            payments = parsePayments(list);
            paymentSource = list;
        }
        for (Payment p : payments) if (p.items().contains(stack.getItem())) return p;
        return null;
    }

    private static List<Payment> parsePayments(List<? extends String> list) {
        java.util.ArrayList<Payment> out = new java.util.ArrayList<>();
        for (String raw : list) {
            String[] parts = raw.split(",");
            String id = parts[0].trim();
            boolean tag = id.startsWith("#");
            ResourceLocation rl = ResourceLocation.tryParse(tag ? id.substring(1) : id);
            if (rl == null) continue;
            Set<Item> items = new HashSet<>();
            if (tag) {
                BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, rl))
                        .ifPresent(set -> set.stream().map(Holder::value).forEach(items::add));
            } else {
                BuiltInRegistries.ITEM.getOptional(rl).filter(i -> i != Items.AIR).ifPresent(items::add);
            }
            if (items.isEmpty()) continue;
            int count = 1;
            if (parts.length > 1) {
                try {
                    count = Math.max(1, Math.min(64, Integer.parseInt(parts[1].trim())));
                } catch (NumberFormatException ignored) {
                    // keep 1
                }
            }
            out.add(new Payment(items, count));
        }
        return List.copyOf(out);
    }

    // ------------------------------------------------------------------ save

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("PaidTrades", paidTrades);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        paidTrades = tag.getInt("PaidTrades");
        if (paidTrades > 0) startTrade();
    }

    @Override
    public float getVoicePitch() {
        return 0.4f + getRandom().nextFloat() * 0.1f;
    }
}
