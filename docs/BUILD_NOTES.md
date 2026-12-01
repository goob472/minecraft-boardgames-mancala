# Mancala mod: build notes

NeoForge 1.21.1 (works on 21.1.x), Java 21, mod id `mancala`, package `com.goob472.mancala`.
Build: `gradlew build` -> `build/libs/mancala-1.0.0.jar`. Assets come from `tools/gen_assets.py`.

## Layout
- `game/MancalaRules` Kalah rules + CPU search. Slots 0-5 blue pits, 6 blue store, 7-12 red pits, 13 red store.
- `game/BoardGeometry` pit rectangles in board pixels and local/world transforms (must match `gen_assets.py`).
- `block/MancalaBoardBlock` 1x2 board (`part` main/side), 5 s to break by hand, places linked chairs.
- `block/SpruceChairBlock` chair with `shift` (half-block offset), `cushion`, `linked`.
- `blockentity/MancalaBoardBlockEntity` game state, sowing animation, bets (emeralds or diamonds), CPU villager.
- `entity/SeatEntity` invisible seat ridden by players and the CPU.
- `client/` top-down camera (`mixin/CameraMixin`), `MancalaScreen`, chair HUD, `BoardRenderer`.

## Tested in game (single player)
- Board + chairs render, cushions, hinge line, marbles.
- Sitting opens the top-down view; "Waiting for Player 2..." + Play Against CPU.
- CPU villager sits in the red chair and plays; sowing, extra turns, live counts, hover highlight.
- From the Chair button and V key switch views; counts only show during a game.

## Two-player test harness (tools/mp)
- setup.ps1 builds a server world and starts a local server; client.sh starts Alice/Bob clients; rcon.py sends server commands; play.ps1 plays a full game through both clients.
- Verified: bet cap, emerald and diamond bets, decline, accept, escrow, payout to winner, forfeit payout.

## Tested for 1.0.1
- Boards facing all four directions render correctly; sitting at an east-facing board.
- Placement by hand: refuses with a chat message when the table or chair spots are wrong; places board, chairs and chair helper blocks when right.
- Board breaks by hand in about 5 s, drops itself, removes its chairs; breaking the table under it also drops it.
- New recipe crafts the board; Board Games creative tab; capture popup; centred counts hidden at 0.
