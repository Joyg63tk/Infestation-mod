package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.Spitter;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws the Spitter from geo/entity/spitter.geo.json with its texture and glowmask (eyes, acid gland and veins).
 * The head does not turn to look: the body turns to aim, and the pose comes from the animations only.
 */
public class SpitterRenderer extends GeoEntityRenderer<Spitter> {
    public SpitterRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Infestation.id("spitter"), false));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 0.9f;
    }
}
