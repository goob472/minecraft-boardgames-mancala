package com.goob472.mancala.client;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.entity.SeatEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

import java.util.function.Function;

/**
 * The CPU villager sitting in its chair. VillagerModelMixin gives the vanilla model a sitting pose; this draws it
 * lower so the hips rest on the cushion. The server keeps the villager at vanilla's riding height, so every client
 * agrees on where it is, and only the drawing moves.
 */
public final class SeatedVillager {
    private SeatedVillager() {}

    /** The sitting pose bends at the hip, 12 pixels above the feet: drop it onto the cushion. */
    private static final float DROP = 0.72f;

    public static boolean isSeated(Entity e) {
        return e instanceof AbstractVillager && e.getVehicle() instanceof SeatEntity;
    }

    public static void pre(RenderLivingEvent.Pre<?, ?> e) {
        if (!isSeated(e.getEntity())) return;
        e.getPoseStack().pushPose();
        e.getPoseStack().translate(0, -DROP, 0);
    }

    public static void post(RenderLivingEvent.Post<?, ?> e) {
        if (isSeated(e.getEntity())) e.getPoseStack().popPose();
    }

    /**
     * Resource packs like Fresh Animations (through Entity Model Features) replace the villager model and have no
     * pose for sitting in a chair: the robe hangs through the seat. Ask EMF to draw seated villagers with the
     * vanilla model, which our pose fits. Called through reflection so EMF stays optional.
     */
    public static void hookEntityModelFeatures() {
        if (!ModList.get().isLoaded("entity_model_features")) return;
        try {
            Class<?> api = Class.forName("traben.entity_model_features.EMFAnimationApi");
            Function<Object, Boolean> condition = o -> o instanceof Entity en && isSeated(en);
            api.getMethod("registerVanillaModelCondition", Function.class).invoke(null, condition);
        } catch (Throwable t) {
            MancalaMod.LOGGER.warn("Couldn't tell Entity Model Features to use the vanilla model for seated villagers", t);
        }
    }
}
