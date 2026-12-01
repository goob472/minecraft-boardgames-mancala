# Mancala mod: build notes (work in progress)

NeoForge 1.21.1, Java 21, mod id `mancala`, package `com.goob472.mancala`.
Approved look: see `design/mancala-designs.html` (Spruce Log Trough, 1x2, chairs).

## Done
- Gradle project from the official MDK (ModDevGradle), mixins enabled in `neoforge.mods.toml`.
- `tools/gen_assets.py` generates board + chair models, blockstates, loot tables, recipes, textures.
  - Board: `facing` x `part` (main/side). Main = left half from the placer's view; side = `facing.getClockWise()`.
  - Board blockstate y rotation = (facing.toYRot()+180) % 360; local +x = board right, local +z = player 1 (blue) side.
  - Chair: `facing` x `shift` (none/left/right, model offset 8 px) x `cushion` (none/red/blue), plus `linked` (no drop when placed by a board).
  - Centre hinge line + side knuckles are in the board model.

## Still to write (Java)
- Registries: board block + BlockItem (needs sturdy 1x2 below), chair block, board BlockEntity, Seat entity (NoopRenderer).
- Board: destroy time ~3.34 so breaking by hand takes ~5 s, no tool tag; breaking either half removes both and linked chairs; drops item from main half.
- Auto-place chairs at floor level (board.y-1) on both long sides if replaceable: near chair blue cushion, facing = board facing, shift RIGHT; far chair red cushion, facing opposite, shift LEFT.
- Game (Kalah): pits 0-5 P1, store 6, pits 7-12 P2, store 13; opposite = 12-i; capture on empty own pit; extra turn on own store; sweep on end. Random starting player.
- Sowing animated server-side one marble per ~6 ticks, synced via BE update packets; vanilla sounds (amethyst hit for drops, level-up for win).
- Phases: WAITING -> BETTING (first player proposes 0-5 emeralds, clamped to both inventories; other accepts/declines) -> PLAYING -> FINISHED/CANCELLED. Escrow refunded on cancel/abandon/break. No betting for CPU games.
- CPU: "Play Against CPU" button under "Waiting for Player 2 to sit down..."; spawns a silent, NoAI villager in the red chair; minimax AI with a short delay; block trading with it.
- Client: top-down camera (Camera.setup mixin) as default seated view with a non-pausing screen; "From the chair" toggle button and a V key to switch back; mouse picking via projection matrix from RenderLevelStageEvent.
- Renderer: marbles always equal the count, packed 11 / 8 / 11 ... per layer inside each pit (stores 44 / 33); counts always drawn on the cloth next to each small pit (outlined text, oriented to the viewer); emerald bet icons on the cloth at each player's left.
- Vanilla font and vanilla-style buttons for all UI.
