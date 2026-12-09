# Deflink

A Fabric 1.21.11 client mod: chat, play chess and call with friends who have Deflink, whatever server each of you is on.

- `mod/` the Fabric mod (Java). `cd mod && ./gradlew build` puts the jar in `mod/build/libs/`.
- `relay/` the small server players connect through (Node.js 22). See `relay/README.md`.

## Step 1 (this version)

- Logs you in with your real Minecraft account (no passwords; the same check servers use)
- Friends: add by username, accept/decline, remove, see who's online and which server they're on
- Join a friend's server from the main menu
- Messages, with offline delivery: the relay holds them until your friend logs in, then deletes them
- Chat history is saved on your PC (`config/deflink/history/`)
- Privacy: who can message you, hide your server, block, report
- Popups and a note-block sound for new messages and friend requests
- Open with **J** (changeable in Controls)

Coming next: the full designed UI, chess, screenshots, calls, profiles.

## Try it on one PC

1. `cd relay && npm install && npm run dev` (test mode: skips the Mojang check)
2. Build the mod, put the jar and Fabric API in your mods folder
3. In `config/deflink.json` keep `"relayUrl": "ws://localhost:8787"`
4. Start Minecraft, press J
