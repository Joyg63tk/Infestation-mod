package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.Thornreaper;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.data.EntityModelData;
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
        super(context, new Model());
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 3.0f;
    }

    /**
     * The model, with the head turned towards what it looks at. The turn is added on top of the animation's own head
     * moves (GeckoLib's built-in head turn would overwrite them).
     */
    private static final class Model extends DefaultedEntityGeoModel<Thornreaper> {
        Model() {
            super(Infestation.id("thornreaper"), false);
        }

        @Override
        public void setCustomAnimations(Thornreaper animatable, long instanceId, AnimationState<Thornreaper> state) {
            super.setCustomAnimations(animatable, instanceId, state);
            // "look" sits between the prothorax and the head and no animation keys it, so it is set outright
            // every frame (never added to), and the animated head turn rides on top of it.
            GeoBone look = getAnimationProcessor().getBone("look");
            EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (look == null) return;
            // With nothing to look at, the look control turns the head back to the body, so this rests at 0 (forward).
            float yaw = data == null ? 0f : Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -50f, 50f);
            float pitch = data == null ? 0f : Mth.clamp(data.headPitch(), -35f, 35f);
            look.setRotY(yaw * Mth.DEG_TO_RAD);
            look.setRotX(pitch * Mth.DEG_TO_RAD);
        }
    }

    /** No vanilla tip-over on death: the death animation lays it down. */
    @Override
    protected float getDeathMaxRotation(Thornreaper animatable) {
        return 0f;
    }

    @Override
    public boolean shouldRender(Thornreaper entity, Frustum frustum, double camX, double camY, double camZ) {
        return !entity.isVeiled() && !entity.isBuried() && super.shouldRender(entity, frustum, camX, camY, camZ);
    }
}
