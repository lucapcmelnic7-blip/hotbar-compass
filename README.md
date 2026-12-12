# Deflink

A private Fabric 1.21.11 client mod for one team of friends. Only the mod is needed: one teammate presses
**Create a team** and gets a code (`DFL-XXXX-XXXX-XXXX`); everyone else pastes it (or clicks it in Minecraft
chat) and the host accepts them. The host's PC keeps the team; messages travel encrypted through free public
relays, so there's no server, port forwarding or tunnel. (A direct playit.gg address still works under Advanced.)
It also includes the hotbar compass.

`mod/` is the mod. `cd mod && ./gradlew build` puts the jar in `mod/build/libs/` (GitHub Actions builds it on
every push to the `deflink` branch and puts the jar on the `deflink-builds` branch).
Everyone in a team needs the same Deflink version.

## What it does

The menu (J) has two halves: **Team** (everything Deflink) and **Visuals** (cosmetics, emotes, the compass,
shield and sounds).

- **Cosmetics** that every Deflink player sees: angel, demon, dragon and butterfly wings, backpack, quiver,
  halo, crown, top/witch/cowboy hats, beanie, santa hat, sunglasses, mask, capes (3 built in, or your own
  PNG/GIF, animated too), particle auras and trails. Wardrobe with a live, turnable preview of you.
  Shared through the free public relays (retained messages), so no server is needed.
  `/deflink hidecosmetics NAME` hides someone's; "Only teammates'" shows just your team's
- **Emotes**: 17 smooth keyframed emotes (wave, clap, cheer, groove, disco, headbang, bow, flex...), an emote
  wheel (hold Y), third-person camera while emoting (`/deflink emote NAME`)
- **Kill effects**: lightning, confetti, blood, souls, boom, void, where players you kill die
- **Cosmetic sets**: save looks and switch in one click; optional "hide cosmetics in fights"
- **3D chunk share**: the "3D" button in chat sends the chunk you stand in; teammates turn it around
  with real block textures
- **Powder snow outline** (Visuals > Compass & more)
- **Who's talking**: a Discord-style list with heads that light up

- **Setup wizard** on first open (join or create, a PvP / Survival / Minimal look, the keys)
- **Team chat** and private messages, with history saved on the host's PC; `@name` mentions, typing indicator
- **Live teammate info**: health, armor, effects, totem/cart/pearl counters, inventory, position and server,
  above their heads and in team frames. Each player chooses what they share (also per teammate)
- **Sound warnings**: teammate low on health, totem popped, out of totems, armor breaking, died
- **Pings** like CS2: round badges with icons and pulse rings. Tap G: mobs and enemy players = enemy, dropped items,
  chests and ores = loot; double tap = danger, sneak = loot, **hold G for the round ping wheel**
  (go, enemy, defend, help, loot, danger, screenshot, quick chat). Shared enemy marks, death beacons
- **Item requests** from any item (creative-style browser with search), answered with R
- **Team waypoints** (in the world and on the compass), **team stash** (search every chest teammates opened;
  ender chests never), **kill feed** and **team stats** (K/D, pops)
- **Screen share** (~8 fps, 480p, smaller when the line is slow) and **remote control** of a teammate's Minecraft:
  only after they press R, Esc takes control back, a banner shows while it's on
- **Litematica**: your schematic placements show up for teammates on the same server (they need Litematica too)
- **Voice**: hold B to talk. Opus-compressed (about 5 KB/s instead of 43), with gap filling for lost packets
- **Screenshots** to the chat (compressed, about 10x smaller), **join a teammate's server**
- **Chess** with teammates or 5 bots by strength (400 to 2000), detailed pieces, premoves, right-drag arrows,
  arrow keys to review the game
- **Above heads**: Full, Compact, Minimal or Bar style with a live preview, durability %, own armor HUD
- **Invites**: "Copy invite", or `/deflink invite`; a team code in Minecraft chat gets a clickable [Join team]
- **Fix-it** button (Join/Members tab, or `/deflink fix`): checks internet, relays, Minecraft login and the host,
  says what to do, and reconnects
- **Fast reconnect**: all relays are tried at once and the one that worked last is used first
- **Hosting**: admins can keep a backup copy and take over while the host is offline
- The **hotbar compass** with teammates, pings and deaths on it; shield colour and custom sounds

Keys: **J** menu, **G** ping (hold = wheel), **B** talk. Chat wheel, screenshot and hide-everything keys can be
bound in Controls. Commands: `/deflink`, `/deflink join CODE`, `/deflink invite`, `/deflink waypoint NAME`, `/deflink stash`,
`/deflink fix`, `/deflink setup`.

Voice uses [Concentus](https://github.com/lostromb/concentus), a pure-Java Opus port, included under its BSD
license (`META-INF/LICENSE-concentus-opus.txt`) in the package `dev.luca.deflink.opus`.

## Tests

`mod/devtests/run.sh` runs plain-Java tests for the chess rules (perft), the team host
(login, approval, chat, DMs, history, keepalives, flood, removal, saving) and team codes through MQTT brokers.
See the script for what it needs.
