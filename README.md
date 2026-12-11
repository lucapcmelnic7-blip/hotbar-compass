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

- **Setup wizard** on first open (join or create, a PvP / Survival / Minimal look, the keys)
- **Team chat** and private messages, with history saved on the host's PC; `@name` mentions, typing indicator
- **Live teammate info**: health, armor, effects, totem/cart/pearl counters, inventory, position and server,
  above their heads and in team frames. Each player chooses what they share (also per teammate)
- **Sound warnings**: teammate low on health, totem popped, out of totems, armor breaking, died
- **Pings** like CS2: tap G (on a player = enemy), double tap = danger, sneak = loot, **hold G for the ping wheel**
  (go, enemy, defend, help, loot, danger, screenshot, quick chat). Shared enemy marks, death beacons,
  **item requests** (answer with R), team stats
- **Voice**: hold B to talk. Opus-compressed (about 5 KB/s instead of 43), with gap filling for lost packets
- **Screenshots** to the chat (compressed, about 10x smaller), **chess** with teammates or a bot,
  **join a teammate's server**
- **Invites**: "Copy invite", or `/deflink invite`; a team code in Minecraft chat gets a clickable [Join team]
- **Fix-it** button (Join/Members tab, or `/deflink fix`): checks internet, relays, Minecraft login and the host,
  says what to do, and reconnects
- **Fast reconnect**: all relays are tried at once and the one that worked last is used first
- **Hosting**: admins can keep a backup copy and take over while the host is offline
- The **hotbar compass** with teammates, pings and deaths on it; shield colour and custom sounds

Keys: **J** menu, **G** ping (hold = wheel), **B** talk. Chat wheel, screenshot and hide-everything keys can be
bound in Controls. Commands: `/deflink`, `/deflink join CODE`, `/deflink invite`, `/deflink fix`, `/deflink setup`.

Voice uses [Concentus](https://github.com/lostromb/concentus), a pure-Java Opus port, included under its BSD
license (`META-INF/LICENSE-concentus-opus.txt`) in the package `dev.luca.deflink.opus`.

## Tests

`mod/devtests/run.sh` runs plain-Java tests for the chess rules (perft), the team host
(login, approval, chat, DMs, history, keepalives, flood, removal, saving) and team codes through MQTT brokers.
See the script for what it needs.
