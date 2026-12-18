package com.joyg63tk.jginfest.registry;

import net.minecraft.core.particles.SimpleParticleType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.minecraft.core.particles.ParticleType;

/** The Thornreaper's custom particles. How each one moves and looks is set in client/ThornParticle. */
public final class ModParticles {
    /** Pale crescent of cut air that streams off a scythe during a cut. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> WIND_SLASH = register("wind_slash");
    /** Oak-leaf scrap torn off its camouflage. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> LEAF_SHRED = register("leaf_shred");
    /** Chitin and earth chip thrown up where a scythe strikes the ground. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> BARK_CHIP = register("bark_chip");
    /** Hive-venom droplet: mouth drool, muzzle puffs, poisoned hits. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> VENOM_MIST = register("venom_mist");
    /** Glowing ichor that splashes out when it staggers. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> ICHOR_DROP = register("ichor_drop");
    /** Ground dust rolling outward from a heavy impact. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> DUST_WAVE = register("dust_wave");
    /** Heat-haze glint while it is invisible. */
    public static final DeferredHolder<ParticleType<?>, SimpleParticleType> VEIL_SHIMMER = register("veil_shimmer");

    private static DeferredHolder<ParticleType<?>, SimpleParticleType> register(String name) {
        return ModRegistries.PARTICLE_TYPES.register(name, () -> new SimpleParticleType(false));
    }

    private ModParticles() {}

    static void init() {}
}
