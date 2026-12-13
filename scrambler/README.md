# Scrambler (Fabric 1.21.11, client-side)

- Every time you join a world or server, item names and item textures get a NEW random shuffle.
- Pause menu (top-left) has two buttons:
  - **Rescramble**: a new shuffle right now.
  - **Mode: Items / Mode: EVERYTHING**: EVERYTHING also shuffles block, entity, GUI, particle, sky... textures (saved in config/scrambler.txt).
- Textures only swap inside their own folder (blocks with blocks, mobs with mobs), and fonts are never touched, so text stays readable.

## Build
1. Copy `gradlew`, `gradlew.bat` and the `gradle/` folder from your hotbar compass project into this folder.
2. In `gradle.properties`, replace the CHANGE_ME values with the ones from your hotbar compass `gradle.properties`.
3. Run `./gradlew build`. The jar ends up in `build/libs/`.
