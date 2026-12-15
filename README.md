# ArenaHG 2.0 — Paper 26.2

**Target:** Paper 26.2, Java 25, Maven. API dependency pinned to `26.2.build.129-stable`.

## Build
1. Install JDK 25 and Maven.
2. Open a terminal in this folder.
3. Run `mvn clean package`.
4. Copy `target/arena-hg-2.0.0.jar` into `plugins/` and restart Paper.

## Initial setup
- Stand at the lobby and run `/hg setlobby`.
- Stand in the arena centre and run `/hg setspawn`.
- Run `/hg solo 5` for one player against five AI tributes, or use `/hg join` for multiplayer queue.
- Admins can use `/hg start` and `/hg stop`.

## Commands
- **Players (no OP required):** `/hg join`, `/hg leave`, `/hg solo [AI-count]`, `/hg modes`, `/hg kit <kit>`
- **Admins only:** `/hg start`, `/hg stop`, `/hg give`, `/hg rule`, `/hg mode`, default `/hg kit`, trap controls, events, `/hg setlobby`, `/hg setspawn`
- `/hg give <item> [player]`
- `/hg rule <key> <value>` — keys: `min-players`, `countdown-seconds`, `grace-seconds`, `round-seconds`, `solo-ai-count`, `starting-health`, `starting-food`, `border-size`, `allow-sponsors`
- `/hg mode <hg|duel|ffa|teams>` sets the default match format
- `/hg kit <sword|mace|uhc|nethpot|axe|vanilla|smp|pot|crystal>` selects your personal practice kit (admins can set the server default)
- `/hg modes` lists available modes and kits
- `/hg trapson`, `/hg trapsoff`
- `/hg event bloodmoon`, `/hg event supplydrop`
- `/hg setlobby`, `/hg setspawn`

## Items for `/hg give`
`knife`, `throwing_knife`, `poison_knife`, `spear`, `mace`, `axe`, `baton`, `bow`, `blaster`, `grenade`, `peacekeeper`, `mockingjay`, `nightlock`, `district_bread`, `crackers`, `forcefield`, `landmine`, `fire_trap`, `electric_trap`, `poison_trap`.

## Practice modes inspired by MCPVP-style PvP
- Match formats: Hunger Games, Duel (exactly 2 queued players), FFA, Teams (4+ players split into two teams)
- Kit presets: Sword, Mace, UHC, NethPot, Axe, Vanilla, SMP, POT and Crystal
- Team mode assigns two teams and disables friendly fire
- Set defaults as admin: `/hg mode duel` and `/hg kit sword`, then players `/hg join`; admin `/hg start`

These are lightweight practice presets in the same single configured arena, not a full matchmaking network. Separate arenas, rematches/FT sets, ranked Elo, party invitations, tier-test workflows and region selection are not implemented.

## Included in this MVP
- Multiplayer queue, countdown, grace period and round timer
- Solo mode with basic zombie-based AI tributes
- Custom-named themed items with item IDs stored in item metadata
- Throwing knives, poison knife, baton, spear/knife/mace damage tuning, fantasy blaster projectile and throwable grenade
- Landmine, fire, electric and poison floor traps; temporary glass forcefield
- Nightlock defeat item and district rations
- Random mutators, blood moon and supply drop admin events
- World border sizing, spectator mode, elimination broadcasts

## Important limitations
This is an **MVP source project**, not a polished production release. AI tributes are basic hostile zombie NPCs, not human-like bots; no map rollback, true gun system, cinematic killcam, full outfit cosmetics, sponsor UI, multi-arena manager, wildlife harvesting, tracker-jacker/mutt custom mobs, or persistent statistics yet. Trap blocks are temporary pressure plates and should be tested in a copied world first. The match currently uses one configured spawn centre. The current sponsor command from v1 is not carried into this rewrite; sponsor integration and per-player points are planned for the next pass.

**Test on a staging server and back up your world before installing.** I have not run a Paper 26.2 server integration test here, so build and test the JAR before putting it on your live server.

## Permissions
- `arenahg.play` — use the base `/hg` command; default: everyone.
- `arenahg.kit` — choose a personal practice kit; default: everyone.
- `arenahg.solo` — start a solo AI match; default: everyone.
- `arenahg.admin` — change server-wide settings and control matches; default: operators.

Players do not need OP for joining, leaving, viewing modes, selecting a personal practice kit, or starting solo AI matches. Admin permissions remain required for server-wide configuration and match controls.
