package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.Swarmling;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws the Swarmling from geo/entity/swarmling.geo.json with its texture and glowmask. The model is built at 1.4x
 * for detail and drawn at 0.7, about a block long.
 */
public class SwarmlingRenderer extends GeoEntityRenderer<Swarmling> {
    public SwarmlingRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Infestation.id("swarmling"), false));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        withScale(0.7f);
        this.shadowRadius = 0.3f;
    }
}
