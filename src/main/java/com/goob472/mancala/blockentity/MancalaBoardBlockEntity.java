package com.goob472.mancala.blockentity;

import com.goob472.mancala.MancalaMod;
import com.goob472.mancala.block.MancalaBoardBlock;
import com.goob472.mancala.block.MancalaChairBlock;
import com.goob472.mancala.entity.SeatEntity;
import com.goob472.mancala.game.BoardGeometry;
import com.goob472.mancala.game.MancalaRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** Holds and runs one game of mancala. Only the MAIN half's block entity is used. */
public class MancalaBoardBlockEntity extends BlockEntity {
    public static final String CPU_TAG = "mancala_cpu";
    /** Absolute ceiling for the bet selector; the real cap comes from the server setting (betCap). */
    public static final int MAX_BET = 15;

    public enum Phase { WAITING, BETTING, PLAYING, FINISHED, CANCELLED }

    // actions sent by clients
    public static final int A_MOVE = 0, A_PLAY_CPU = 1, A_PROPOSE = 2, A_ACCEPT = 3, A_DECLINE = 4, A_NEW_GAME = 5, A_LEAVE = 6;


    // ---- synced state
    public final int[] pits = new int[MancalaRules.SLOTS];
    /**
     * The color of every marble, per slot, in the order they were dropped there (index into the marble palette).
     * Marbles keep their color as they are picked up, sown, captured and swept, so the board never reshuffles colors.
     * Always the same length as {@link #pits}; {@link #handColors} holds the marbles being carried while sowing.
     */
    public final java.util.List<java.util.List<Byte>> colors = new java.util.ArrayList<>();
    public final java.util.List<Byte> handColors = new java.util.ArrayList<>();
    public static final int PALETTE = 8;
    public Phase phase = Phase.WAITING;
    public final UUID[] players = new UUID[2];
    public final String[] names = {"", ""};
    public int cpuSide = -1;
    public int firstPlayer = 0, turn = 0;
    public int proposedBet = -1;      // waiting for the other player to accept
    public int bet = 0;               // amount each player put in
    public int currency = 0;          // 0 = emeralds, 1 = diamonds
    public int betCap = 5;            // most each player may bet (0 = betting off), from the server settings
    public int sowTicks = 6;          // ticks between marbles, from the server settings (clients animate with it)
    public final int[] emeralds = new int[2], diamonds = new int[2];
    public int winner = -1;           // 0, 1, or 2 for a draw
    public int hand = 0, cursor = -1; // marbles being sown and the slot they hover over
    public String eventKey = "";
    public int eventArg = 0;
    public long eventTime = 0;

    // ---- server only
    private UUID cpuVillager;
    private int animTimer, cpuTimer;
    private boolean landPending;
    private final int[] away = new int[2];

    public MancalaBoardBlockEntity(BlockPos pos, BlockState state) {
        super(MancalaMod.BOARD_BE.get(), pos, state);
        resetBoard();
    }

    /** Four marbles in every pit, each pit a mix of colors (random per game, fixed while it lasts). */
    private void resetBoard() {
        MancalaRules.reset(pits);
        colors.clear();
        handColors.clear();
        for (int slot = 0; slot < MancalaRules.SLOTS; slot++) {
            java.util.List<Byte> list = new java.util.ArrayList<>();
            int start = level != null ? level.random.nextInt(PALETTE) : slot * 3;
            for (int k = 0; k < pits[slot]; k++) list.add((byte) ((start + k * 3) % PALETTE));
            colors.add(list);
        }
    }

    /** Makes the color lists match the counts (after loading old saves, or counts changed by a command). */
    private void fixColors() {
        while (colors.size() < MancalaRules.SLOTS) colors.add(new java.util.ArrayList<>());
        for (int slot = 0; slot < MancalaRules.SLOTS; slot++) {
            java.util.List<Byte> list = colors.get(slot);
            while (list.size() > pits[slot]) list.remove(list.size() - 1);
            while (list.size() < pits[slot]) list.add((byte) ((slot * 3 + list.size() * 5) % PALETTE));
        }
        while (handColors.size() > hand) handColors.remove(handColors.size() - 1);
        while (handColors.size() < hand) handColors.add((byte) ((handColors.size() * 3 + 1) % PALETTE));
    }

    /** Moves every marble (with its color) from one slot to another. */
    private void moveAll(int from, int to) {
        colors.get(to).addAll(colors.get(from));
        colors.get(from).clear();
    }

    public Direction facing() { return getBlockState().getValue(MancalaBoardBlock.FACING); }
    public boolean isCpu() { return cpuSide >= 0; }
    public boolean animating() { return cursor >= 0; }
    public Item currencyItem() { return currency == 1 ? Items.DIAMOND : Items.EMERALD; }

    public int sideOf(UUID id) {
        if (id == null) return -1;
        if (id.equals(players[0])) return 0;
        if (id.equals(players[1])) return 1;
        return -1;
    }

    public boolean hasPlayer(int side) { return players[side] != null || cpuSide == side; }

    public int maxBet(int cur) {
        int[] c = cur == 1 ? diamonds : emeralds;
        return Math.max(0, Math.min(betCap, Math.min(c[0], c[1])));
    }

    // ------------------------------------------------------------------ joining
    /**
     * A player got up from their chair. Before a game starts (or after it ends) that frees the seat; during a bet or a
     * game they stay in it and can sit back down (the away timeout covers anyone who wanders off).
     */
    /**
     * The player is out of their chair, however it happened: Leave Game, death, logging out, a teleport, the
     * chair breaking. That ends their part in the game: a game in progress is forfeited, bets before it starts are
     * returned, and a CPU opponent leaves with them.
     */
    public void onStoodUp(ServerPlayer player) {
        int side = sideOf(player.getUUID());
        if (side >= 0) leave(side, true);
    }

    /** True if a new player could take this side right now (no game running, seat free, not the CPU's). */
    public boolean canJoin(int side) {
        return phase != Phase.BETTING && phase != Phase.PLAYING && players[side] == null && cpuSide != side;
    }

    public boolean join(ServerPlayer player, int side) {
        int current = sideOf(player.getUUID());
        if (current == side) return true;
        boolean inGame = phase == Phase.BETTING || phase == Phase.PLAYING;
        if (inGame) {
            if (current < 0) player.displayClientMessage(Component.translatable("message.mancala.in_progress"), true);
            else player.displayClientMessage(Component.translatable("message.mancala.wrong_seat"), true);
            return false;
        }
        if (cpuSide == side || players[side] != null) {
            player.displayClientMessage(Component.translatable("message.mancala.side_taken", cpuSide == side ? "CPU" : names[side]), true);
            return false;
        }
        if (current >= 0) { players[current] = null; names[current] = ""; }
        players[side] = player.getUUID();
        names[side] = player.getGameProfile().getName();
        away[side] = 0;
        rosterChanged();
        return true;
    }

    private void rosterChanged() {
        if (hasPlayer(0) && hasPlayer(1)) startGame();
        else {
            phase = Phase.WAITING;
            resetBoard();
            winner = -1;
            sync();
        }
    }

    private void loadSettings() {
        betCap = com.goob472.mancala.MancalaConfig.ALLOW_BETS.get() ? com.goob472.mancala.MancalaConfig.MAX_BET.get() : 0;
        sowTicks = com.goob472.mancala.MancalaConfig.SOW_TICKS.get();
    }

    private void startGame() {
        loadSettings();
        resetBoard();
        winner = -1;
        hand = 0;
        cursor = -1;
        bet = 0;
        proposedBet = -1;
        firstPlayer = level.random.nextInt(2);
        turn = firstPlayer;
        cpuTimer = 0;
        setEvent("event.mancala.first", firstPlayer);
        if (isCpu()) {
            phase = Phase.PLAYING;
        } else {
            refreshWallets();
            phase = (maxBet(0) == 0 && maxBet(1) == 0) ? Phase.PLAYING : Phase.BETTING;
        }
        sound(SoundEvents.NOTE_BLOCK_BELL.value(), 0.7f, 1.2f);
        if (phase == Phase.PLAYING) cueTurn();
        sync();
    }

    private void refreshWallets() {
        for (int s = 0; s < 2; s++) {
            ServerPlayer p = online(s);
            emeralds[s] = p == null ? 0 : p.getInventory().countItem(Items.EMERALD);
            diamonds[s] = p == null ? 0 : p.getInventory().countItem(Items.DIAMOND);
        }
    }

    // ------------------------------------------------------------------ actions
    public void handleAction(ServerPlayer player, int action, int arg) {
        if (player.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 10 * 10) return;
        int side = sideOf(player.getUUID());
        switch (action) {
            case A_MOVE -> tryMove(player, arg);
            case A_PLAY_CPU -> {
                if (side < 0 || phase != Phase.WAITING || hasPlayer(1 - side)) return;
                spawnCpu(1 - side);
            }
            case A_PROPOSE -> {
                if (phase != Phase.BETTING || side != firstPlayer || proposedBet >= 0) return;
                int cur = (arg >> 4) == 1 ? 1 : 0;
                refreshWallets();
                int amount = Math.max(0, Math.min(arg & 15, maxBet(cur)));
                currency = cur;
                if (amount == 0) {
                    phase = Phase.PLAYING;
                    cueTurn();
                    setEvent("event.mancala.no_bet", 0);
                } else {
                    proposedBet = amount;
                    sound(SoundEvents.BOOK_PAGE_TURN, 1.0f, 1.0f);
                }
                sync();
            }
            case A_ACCEPT -> {
                if (phase != Phase.BETTING || proposedBet <= 0 || side != 1 - firstPlayer) return;
                refreshWallets();
                int amount = Math.min(proposedBet, maxBet(currency));
                ServerPlayer a = online(0), b = online(1);
                if (amount > 0 && a != null && b != null) {
                    take(a, amount);
                    take(b, amount);
                    bet = amount;
                    sound(SoundEvents.AMETHYST_CLUSTER_PLACE, 0.8f, 1.4f);
                }
                proposedBet = -1;
                phase = Phase.PLAYING;
                cueTurn();
                setEvent(bet > 0 ? "event.mancala.bet_on" : "event.mancala.no_bet", bet);
                sync();
            }
            case A_DECLINE -> {
                if (phase != Phase.BETTING || side != 1 - firstPlayer) return;
                proposedBet = -1;
                phase = Phase.CANCELLED;
                setEvent("event.mancala.declined", side);
                sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.8f);
                sync();
            }
            case A_NEW_GAME -> {
                if (side < 0 || (phase != Phase.FINISHED && phase != Phase.CANCELLED)) return;
                rosterChanged();
            }
            case A_LEAVE -> {
                if (side >= 0) leave(side, true);
                // Leave Game is the only way out of a chair
                if (player.getVehicle() instanceof SeatEntity seat) seat.release(player);
            }
            default -> {}
        }
    }

    private void leave(int side, boolean voluntary) {
        // Mid-game, leaving (or being away too long) forfeits: the other player wins and takes any bet.
        // Before the game starts (or against the CPU), nothing is lost and any bet is returned.
        boolean forfeit = phase == Phase.PLAYING && !isCpu();
        if (forfeit) {
            finish(1 - side, voluntary ? "event.mancala.forfeit" : "event.mancala.forfeit_away");
        } else if (phase == Phase.PLAYING || phase == Phase.BETTING) {
            refund();
        }
        players[side] = null;
        if (phase != Phase.FINISHED) names[side] = ""; // keep the name on the result screen after a forfeit
        if (isCpu()) removeCpu();
        if (phase != Phase.FINISHED) {
            phase = Phase.WAITING;
            resetBoard();
            cursor = -1;
            hand = 0;
        }
        if (!voluntary) {
            if (!forfeit) setEvent("event.mancala.abandoned", side);
            sound(SoundEvents.NOTE_BLOCK_BASS.value(), 0.7f, 0.7f);
        } else {
            sound(SoundEvents.WOOD_STEP, 0.8f, 0.8f);   // pushing the chair back
        }
        sync();
    }

    public void tryMove(ServerPlayer player, int slot) {
        int side = sideOf(player.getUUID());
        if (side < 0 || phase != Phase.PLAYING || isCpu() && side == cpuSide) return;
        if (animating() || turn != side || !MancalaRules.isLegal(pits, side, slot)) {
            // Not your turn, an empty pit or the other player's pit: a quiet "no" just for you.
            player.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.4f, 0.6f);
            return;
        }
        startMove(slot);
    }

    /** A soft cue to the player whose turn just started (the CPU doesn't need one). */
    private void cueTurn() {
        if (isCpu() && turn == cpuSide) return;
        ServerPlayer p = online(turn);
        if (p != null) p.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 0.5f, 1.2f);
    }

    private void startMove(int slot) {
        fixColors();
        hand = pits[slot];
        pits[slot] = 0;
        handColors.clear();
        handColors.addAll(colors.get(slot));
        colors.get(slot).clear();
        cursor = slot;
        animTimer = sowTicks + 2;
        landPending = false;
        sound(SoundEvents.ITEM_PICKUP, 0.4f, 1.5f);
        sync();
    }

    // ------------------------------------------------------------------ tick
    public void serverTick() {
        if (level == null) return;
        if (phase == Phase.PLAYING) {
            if (animating()) {
                if (--animTimer <= 0) sowOne();
            } else if (isCpu() && turn == cpuSide) {
                if (++cpuTimer >= com.goob472.mancala.MancalaConfig.CPU_THINK_TICKS.get()) {
                    cpuTimer = 0;
                    int move = MancalaRules.bestMove(pits, cpuSide, com.goob472.mancala.MancalaConfig.CPU_DEPTH.get());
                    if (move >= 0) startMove(move);
                }
            }
        }
        if ((phase == Phase.BETTING || phase == Phase.PLAYING) && level.getGameTime() % 20 == 0) {
            if (phase == Phase.BETTING) { refreshWallets(); sync(); }
            for (int s = 0; s < 2; s++) {
                if (players[s] == null) continue;
                ServerPlayer p = online(s);
                boolean gone = p == null || p.distanceToSqr(Vec3.atCenterOf(worldPosition)) > 24 * 24;
                away[s] = gone ? away[s] + 20 : 0;
                if (away[s] >= com.goob472.mancala.MancalaConfig.AWAY_SECONDS.get() * 20) {
                    away[s] = 0;
                    leave(s, false);
                    return;
                }
            }
        }
        if (isCpu() && level.getGameTime() % 40 == 0) keepCpuSeated();
    }

    private void sowOne() {
        // Clients animate each drop over one step, so the marble dropped last step lands now: play its sound.
        // A marble landing in a store sounds a little deeper than one landing in a pit.
        if (landPending) sound(SoundEvents.AMETHYST_BLOCK_HIT, 0.7f, MancalaRules.isStore(cursor) ? 0.9f : 1.3f + level.random.nextFloat() * 0.4f);
        landPending = false;
        if (hand > 0) {
            cursor = MancalaRules.next(cursor, turn);
            pits[cursor]++;
            hand--;
            colors.get(cursor).add(handColors.isEmpty() ? (byte) 0 : handColors.remove(0));
            landPending = true;
            // Even after the last marble, keep the cursor one more step so clients can animate its drop.
            animTimer = sowTicks;
            sync();
            return;
        }
        int last = cursor;
        cursor = -1;
        int storeBefore = pits[MancalaRules.storeOf(turn)];
        MancalaRules.Result r = MancalaRules.resolveLast(pits, turn, last);
        if (r == MancalaRules.Result.CAPTURE) {
            moveAll(last, MancalaRules.storeOf(turn));
            moveAll(MancalaRules.opposite(last), MancalaRules.storeOf(turn));
        }
        if (r == MancalaRules.Result.EXTRA_TURN) {
            setEvent("event.mancala.extra_turn", turn);
            sound(SoundEvents.NOTE_BLOCK_CHIME.value(), 0.8f, 1.5f);
        } else if (r == MancalaRules.Result.CAPTURE) {
            // arg packs the side (bit 0) and how many marbles went to the store
            setEvent("event.mancala.capture", turn | ((pits[MancalaRules.storeOf(turn)] - storeBefore) << 1));
            sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 1.2f);
        }
        if (MancalaRules.isOver(pits)) {
            for (int i = 0; i < MancalaRules.SLOTS; i++) {
                if (!MancalaRules.isStore(i)) moveAll(i, MancalaRules.storeOf(MancalaRules.ownerOf(i)));
            }
            MancalaRules.sweep(pits);
            int a = pits[MancalaRules.STORE_0], b = pits[MancalaRules.STORE_1];
            finish(a > b ? 0 : b > a ? 1 : 2, null);
        } else if (r != MancalaRules.Result.EXTRA_TURN) {
            turn = 1 - turn;
            cueTurn();
        }
        cpuTimer = 0;
        sync();
    }

    private void finish(int win, String reason) {
        winner = win;
        phase = Phase.FINISHED;
        cursor = -1;
        hand = 0;
        if (bet > 0) {
            if (win == 2) { give(0, bet); give(1, bet); }
            else give(win, bet * 2);
        }
        if (reason != null) setEvent(reason, win);
        else setEvent(win == 2 ? "event.mancala.draw" : "event.mancala.win", win);
        sound(win == 2 ? SoundEvents.NOTE_BLOCK_BASS.value() : SoundEvents.PLAYER_LEVELUP, 0.8f, 1.0f);
        sync();
    }

    // ------------------------------------------------------------------ bets
    private void take(ServerPlayer p, int amount) {
        Item item = currencyItem();
        p.getInventory().clearOrCountMatchingItems(s -> s.is(item), amount, p.inventoryMenu.getCraftSlots());
        p.inventoryMenu.broadcastChanges();
    }

    private void give(int side, int amount) {
        if (amount <= 0) return;
        ItemStack stack = new ItemStack(currencyItem(), amount);
        ServerPlayer p = online(side);
        if (p != null) p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6f, 1.0f);
        if (p != null && p.getInventory().add(stack)) {
            p.inventoryMenu.broadcastChanges();
            return;
        }
        if (!stack.isEmpty() && level != null) {
            Vec3 c = Vec3.atCenterOf(worldPosition).add(0, 0.3, 0);
            level.addFreshEntity(new ItemEntity(level, c.x, c.y, c.z, stack));
        }
    }

    private void refund() {
        if (bet > 0) { give(0, bet); give(1, bet); }
        bet = 0;
    }

    /** Called by the block when the board is broken. */
    public void onBoardRemoved() {
        if (phase == Phase.PLAYING || phase == Phase.BETTING) refund();
        removeCpu();
    }

    // ------------------------------------------------------------------ CPU villager
    private void spawnCpu(int side) {
        if (!(level instanceof ServerLevel sl)) return;
        Villager v = EntityType.VILLAGER.create(sl);
        if (v == null) return;
        BlockPos chair = BoardGeometry.chairPos(worldPosition, facing(), side);
        Direction look = side == 0 ? facing() : facing().getOpposite();
        Vec3 at = Vec3.atBottomCenterOf(chair);
        v.moveTo(at.x, at.y, at.z, look.toYRot(), 0);
        v.setNoAi(true);
        v.setSilent(true);
        v.setInvulnerable(true);
        v.setPersistenceRequired();
        v.addTag(CPU_TAG);
        v.getPersistentData().putLong(CPU_BOARD_KEY, worldPosition.asLong());
        v.setCustomName(Component.translatable("entity.mancala.cpu"));
        v.setCustomNameVisible(false);
        v.finalizeSpawn(sl, sl.getCurrentDifficultyAt(chair), MobSpawnType.MOB_SUMMONED, null);
        v.setSilent(true);
        sl.addFreshEntity(v);
        cpuVillager = v.getUUID();
        cpuSide = side;
        names[side] = "CPU";
        seatCpu(v);
        rosterChanged();
    }

    private void seatCpu(Villager v) {
        BlockPos chair = BoardGeometry.chairPos(worldPosition, facing(), cpuSide);
        BlockState cs = level.getBlockState(chair);
        if (cs.getBlock() instanceof MancalaChairBlock) {
            SeatEntity seat = SeatEntity.create(level, chair, cs);
            level.addFreshEntity(seat);
            v.startRiding(seat, true);
        }
        Direction look = cpuSide == 0 ? facing() : facing().getOpposite();
        v.setYRot(look.toYRot());
        v.setYHeadRot(look.toYRot());
        v.setYBodyRot(look.toYRot());
        level.playSound(null, chair, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.6f, 1.2f);   // the CPU pulls up its chair
    }

    /** Where a CPU villager remembers its board, so one left behind (crash, lost save) can clean itself up. */
    public static final String CPU_BOARD_KEY = "mancala_board";

    public boolean isCpuVillager(java.util.UUID id) {
        return id.equals(cpuVillager);
    }

    private void keepCpuSeated() {
        if (!(level instanceof ServerLevel sl) || cpuVillager == null) return;
        Entity e = sl.getEntity(cpuVillager);
        if (e instanceof Villager v) {
            if (v.getVehicle() == null) seatCpu(v);
            v.clearFire();              // fire can't hurt it (ServerEvents), so don't leave it burning either
            v.removeAllEffects();
        } else if (e == null && sl.isPositionEntityTicking(worldPosition)) {
            // Villager is gone (removed by another mod or a command): end the CPU game.
            cpuSide = -1;
            cpuVillager = null;
            for (int s = 0; s < 2; s++) if (players[s] == null) names[s] = "";
            if (phase == Phase.PLAYING) phase = Phase.CANCELLED;
            sync();
        }
    }

    private void removeCpu() {
        if (level instanceof ServerLevel sl && cpuVillager != null) {
            Entity e = sl.getEntity(cpuVillager);
            if (e != null) {
                Entity seat = e.getVehicle();
                e.stopRiding();
                e.discard();
                if (seat != null) seat.discard();
            }
        }
        if (cpuSide >= 0) names[cpuSide] = "";
        cpuSide = -1;
        cpuVillager = null;
    }

    // ------------------------------------------------------------------ helpers
    private ServerPlayer online(int side) {
        if (players[side] == null || !(level instanceof ServerLevel sl)) return null;
        return sl.getServer().getPlayerList().getPlayer(players[side]);
    }

    private void setEvent(String key, int arg) {
        eventKey = key;
        eventArg = arg;
        eventTime = level == null ? 0 : level.getGameTime();
    }

    private void sound(SoundEvent s, float vol, float pitch) {
        if (level != null) level.playSound(null, worldPosition, s, SoundSource.BLOCKS, vol, pitch);
    }

    private void sync() {
        fixColors();
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    // ------------------------------------------------------------------ save / sync
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        writeState(tag);
        if (cpuVillager != null) tag.putUUID("CpuVillager", cpuVillager);
    }

    private void writeState(CompoundTag tag) {
        tag.putIntArray("Pits", pits);
        net.minecraft.nbt.ListTag colorTag = new net.minecraft.nbt.ListTag();
        for (java.util.List<Byte> list : colors) colorTag.add(new net.minecraft.nbt.ByteArrayTag(toBytes(list)));
        tag.put("Colors", colorTag);
        tag.putByteArray("HandColors", toBytes(handColors));
        tag.putString("Phase", phase.name());
        for (int s = 0; s < 2; s++) {
            if (players[s] != null) tag.putUUID("P" + s, players[s]);
            tag.putString("N" + s, names[s]);
        }
        tag.putInt("Cpu", cpuSide);
        tag.putInt("First", firstPlayer);
        tag.putInt("Turn", turn);
        tag.putInt("Proposed", proposedBet);
        tag.putInt("Bet", bet);
        tag.putInt("BetCap", betCap);
        tag.putInt("SowTicks", sowTicks);
        tag.putInt("Currency", currency);
        tag.putIntArray("Em", emeralds);
        tag.putIntArray("Di", diamonds);
        tag.putInt("Winner", winner);
        tag.putInt("Hand", hand);
        tag.putInt("Cursor", cursor);
        tag.putString("Ev", eventKey);
        tag.putInt("EvArg", eventArg);
        tag.putLong("EvTime", eventTime);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        int[] p = tag.getIntArray("Pits");
        if (p.length == MancalaRules.SLOTS) System.arraycopy(p, 0, pits, 0, p.length);
        colors.clear();
        net.minecraft.nbt.ListTag colorTag = tag.getList("Colors", net.minecraft.nbt.Tag.TAG_BYTE_ARRAY);
        for (int i = 0; i < colorTag.size(); i++) colors.add(fromBytes(((net.minecraft.nbt.ByteArrayTag) colorTag.get(i)).getAsByteArray()));
        handColors.clear();
        handColors.addAll(fromBytes(tag.getByteArray("HandColors")));
        try { phase = Phase.valueOf(tag.getString("Phase")); } catch (IllegalArgumentException e) { phase = Phase.WAITING; }
        for (int s = 0; s < 2; s++) {
            players[s] = tag.hasUUID("P" + s) ? tag.getUUID("P" + s) : null;
            names[s] = tag.getString("N" + s);
        }
        cpuSide = tag.contains("Cpu") ? tag.getInt("Cpu") : -1;
        firstPlayer = tag.getInt("First");
        turn = tag.getInt("Turn");
        proposedBet = tag.contains("Proposed") ? tag.getInt("Proposed") : -1;
        bet = tag.getInt("Bet");
        if (tag.contains("BetCap")) betCap = tag.getInt("BetCap");
        if (tag.contains("SowTicks")) sowTicks = tag.getInt("SowTicks");
        currency = tag.getInt("Currency");
        int[] em = tag.getIntArray("Em"), di = tag.getIntArray("Di");
        if (em.length == 2) System.arraycopy(em, 0, emeralds, 0, 2);
        if (di.length == 2) System.arraycopy(di, 0, diamonds, 0, 2);
        winner = tag.contains("Winner") ? tag.getInt("Winner") : -1;
        hand = tag.getInt("Hand");
        cursor = tag.contains("Cursor") ? tag.getInt("Cursor") : -1;
        eventKey = tag.getString("Ev");
        eventArg = tag.getInt("EvArg");
        eventTime = tag.getLong("EvTime");
        if (tag.hasUUID("CpuVillager")) cpuVillager = tag.getUUID("CpuVillager");
        fixColors();
    }

    private static byte[] toBytes(java.util.List<Byte> list) {
        byte[] b = new byte[list.size()];
        for (int i = 0; i < b.length; i++) b[i] = list.get(i);
        return b;
    }

    private static java.util.List<Byte> fromBytes(byte[] b) {
        java.util.List<Byte> list = new java.util.ArrayList<>(b.length);
        for (byte v : b) list.add(v);
        return list;
    }

    /** Palette index of marble {@code index} in {@code slot} (0 = first dropped there). */
    public int marbleColor(int slot, int index) {
        if (slot < colors.size() && index < colors.get(slot).size()) return colors.get(slot).get(index);
        return (slot * 3 + index * 5) % PALETTE;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = new CompoundTag();
        writeState(tag);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
