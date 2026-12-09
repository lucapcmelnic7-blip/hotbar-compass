# Deflink relay

The small server that Deflink players connect to. It:

- logs players in with their real Minecraft account (Mojang session check, the same one servers use)
- handles friend requests, blocking and "who can message me"
- passes messages between players, and holds messages for offline players until they log in (deleted as soon as they arrive, or after 30 days)
- tells friends who is online and which server they are on (players can hide the server)
- stores reports so you can review them

It needs **Node.js 22.5 or newer** and nothing else (the database is Node's built-in SQLite).

## Run it on your PC (for testing)

```
npm install
npm run dev
```

`npm run dev` turns on `DEV_AUTH`, which skips the Mojang check so you can test with offline/dev accounts.
**Never run DEV_AUTH on a public server**: anyone could log in as anyone.

In the mod's config (`config/deflink.json`), set `"relayUrl": "ws://localhost:8787"`.

## Run it for real (Oracle Cloud free VM)

1. Create an Always Free VM (Ubuntu). Open port 443 (or 8787) in the VM's security list and in `ufw`/`iptables`.
2. Install Node 22: `curl -fsSL https://deb.nodesource.com/setup_22.x | sudo -E bash - && sudo apt install -y nodejs`
3. Copy this folder to `/opt/deflink-relay`, then `cd /opt/deflink-relay && npm install --omit=dev`
4. Install the service: `sudo cp deflink-relay.service /etc/systemd/system/ && sudo systemctl enable --now deflink-relay`
5. Put it behind HTTPS so the mod can use `wss://`. The easiest free way is a Cloudflare Tunnel (`cloudflared`), which also hides your VM's IP.

Check it's alive: `curl http://localhost:8787/health`

## Moderation

```
npm run admin -- reports        # list open reports with the messages players attached
npm run admin -- done 12        # mark report #12 handled
npm run admin -- ban SomeName   # ban a player
npm run admin -- unban SomeName
```

## Test

`npm test` starts a relay and runs fake players through friends, presence, messages, the offline queue, privacy, blocking and reports.

## Settings (environment variables)

| Variable | Default | |
|---|---|---|
| `PORT` | `8787` | |
| `DB_PATH` | `./data/deflink.db` | |
| `DEV_AUTH` | off | `1` skips the Mojang check. Testing only. |
