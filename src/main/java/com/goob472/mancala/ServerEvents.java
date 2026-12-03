package com.goob472.mancala;

import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

public final class ServerEvents {
    private ServerEvents() {}

    /** The CPU villager is a game piece: no trading, no head-shaking. */
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getTarget().getTags().contains(MancalaBoardBlockEntity.CPU_TAG)) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getTarget().getTags().contains(MancalaBoardBlockEntity.CPU_TAG)) event.setCanceled(true);
    }

    /** Sneaking doesn't get you out of a Mancala chair: the Leave Game button does. */
    @SubscribeEvent
    public static void onDismount(net.neoforged.neoforge.event.entity.EntityMountEvent event) {
        if (event.isDismounting() && !event.getLevel().isClientSide()
                && event.getEntityBeingMounted() instanceof com.goob472.mancala.entity.SeatEntity seat && !seat.isReleasing()
                && event.getEntityMounting() instanceof net.minecraft.world.entity.player.Player player && player.isShiftKeyDown()) {
            event.setCanceled(true);
        }
    }
}
