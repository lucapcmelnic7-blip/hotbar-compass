# Deflink

A private Fabric 1.21.11 client mod for one team of friends. One teammate hosts the team on their own PC
(through a free playit.gg tunnel); everyone else joins with an invite code and the host's approval.
It also includes the hotbar compass.

`mod/` is the mod. `cd mod && ./gradlew build` puts the jar in `mod/build/libs/` (GitHub Actions builds it on
every push to the `deflink` branch and puts the jar on the `deflink-builds` branch).

## What it does

- **Team chat** and private messages, with history saved on the host's PC; `@name` mentions, typing indicator
- **Live teammate info**: health, armor, effects, totem/cart/pearl counters, inventory, position and server,
  above their heads and in team frames. Each player chooses what they share (also per teammate)
- **Sound warnings**: teammate low on health, totem popped, out of totems, armor breaking, died
- **Pings** (G, sneak for loot), **shared enemy marks**, **death beacons**, **chat wheel** (hold V),
  **item requests** (answer with R), team stats
- **Voice**: hold B to talk to the team
- **Screenshots** to the chat, **chess** with teammates or a bot, **join a teammate's server**
- **Hosting**: host on your PC; admins can keep a backup copy and take over while the host is offline
- The **hotbar compass** with teammates, pings and deaths on it; shield colour and custom sounds
- F8 hides everything

Open the menu with **J**.

## Tests

`mod/devtests/run.sh` runs plain-Java tests for the chess rules (perft) and the team host
(login, approval, chat, DMs, history, keepalives, flood, removal, saving). See the script for what it needs.
