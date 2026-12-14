package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.Lurker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws the Lurker from geo/entity/lurker.geo.json with its texture and glowmask (eyes). A Lurker hidden in its burrow
 * is not drawn at all (no shadow either): the burrow's trapdoor outline is all there is to see.
 */
public class LurkerRenderer extends GeoEntityRenderer<Lurker> {
    public LurkerRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Infestation.id("lurker"), false));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 0.8f;
    }

    @Override
    public boolean shouldRender(Lurker entity, Frustum frustum, double camX, double camY, double camZ) {
        return !entity.isHidden() && super.shouldRender(entity, frustum, camX, camY, camZ);
    }
}
