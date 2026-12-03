package com.goob472.mancala.mixin;

import com.goob472.mancala.entity.SeatEntity;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla villagers have no sitting pose. When one is in a Mancala chair (the CPU player), bend its legs forward at
 * the hip and hide the long robe (it would hang straight through the seat), so it sits like a player does.
 * SeatedVillager lowers it onto the cushion, and keeps Fresh Animations' model off seated villagers.
 */
@Mixin(VillagerModel.class)
public abstract class VillagerModelMixin {
    @Shadow @Final private ModelPart root;
    @Shadow @Final private ModelPart rightLeg;
    @Shadow @Final private ModelPart leftLeg;

    @Inject(method = "setupAnim", at = @At("TAIL"))
    private void mancala$sitInChair(Entity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                    float netHeadYaw, float headPitch, CallbackInfo ci) {
        boolean seated = entity.getVehicle() instanceof SeatEntity;
        // the model is shared by every villager, so always set the robe back for the others
        root.getChild("body").getChild("jacket").visible = !seated;
        if (seated) {
            rightLeg.xRot = (float) (-Math.PI / 2);
            leftLeg.xRot = (float) (-Math.PI / 2);
            rightLeg.yRot = 0.1f;
            leftLeg.yRot = -0.1f;
        }
    }
}
