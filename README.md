# Hotbar Compass 2.0 (Fabric 1.21.11, client-side)

Everything only shows on your screen, so it works on any server.

## Features
- **Brass compass** next to the hotbar. N/E/S/W are fixed and the red tip of the needle points where you look. Your direction and degrees are shown beside it, with an optional X/Z hint.
- **Counters** for Totems of Undying and TNT minecarts, stacked between the hotbar and the compass. Each one only appears while you have that item (off-hand included).
- **Player marks**: `/mark <player> [style]`, `/unmark <player|all>`, `/marks`.
  Styles: gem, arrow, crown, heart, star, target, shield, alert. Marks are saved, and walls hide them (you can't see them through walls).
- **Shield** (your own, first person): colour, transparency, offset X/Y/Z, size.
- **Custom sounds**: upload .ogg or .wav files for the totem pop, shield break and mace hit. They play for players near you too.
- **Menu on K** (change the key in Controls) with Compass / Counters / Marks / Shield / Sounds tabs.

## Build
You need **JDK 21+** (https://adoptium.net).

Windows, in this folder:
```
gradlew.bat build
```
The jar ends up in `build/libs/hotbar-compass-2.0.0.jar`. Put it in `.minecraft/mods` along with **Fabric API** for 1.21.11.

## Files
- Settings: `.minecraft/config/hotbarcompass.json`
- Your sounds: `.minecraft/config/hotbarcompass/sounds/`. If the Upload button can't open a file picker, put `totem.ogg`, `shield_break.ogg` or `mace_hit.ogg` (or .wav) in this folder yourself, then reopen the Sounds tab.
