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
        if (event.getTarget().getTags().contains(MancalaBoardBlockEntity.CPU_TAG) || seated(event.getEntity())) event.setCanceled(true);
    }

    private static boolean isCpu(net.minecraft.world.entity.Entity e) {
        return e != null && e.getTags().contains(MancalaBoardBlockEntity.CPU_TAG);
    }

    /**
     * Nothing hurts the CPU villager while it plays: not mobs, players (creative included), fire, lava,
     * explosions, falling blocks or /kill. It goes away when its game ends or the board is broken.
     */
    @SubscribeEvent
    public static void onIncomingDamage(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (isCpu(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onKnockBack(net.neoforged.neoforge.event.entity.living.LivingKnockBackEvent event) {
        if (isCpu(event.getEntity())) event.setCanceled(true);
    }

    /** Mobs ignore it: zombies, illagers in a raid and so on never pick it as a target. */
    @SubscribeEvent
    public static void onChangeTarget(net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent event) {
        if (isCpu(event.getNewAboutToBeSetTarget())) event.setCanceled(true);
    }

    /** No turning into a witch when lightning strikes, or into a zombie villager. */
    @SubscribeEvent
    public static void onConvert(net.neoforged.neoforge.event.entity.living.LivingConversionEvent.Pre event) {
        if (isCpu(event.getEntity())) event.setCanceled(true);
    }

    /**
     * A CPU villager can't be hurt, so one whose game is gone (the world crashed mid-game, say) would stay forever.
     * Every few seconds it checks that its board still has it as the CPU, and leaves if not.
     */
    @SubscribeEvent
    public static void onEntityTick(net.neoforged.neoforge.event.tick.EntityTickEvent.Post event) {
        var e = event.getEntity();
        if (e.level().isClientSide || e.tickCount % 100 != 0 || !isCpu(e)) return;
        var data = e.getPersistentData();
        net.minecraft.core.BlockPos board;
        if (data.contains(MancalaBoardBlockEntity.CPU_BOARD_KEY)) {
            board = net.minecraft.core.BlockPos.of(data.getLong(MancalaBoardBlockEntity.CPU_BOARD_KEY));
        } else if (e.getVehicle() instanceof com.goob472.mancala.entity.SeatEntity seat
                && e.level().getBlockState(seat.getChairPos()).getBlock() instanceof com.goob472.mancala.block.MancalaChairBlock) {
            board = com.goob472.mancala.block.MancalaChairBlock.boardMain(e.level(), seat.getChairPos(), e.level().getBlockState(seat.getChairPos()));
        } else {
            board = null;
        }
        if (board != null && !e.level().isLoaded(board)) return;   // can't tell yet
        if (board == null || !(e.level().getBlockEntity(board) instanceof MancalaBoardBlockEntity be) || !be.isCpuVillager(e.getUUID())) {
            if (e.getVehicle() instanceof com.goob472.mancala.entity.SeatEntity seat) { e.stopRiding(); seat.discard(); }
            e.discard();
        }
    }

    /*
     * While seated at a board (both views), held items do nothing: no eating, bows, placing blocks or using
     * items on things, from either hand. Right-clicking the board still plays a pit. These events fire on the
     * client too, so the client doesn't start an action the server would then refuse.
     */
    private static boolean seated(net.minecraft.world.entity.player.Player p) {
        return p.getVehicle() instanceof com.goob472.mancala.entity.SeatEntity;
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (seated(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!seated(event.getEntity())) return;
        if (event.getLevel().getBlockState(event.getPos()).getBlock() instanceof com.goob472.mancala.block.MancalaBoardBlock) {
            event.setUseItem(net.neoforged.neoforge.common.util.TriState.FALSE);   // the board itself still works
        } else {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSeated(PlayerInteractEvent.EntityInteract event) {
        if (seated(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(net.minecraft.world.InteractionResult.FAIL);
        }
    }

    /** Dying or logging out while seated ends your game, the same as Leave Game. */
    @SubscribeEvent
    public static void onDeath(net.neoforged.neoforge.event.entity.living.LivingDeathEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) standUp(player);
    }

    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) standUp(player);
    }

    private static void standUp(net.minecraft.server.level.ServerPlayer player) {
        if (player.getVehicle() instanceof com.goob472.mancala.entity.SeatEntity seat) {
            seat.release(player);   // SeatEntity tells the board, which ends the game for this player
        }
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
