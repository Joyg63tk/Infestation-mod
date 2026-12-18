package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.registry.ModParticles;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RegisterParticleProvidersEvent;

/**
 * The Thornreaper's particles. They share one class; a {@link Style} per particle type sets how long it lives, how
 * it falls, drifts and grows, and whether it glows. Frames of a sprite set play from the first to the last over its
 * life.
 */
public class ThornParticle extends TextureSheetParticle {
    /** lifetime in ticks, gravity, friction, size, growth over life (1 = none), glows, spins. */
    record Style(int life, float gravity, float friction, float size, float grow, boolean glow, boolean spin, float alpha) {}

    static final Style WIND = new Style(5, 0f, 0.6f, 0.9f, 1.2f, false, false, 0.85f);
    static final Style LEAF = new Style(28, 0.04f, 0.92f, 0.35f, 1f, false, true, 1f);
    static final Style CHIP = new Style(20, 0.9f, 0.96f, 0.25f, 1f, false, true, 1f);
    static final Style VENOM = new Style(16, -0.01f, 0.88f, 0.3f, 1.6f, true, false, 0.9f);
    static final Style ICHOR = new Style(22, 0.8f, 0.97f, 0.25f, 1f, true, false, 1f);
    static final Style DUST = new Style(14, 0f, 0.82f, 0.8f, 2.2f, false, false, 0.8f);
    static final Style SHIMMER = new Style(10, -0.02f, 0.9f, 0.25f, 1f, false, false, 0.7f);

    private final SpriteSet sprites;
    private final Style style;
    private final float size0;
    private final float spinSpeed;

    ThornParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz, SpriteSet sprites, Style style) {
        super(level, x, y, z, dx, dy, dz);
        this.sprites = sprites;
        this.style = style;
        this.xd = dx;
        this.yd = dy;
        this.zd = dz;
        this.gravity = style.gravity();
        this.friction = style.friction();
        this.lifetime = Math.max(2, (int) (style.life() * (0.8f + random.nextFloat() * 0.4f)));
        this.size0 = style.size() * (0.8f + random.nextFloat() * 0.4f);
        this.quadSize = size0;
        this.alpha = style.alpha();
        this.hasPhysics = style.gravity() > 0.1f;
        this.spinSpeed = style.spin() ? (random.nextFloat() - 0.5f) * 0.4f : 0f;
        this.roll = style.spin() ? random.nextFloat() * Mth.TWO_PI : 0f;
        this.oRoll = roll;
        if (variants()) pickSprite(sprites);
        else setSpriteFromAge(sprites);
    }

    /** Leaves and chips: their sprites are look-alike variants, picked once, not frames. */
    private boolean variants() {
        return style == LEAF || style == CHIP;
    }

    @Override
    public void tick() {
        super.tick();
        if (removed) return;
        float u = (float) age / lifetime;
        quadSize = size0 * (1f + (style.grow() - 1f) * u);
        if (style.grow() != 1f || style == WIND) alpha = style.alpha() * (1f - u * u);
        oRoll = roll;
        roll += spinSpeed;
        if (onGround && spinSpeed != 0) xd = zd = 0;
        if (!variants()) setSpriteFromAge(sprites);
    }

    @Override
    protected int getLightColor(float partialTick) {
        return style.glow() ? 0xF000F0 : super.getLightColor(partialTick);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    private record Provider(SpriteSet sprites, Style style) implements ParticleProvider<SimpleParticleType> {
        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            return new ThornParticle(level, x, y, z, dx, dy, dz, sprites, style);
        }
    }

    static void register(RegisterParticleProvidersEvent event) {
        event.registerSpriteSet(ModParticles.WIND_SLASH.get(), s -> new Provider(s, WIND));
        event.registerSpriteSet(ModParticles.LEAF_SHRED.get(), s -> new Provider(s, LEAF));
        event.registerSpriteSet(ModParticles.BARK_CHIP.get(), s -> new Provider(s, CHIP));
        event.registerSpriteSet(ModParticles.VENOM_MIST.get(), s -> new Provider(s, VENOM));
        event.registerSpriteSet(ModParticles.ICHOR_DROP.get(), s -> new Provider(s, ICHOR));
        event.registerSpriteSet(ModParticles.DUST_WAVE.get(), s -> new Provider(s, DUST));
        event.registerSpriteSet(ModParticles.VEIL_SHIMMER.get(), s -> new Provider(s, SHIMMER));
    }
}
