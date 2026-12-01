package com.goob472.mancala.mixin;

import com.goob472.mancala.entity.SeatEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Anyone sitting in a chair (players and the CPU villager) is drawn without held items in either hand. */
@Mixin(ItemInHandLayer.class)
public abstract class ItemInHandLayerMixin {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void mancala$hideWhileSeated(PoseStack pose, MultiBufferSource buffer, int light, LivingEntity entity,
                                         float a, float b, float c, float d, float e, float f, CallbackInfo ci) {
        if (entity.getVehicle() instanceof SeatEntity) ci.cancel();
    }
}
