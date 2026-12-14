package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.Forager;
import com.joyg63tk.jginfest.entity.Grazer;
import com.joyg63tk.jginfest.entity.HiveWorker;
import com.joyg63tk.jginfest.entity.Weaver;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws a worker from geo/entity/&lt;name&gt;.geo.json with textures/entity/&lt;name&gt;.png and its glowmask. What it
 * carries is shown or hidden by bone: a Weaver's "resin_glob", a Forager's "cargo_leaf" (greens) and "cargo_crop",
 * a Grazer's honeydew beads ("honeydew_r", "honeydew_l").
 */
public class HiveWorkerRenderer<T extends HiveWorker> extends GeoEntityRenderer<T> {
    public HiveWorkerRenderer(EntityRendererProvider.Context context, String name, float shadow) {
        this(context, name, shadow, true);
    }

    /** @param turnsHead whether the model's "head" bone turns to look where the mob looks */
    public HiveWorkerRenderer(EntityRendererProvider.Context context, String name, float shadow, boolean turnsHead) {
        super(context, new Model<>(name, turnsHead));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = shadow;
    }

    private static final class Model<T extends HiveWorker> extends DefaultedEntityGeoModel<T> {
        Model(String name, boolean turnsHead) {
            super(Infestation.id(name), turnsHead);
        }

        @Override
        public void setCustomAnimations(T animatable, long instanceId, AnimationState<T> animationState) {
            super.setCustomAnimations(animatable, instanceId, animationState);
            int cargo = animatable.cargo();
            if (animatable instanceof Weaver) {
                show("resin_glob", cargo == Weaver.CARGO_RESIN);
            } else if (animatable instanceof Forager) {
                show("cargo_leaf", cargo == Forager.CARGO_LEAF);
                show("cargo_crop", cargo == Forager.CARGO_CROP);
            } else if (animatable instanceof Grazer) {
                show("honeydew_r", cargo == Grazer.CARGO_HONEYDEW);
                show("honeydew_l", cargo == Grazer.CARGO_HONEYDEW);
            }
        }

        private void show(String name, boolean visible) {
            var bone = getAnimationProcessor().getBone(name);
            if (bone != null) bone.setHidden(!visible);
        }
    }
}
