package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.Thornreaper;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws the Thornreaper from geo/entity/thornreaper.geo.json with its texture and glowmask (eyes, wing veins). While
 * it is invisible or buried it is not drawn at all: an invisible one shows only as a shimmer (particles), a buried one
 * only as its burrow block.
 */
public class ThornreaperRenderer extends GeoEntityRenderer<Thornreaper> {
    public ThornreaperRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Infestation.id("thornreaper"), false));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 3.0f;
    }

    @Override
    public boolean shouldRender(Thornreaper entity, Frustum frustum, double camX, double camY, double camZ) {
        return !entity.isVeiled() && !entity.isBuried() && super.shouldRender(entity, frustum, camX, camY, camZ);
    }
}
