# Scrambler (Fabric 1.21.11, client-side)

- Every time you join a world or server, item names and item textures get a NEW random shuffle.
- Pause menu (top-left) has two buttons:
  - **Rescramble**: a new shuffle right now.
  - **Mode** button, cycles through (saved in config/scrambler.txt):
    - **Items**: item names and item textures.
    - **EVERYTHING**: also blocks, mobs, GUI and buttons, particles, the sky (sun, moon, clouds can become any block or item), player skins and all sounds.
    - **CHAOS**: like EVERYTHING, but any texture size can swap with any other size, so even more changes.
- Textures only swap inside their own folder (blocks with blocks, mobs with mobs), and fonts are never touched, so text stays readable.

## Build
1. Copy `gradlew`, `gradlew.bat` and the `gradle/` folder from your hotbar compass project into this folder.
2. In `gradle.properties`, replace the CHANGE_ME values with the ones from your hotbar compass `gradle.properties`.
3. Run `./gradlew build`. The jar ends up in `build/libs/`.
