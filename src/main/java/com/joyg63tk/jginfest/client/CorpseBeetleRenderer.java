package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.CorpseBeetle;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws the Corpse Beetle from geo/entity/corpse_beetle.geo.json with its texture and glowmask (eyes, shell seam).
 * The head does not turn to look: its pose comes from the animations only, so the jaws never dip into the floor.
 */
public class CorpseBeetleRenderer extends GeoEntityRenderer<CorpseBeetle> {
    public CorpseBeetleRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Infestation.id("corpse_beetle"), false));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 1.0f;
    }
}
