package com.goob472.mancala.game;

/**
 * Kalah rules on a 14-slot array.
 * Slots 0-5: player 0 (blue) pits, 6: player 0 store, 7-12: player 1 (red) pits, 13: player 1 store.
 */
public final class MancalaRules {
    public static final int SLOTS = 14;
    public static final int STORE_0 = 6, STORE_1 = 13;

    private MancalaRules() {}

    public static int storeOf(int player) { return player == 0 ? STORE_0 : STORE_1; }
    public static boolean isStore(int slot) { return slot == STORE_0 || slot == STORE_1; }
    public static int ownerOf(int slot) { return slot <= STORE_0 ? 0 : 1; }
    public static int opposite(int pit) { return 12 - pit; }

    public static int next(int slot, int player) {
        int n = (slot + 1) % SLOTS;
        if (n == storeOf(1 - player)) n = (n + 1) % SLOTS;
        return n;
    }

    public static boolean isLegal(int[] pits, int player, int pit) {
        return pit >= 0 && pit < SLOTS && !isStore(pit) && ownerOf(pit) == player && pits[pit] > 0;
    }

    public static int sideCount(int[] pits, int player) {
        int s = 0, start = player == 0 ? 0 : 7;
        for (int i = start; i < start + 6; i++) s += pits[i];
        return s;
    }

    public static boolean isOver(int[] pits) {
        return sideCount(pits, 0) == 0 || sideCount(pits, 1) == 0;
    }

    /** Moves every marble left in the pits into its owner's store. */
    public static void sweep(int[] pits) {
        for (int i = 0; i < SLOTS; i++) {
            if (isStore(i)) continue;
            pits[storeOf(ownerOf(i))] += pits[i];
            pits[i] = 0;
        }
    }

    public static void reset(int[] pits) {
        for (int i = 0; i < SLOTS; i++) pits[i] = isStore(i) ? 0 : 4;
    }

    /** Applies a whole move instantly. Returns true if the mover gets another turn. */
    public static boolean apply(int[] pits, int player, int pit) {
        int hand = pits[pit];
        pits[pit] = 0;
        int cur = pit;
        while (hand > 0) {
            cur = next(cur, player);
            pits[cur]++;
            hand--;
        }
        return resolveLast(pits, player, cur) == Result.EXTRA_TURN;
    }

    public enum Result { NORMAL, EXTRA_TURN, CAPTURE }

    /** Applies extra-turn / capture rules for the slot where the last marble landed. */
    public static Result resolveLast(int[] pits, int player, int last) {
        if (last == storeOf(player)) return Result.EXTRA_TURN;
        if (!isStore(last) && ownerOf(last) == player && pits[last] == 1 && pits[opposite(last)] > 0) {
            pits[storeOf(player)] += pits[last] + pits[opposite(last)];
            pits[last] = 0;
            pits[opposite(last)] = 0;
            return Result.CAPTURE;
        }
        return Result.NORMAL;
    }

    // ------------------------------------------------------------------ CPU
    /** Picks a move for {@code player} with a small alpha-beta search. */
    public static int bestMove(int[] pits, int player, int depth) {
        int best = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int pit : movesOrdered(player)) {
            if (!isLegal(pits, player, pit)) continue;
            int[] copy = pits.clone();
            boolean again = apply(copy, player, pit);
            int score = again ? search(copy, player, depth - 1, Integer.MIN_VALUE + 1, Integer.MAX_VALUE, player)
                              : -search(copy, 1 - player, depth - 1, Integer.MIN_VALUE + 1, Integer.MAX_VALUE, 1 - player);
            if (score > bestScore) { bestScore = score; best = pit; }
        }
        return best;
    }

    private static int[] movesOrdered(int player) {
        // Prefer pits closest to the store first: those make extra turns more often.
        int[] m = new int[6];
        int base = player == 0 ? 0 : 7;
        for (int i = 0; i < 6; i++) m[i] = base + 5 - i;
        return m;
    }

    private static int search(int[] pits, int toMove, int depth, int alpha, int beta, int perspective) {
        if (isOver(pits)) {
            int[] c = pits.clone();
            sweep(c);
            return evaluate(c, toMove) * 100;
        }
        if (depth <= 0) return evaluate(pits, toMove);
        int best = Integer.MIN_VALUE + 1;
        for (int pit : movesOrdered(toMove)) {
            if (!isLegal(pits, toMove, pit)) continue;
            int[] copy = pits.clone();
            boolean again = apply(copy, toMove, pit);
            int score = again ? search(copy, toMove, depth - 1, alpha, beta, perspective)
                              : -search(copy, 1 - toMove, depth - 1, -beta, -alpha, perspective);
            if (score > best) best = score;
            if (best > alpha) alpha = best;
            if (alpha >= beta) break;
        }
        return best;
    }

    private static int evaluate(int[] pits, int player) {
        return pits[storeOf(player)] - pits[storeOf(1 - player)];
    }
}
