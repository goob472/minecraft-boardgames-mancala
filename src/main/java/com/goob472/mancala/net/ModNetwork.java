package com.goob472.mancala.net;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.blockentity.MancalaBoardBlockEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ModNetwork {
    private ModNetwork() {}

    /** Client -> server: a button press or pit click at a board. */
    public record Action(BlockPos pos, int action, int arg) implements CustomPacketPayload {
        public static final Type<Action> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MancalaMod.MODID, "action"));
        public static final StreamCodec<ByteBuf, Action> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Action::pos, ByteBufCodecs.VAR_INT, Action::action, ByteBufCodecs.VAR_INT, Action::arg, Action::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server -> client: you joined this board, switch to the board view. */
    public record OpenView(BlockPos pos, boolean spectate) implements CustomPacketPayload {
        public static final Type<OpenView> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MancalaMod.MODID, "open_view"));
        public static final StreamCodec<ByteBuf, OpenView> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, OpenView::pos, ByteBufCodecs.BOOL, OpenView::spectate, OpenView::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(Action.TYPE, Action.CODEC, (msg, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer sp && sp.level().isLoaded(msg.pos())
                    && sp.level().getBlockEntity(msg.pos()) instanceof MancalaBoardBlockEntity be) {
                be.handleAction(sp, msg.action(), msg.arg());
            }
        }));
        r.playToClient(OpenView.TYPE, OpenView.CODEC, (msg, ctx) -> ctx.enqueueWork(() -> ClientHooks.openView(msg.pos(), msg.spectate())));
    }

    public static void openView(ServerPlayer player, BlockPos main, boolean spectate) {
        PacketDistributor.sendToPlayer(player, new OpenView(main, spectate));
    }

    public static void send(BlockPos pos, int action, int arg) {
        PacketDistributor.sendToServer(new Action(pos, action, arg));
    }

    /** Indirection so the dedicated server never loads client classes. */
    static final class ClientHooks {
        static void openView(BlockPos pos, boolean spectate) {
            com.goob472.mancala.client.BoardView.enter(pos, spectate);
        }
    }
}
