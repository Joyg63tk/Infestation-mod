package com.joyg63tk.jginfest.client;

import com.joyg63tk.jginfest.Infestation;
import com.joyg63tk.jginfest.entity.HiveQueen;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;

/**
 * Draws the queen from geo/entity/hive_queen.geo.json with textures/entity/hive_queen.png. Her egg sack and
 * eyes glow through hive_queen_glowmask.png. Her head bone follows where she looks.
 */
public class HiveQueenRenderer extends GeoEntityRenderer<HiveQueen> {
    public HiveQueenRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(Infestation.id("hive_queen"), true));
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = 1.8f;
    }
}
