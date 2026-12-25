package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.GaleDarter;
import com.joyg63tk.jginfest.entity.behemoth.Down;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.model.data.EntityModelData;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/** Draws the Gale Darter from geo/entity/gale_darter.geo.json with its texture and glowmask, without the parts it lost. */
public class GaleDarterRenderer extends GeoEntityRenderer<GaleDarter> {
    public GaleDarterRenderer(EntityRendererProvider.Context context) {
        super(context, new Model());
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 3.0f;
    }

    /** The wings are clear, single-sided sheets: they need transparency, and both faces drawn. */
    @Override
    public RenderType getRenderType(GaleDarter animatable, ResourceLocation texture, @Nullable MultiBufferSource bufferSource, float partialTick) {
        return RenderType.entityTranslucent(texture);
    }

    private static final class Model extends DefaultedEntityGeoModel<GaleDarter> {
        Model() {
            super(Infestation.id("gale_darter"), false);
        }

        @Override
        public void setCustomAnimations(GaleDarter animatable, long instanceId, AnimationState<GaleDarter> state) {
            super.setCustomAnimations(animatable, instanceId, state);
            // The model is shared by every Gale Darter, so each part is set both ways every frame.
            GaleDarter.BREAKABLE.forEach((part, bone) -> {
                GeoBone b = getAnimationProcessor().getBone(bone);
                if (b != null) b.setHidden(animatable.isBroken(part));
            });
            // No animation keys "look", which sits between the neck and the head, so it is set outright.
            GeoBone look = getAnimationProcessor().getBone("look");
            EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
            if (look == null) return;
            boolean limp = data == null || animatable.isDeadOrDying() || animatable.down().compareTo(Down.TOPPLE) >= 0;
            float yaw = limp ? 0f : Mth.clamp(Mth.wrapDegrees(data.netHeadYaw()), -45f, 45f);
            float pitch = limp ? 0f : Mth.clamp(data.headPitch(), -35f, 35f);
            look.setRotY(yaw * Mth.DEG_TO_RAD);
            look.setRotX(pitch * Mth.DEG_TO_RAD);
        }
    }

    /** No vanilla tip-over on death: the death animation lays it down. */
    @Override
    protected float getDeathMaxRotation(GaleDarter animatable) {
        return 0f;
    }
}
