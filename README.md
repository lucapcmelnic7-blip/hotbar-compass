# Deflink

**Deflink is everything a group of friends needs, inside Minecraft.** One of you presses *Create a team* and gets a code. The others paste it. That's all: no account, no server to rent, no ports to open.

Press **J**.

## Windows into your friends' worlds
- **Put a window on a wall**, your friend puts one on theirs, and you look out of one into the other: live, in 3D, with the right depth from every angle. Also when you play on two different servers. When nobody is there, you see the place as it was last
- **Go along as a spirit**: sit on a friend's shoulder as a small ghost, look around in their world, point at things, say boo. They're always asked first

## Together
- **Team chat and calls**: voice messages, answers, reactions, pinned messages, polls and events, and who has read what
- **Your own stickers and emojis** from any picture, with the background cut away
- **Draw together** on a board everyone sees live
- **Quiet hours**: nothing rings while you sleep, and the chat keeps still while you fight
- **Screen share** inside the game, up to 1080p. You can ask to take control; the other one decides, and Esc always takes it back
- **Live team frames**: health, armour, totems, distance. Everybody chooses what they share
- **Pings**: tap **G** on anything, double tap for danger, hold for the wheel
- **Projects**: paste a list of materials and see what is still missing from the chests you've opened
- **Find anything**: press **K**, type an item, and every chest you opened that has it lights up
- **A shared ruler**: tap **U** on two blocks and everyone sees the box, line or circle with its size
- **Group photos** with a countdown, a death counter with silly titles, and a status over your head
- **Waypoints, death markers, a photo album, weekly awards**
- **Doodle Phone**: write a sentence, the next one draws it, the next one guesses, and at the end you all watch what went wrong
- **More games** while you wait: chess (with bots), battleship, checkers and poker with chips that are worth nothing
- With **Litematica**: your schematics show up for the whole team, and so do layer changes

## After every PvP fight
The **PvP** page shows what really happened: health over time, a replay seen from above, every hit, totem, apple and pearl, what did the damage, both sides next to each other, and what decided it. **Watch it again in 3D**, inside the menu, from any side or through anyone's eyes. Share a fight with your team, or export it as a file for anybody. Keep notes on players: how dangerous they are, how they fight, where they live.

It is made from what the game shows your client anyway, and appears only after the fight, never during it.

- **Training room**: five arenas (a colosseum, a frost ring, a temple in the sky, a crystal valley, a red canyon) and ten bots with their own look and playstyle. Sword, axe and shield, mace, crystals or carts, five levels from first day to hardly human. Practise one tech at a time, slow the fight down, or give the bot a ping
- **Rare highlights** to collect: ten hits in a row, a crossbow cart, one against three...
- **Progress** week by week, and the one thing to work on next
- **Combo counter, your own hit sounds and fight music**

## Look good
Everyone with Deflink sees these, also people who aren't in your team.
- **32 pets** that follow you: axolotls, a mini dragon, a ghastling, a puppy, a copper golem... Name yours. Crouch and look at it to stroke it
- **43 emotes** and 6 for two people. Hold **Y** for the wheel, tap it next to someone dancing to join in
- **Reactions** over your head: hold **H**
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
- **Windows** show your team the place in front of the window you put up (blocks, players and animals), and the host keeps a picture of it. A spirit sees the place around you until you send it home.
- **Fight recaps** stay on your PC until you press Share. Notes on players go to your team; you can keep each one to yourself.
- **Your cosmetics, emotes and reactions** are public: your Minecraft id, what you wear and your pet's name are kept on those same relays, so others can see them. This happens when you join a world.
- **To prove who you are**, Deflink uses the normal Minecraft login check (the one every server does). It never sees your password.
- Your team is in the public list only if the host turns that on.
- Links to YouTube or Spotify in the chat are looked up on those sites to show a title and picture.

*Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.*


## Building
`cd mod && ./gradlew build` makes two jars in `mod/build/libs/`: the one for friends, and `-public`, which cannot take updates from a host's PC (that one is for Modrinth). GitHub Actions builds both on every push to the `deflink` branch and puts them on `deflink-builds`.

Tests: `mod/devtests/run.sh` (chess rules, games, team host, relays, direct line; plain Java) and `./gradlew runClientGameTest` (in the real game).

## Licences
Deflink is MIT licensed. It includes [Concentus](https://github.com/lostromb/concentus) (Opus, BSD) and JLayer (MP3, LGPL): see `META-INF/THIRD-PARTY.txt` in the jar.
