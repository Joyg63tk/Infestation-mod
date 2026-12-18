package com.joyg63tk.jginfest.siege;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.InfestationConfig;
import com.joyg63tk.jginfest.registry.ModTags;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Block health for hive mobs breaking into vehicles and player bases. Vanilla blocks have no health, so each block a
 * hive mob hits gets a damage tally here: cracks show as it builds up, and the block breaks (and drops) once the
 * tally reaches its hull HP, which is its hardness times {@code block_damage.hullHpPerHardness}. Tougher materials
 * therefore last longer on their own. A tally fades if the block is left alone for {@code fadeSeconds}.
 * <p>
 * The tallies are kept in memory on the server only: they are short-lived, so they are not saved with the world.
 * Blocks at or above {@code maxHardness} (obsidian, by default) are never broken. Natural terrain (the breach_immune
 * tag) is only broken by the mobs listed in {@code terrainDiggers}.
 * <p>
 * Explosions don't use this: vanilla, and Sable for vehicles, already break blocks by blast resistance.
 */
@EventBusSubscriber(modid = Infestation.MODID)
public final class HullDamage {
    private HullDamage() {}

    private static final class Tally {
        float damage;
        long lastHit;
        final int breakerId;

        Tally(int breakerId) {
            this.breakerId = breakerId;
        }
    }

    private static final Map<ResourceKey<Level>, Long2ObjectMap<Tally>> TALLIES = new HashMap<>();
    /**
     * Crack overlays are keyed by a "breaker" id, one per block being broken. Entity ids count up from 0, so these
     * count down from -2 (vanilla uses -1 for nothing) and never clash with a player mining.
     */
    private static int nextBreakerId = -2;

    /** Whether hive mob {@code attacker} may damage the block at {@code pos} (a plot position for vehicle blocks). */
    public static boolean canDamage(Level level, BlockPos pos, @Nullable Entity attacker) {
        if (!(level instanceof ServerLevel server)) return false;
        if (!server.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getBlock() instanceof LiquidBlock || state.is(ModTags.HIVE_BLOCKS)) return false;
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0) return false; // bedrock, barriers and the like
        if (hardness >= InfestationConfig.MAX_BREAKABLE_HARDNESS.get()) return false; // obsidian and harder, by default
        if (SableCompat.isVehicleBlock(level, pos)) return InfestationConfig.DAMAGE_VEHICLES.get();
        if (!InfestationConfig.DAMAGE_PLAYER_BASES.get()) return false;
        return !state.is(ModTags.BREACH_IMMUNE) || canDigTerrain(attacker);
    }

    /** True if this mob is one of block_damage.terrainDiggers, which may break natural terrain too. */
    public static boolean canDigTerrain(@Nullable Entity attacker) {
        if (attacker == null) return false;
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(attacker.getType()).toString();
        return InfestationConfig.TERRAIN_DIGGERS.get().contains(id);
    }

    /** The damage a block takes before it breaks. */
    public static float hullHp(Level level, BlockPos pos, BlockState state) {
        float hardness = Math.max(0f, state.getDestroySpeed(level, pos));
        return Math.max(0.5f, (float) (hardness * InfestationConfig.HULL_HP_PER_HARDNESS.get()));
    }

    /**
     * Deals {@code amount} damage (before damageScale) to a block, if {@link #canDamage} allows. Returns true if the
     * block broke.
     */
    public static boolean hit(ServerLevel level, BlockPos pos, float amount, @Nullable Entity attacker) {
        if (amount <= 0 || !canDamage(level, pos, attacker)) return false;
        BlockState state = level.getBlockState(pos);
        float hp = hullHp(level, pos, state);
        float damage = (float) (amount * InfestationConfig.HULL_DAMAGE_SCALE.get());
        if (damage <= 0) return false;
        Long2ObjectMap<Tally> tallies = TALLIES.computeIfAbsent(level.dimension(), k -> new Long2ObjectOpenHashMap<>());
        long key = pos.asLong();
        Tally tally = tallies.get(key);
        float total = (tally != null ? tally.damage : 0f) + damage;
        SoundType sound = state.getSoundType(level, pos, attacker);
        if (total >= hp) {
            if (tally != null) {
                tallies.remove(key);
                level.destroyBlockProgress(tally.breakerId, pos, -1);
            }
            level.destroyBlock(pos, true, attacker);
            return true;
        }
        if (tally == null) {
            if (tallies.size() >= InfestationConfig.HULL_MAX_TRACKED_BLOCKS.get()) return false;
            tally = new Tally(nextBreakerId--);
            if (nextBreakerId < -1_000_000_000) nextBreakerId = -2;
            tallies.put(key, tally);
        }
        tally.damage = total;
        tally.lastHit = level.getGameTime();
        level.destroyBlockProgress(tally.breakerId, pos, Math.min(9, (int) (total / hp * 10f)));
        level.playSound(null, pos, sound.getHitSound(), SoundSource.BLOCKS, sound.getVolume() * 0.8f, sound.getPitch() * 0.7f);
        return false;
    }

    /** Fades the tallies of blocks left alone, once a second. */
    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getGameTime() % 20 != 0) return;
        Long2ObjectMap<Tally> tallies = TALLIES.get(level.dimension());
        if (tallies == null || tallies.isEmpty()) return;
        long fade = InfestationConfig.HULL_DAMAGE_FADE_SECONDS.get() * 20L;
        long now = level.getGameTime();
        Iterator<Long2ObjectMap.Entry<Tally>> it = tallies.long2ObjectEntrySet().iterator();
        while (it.hasNext()) {
            Long2ObjectMap.Entry<Tally> entry = it.next();
            Tally tally = entry.getValue();
            BlockPos pos = BlockPos.of(entry.getLongKey());
            boolean gone = level.isLoaded(pos) && level.getBlockState(pos).isAir();
            if (gone || now - tally.lastHit > fade) {
                level.destroyBlockProgress(tally.breakerId, pos, -1);
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) TALLIES.remove(level.dimension());
    }
}
