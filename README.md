# Deflink

**Deflink is everything a group of friends needs, inside Minecraft.** One of you presses *Create a team* and gets a code. The others paste it. That's all: no account, no server to rent, no ports to open.

Press **J**.

## Together
- **Team chat and calls** with voice notes, pictures, polls and events
- **Screen share** inside the game, up to 1080p. You can ask to take control; the other one decides, and Esc always takes it back
- **Live team frames**: health, armour, totems, distance. Everybody chooses what they share
- **Pings**: tap **G** on anything, double tap for danger, hold for the wheel
- **Projects**: paste a list of materials and see what is still missing from the chests you've opened
- **Waypoints, death markers, a stash search, a photo album, weekly awards**
- **Games** while you wait: chess (with bots), battleship, checkers and poker with chips that are worth nothing
- With **Litematica**: your schematics show up for the whole team, and so do layer changes

## Look good
Everyone with Deflink sees these, also people who aren't in your team.
- **32 pets** that follow you: axolotls, a mini dragon, a ghastling, a puppy, a copper golem... Name yours. Crouch and look at it to stroke it
- **43 emotes** and 6 for two people. Hold **Y** for the wheel
- **Wings, hats, tails, capes, auras, trails and kill effects.** Drop any picture or GIF on the wardrobe to make it your cape
- Point at anything in the wardrobe to try it on first

## A menu you want to open
15 themes with real Minecraft places and animals swimming, flying or falling through them. Click the animals.

## Works with
Needs **Fabric API**. Tried together with Sodium, Iris, Lithium, Entity Culling, Simple Voice Chat, Litematica, Mod Menu, 3D Skin Layers, Not Enough Animations, First-person Model, AppleSkin, Jade and others.
Optional: *Simple Voice Chat* (your soundboard plays there too), *Litematica*, *MCEF Modern* (a web browser in the menu, on your screen or pinned in the world).

The server doesn't need Deflink. Some servers don't allow mods that show teammates or mark enemies: read their rules, and switch off what they don't want in Settings.

## Privacy, in plain words
Deflink has no server of its own, so here is where things go:
- **Team messages, calls and screen share** are encrypted between you and your team. They travel through free public message relays (HiveMQ, EMQX and Mosquitto), or straight between your PCs when that is possible. For the straight line, your teammate's PC learns your IP address, and a public STUN server (Google or Cloudflare) is asked for it.
- **The team's history** (chat, projects, album) is stored on the host's PC, with a copy on the PCs of its admins.
- **Your cosmetics and emotes** are public: your Minecraft id, what you wear and your pet's name are kept on those same relays, so others can see them. This happens when you join a world.
- **To prove who you are**, Deflink uses the normal Minecraft login check (the one every server does). It never sees your password.
- Your team is in the public list only if the host turns that on.
- Links to YouTube or Spotify in the chat are looked up on those sites to show a title and picture.

*Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.*


## Building
`cd mod && ./gradlew build` makes two jars in `mod/build/libs/`: the one for friends, and `-public`, which cannot take updates from a host's PC (that one is for Modrinth). GitHub Actions builds both on every push to the `deflink` branch and puts them on `deflink-builds`.

Tests: `mod/devtests/run.sh` (chess rules, games, team host, relays, direct line; plain Java) and `./gradlew runClientGameTest` (in the real game).

## Licences
Deflink is MIT licensed. It includes [Concentus](https://github.com/lostromb/concentus) (Opus, BSD) and JLayer (MP3, LGPL): see `META-INF/THIRD-PARTY.txt` in the jar.
