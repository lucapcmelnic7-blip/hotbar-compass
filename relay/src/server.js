'use strict';
// Deflink relay: logs players in with their Minecraft account and passes friend requests,
// presence and messages between them. Messages for offline players wait here until delivered.
const crypto = require('node:crypto');
const http = require('node:http');
const { WebSocketServer } = require('ws');
const { open } = require('./db');

const PROTOCOL = 1;
const NAME_RE = /^[A-Za-z0-9_]{3,16}$/;
const UUID_RE = /^[0-9a-f]{32}$/;
const WHO_MSG = new Set(['everyone', 'friends', 'nobody']);

function createRelay(opts = {}) {
  const cfg = {
    port: Number(opts.port ?? process.env.PORT ?? 8787),
    dbPath: opts.dbPath ?? process.env.DB_PATH ?? './data/deflink.db',
    devAuth: (opts.devAuth ?? process.env.DEV_AUTH === '1') === true,
    maxText: 256,
    queueDays: 30,
    maxFriends: 300,
    maxOutgoing: 50,
    log: opts.log ?? ((...a) => console.log(new Date().toISOString(), ...a)),
  };
  if (cfg.devAuth) cfg.log('WARNING: DEV_AUTH is on. Anyone can log in as anyone. Never use this in public.');

  const { db, s } = open(cfg.dbPath);
  /** uuid -> session */
  const online = new Map();

  const now = () => Date.now();
  const norm = (u) => String(u || '').replace(/-/g, '').toLowerCase();
  const send = (sess, obj) => { if (sess && sess.ws.readyState === 1) sess.ws.send(JSON.stringify(obj)); };
  const err = (sess, code, message, ref) => send(sess, { t: 'error', code, message, ref });

  function publicServer(sess) {
    if (!sess) return null;
    if (sess.hideServer) return sess.server ? 'hidden' : null;
    return sess.server;
  }
  function presenceOf(uuid) {
    const o = online.get(uuid);
    return { online: !!o, server: publicServer(o) };
  }
  function friendView(row) {
    return { uuid: row.uuid, name: row.name, lastSeen: row.last_seen, ...presenceOf(row.uuid) };
  }
  function notifyFriends(uuid, obj) {
    for (const f of s.friendsOf.all(uuid)) send(online.get(f.uuid), obj);
  }
  function broadcastPresence(sess) {
    notifyFriends(sess.uuid, { t: 'presence', uuid: sess.uuid, online: true, server: publicServer(sess) });
  }
  function blockedEither(a, b) {
    return !!(s.isBlocked.get(a, b) || s.isBlocked.get(b, a));
  }

  // ---------- auth ----------
  async function verifyMojang(name, serverId) {
    const url = `https://sessionserver.mojang.com/session/minecraft/hasJoined?username=${encodeURIComponent(name)}&serverId=${encodeURIComponent(serverId)}`;
    const res = await fetch(url, { signal: AbortSignal.timeout(8000) });
    if (res.status !== 200) return null;
    const body = await res.json();
    return { uuid: norm(body.id), name: body.name };
  }

  async function onAuth(sess) {
    if (!sess.claim) return err(sess, 'bad_state', 'Send hello first');
    let who;
    if (cfg.devAuth) who = sess.claim;
    else {
      try { who = await verifyMojang(sess.claim.name, sess.serverId); } catch { who = null; }
      if (!who || who.uuid !== sess.claim.uuid) {
        err(sess, 'auth_failed', 'Could not verify your Minecraft account');
        return sess.ws.close(4001, 'auth failed');
      }
    }
    const t = now();
    s.upsertUser.run(who.uuid, who.name, who.name.toLowerCase(), t, t);
    const user = s.getUser.get(who.uuid);
    if (user.banned) {
      err(sess, 'banned', 'This account is banned from Deflink');
      return sess.ws.close(4003, 'banned');
    }
    const old = online.get(who.uuid);
    if (old && old !== sess) { err(old, 'replaced', 'Logged in from another game'); old.ws.close(4000, 'replaced'); }

    sess.uuid = who.uuid;
    sess.name = who.name;
    sess.authed = true;
    online.set(sess.uuid, sess);
    cfg.log('login', sess.name, sess.uuid);

    send(sess, {
      t: 'ready',
      me: { uuid: sess.uuid, name: sess.name },
      settings: { whoCanMessage: user.who_msg },
      friends: s.friendsOf.all(sess.uuid).map(friendView),
      incoming: s.incoming.all(sess.uuid),
      outgoing: s.outgoing.all(sess.uuid),
      blocked: s.blockedBy.all(sess.uuid),
    });
    deliverQueued(sess);
    broadcastPresence(sess);
  }

  function deliverQueued(sess) {
    for (const m of s.queuedFor.all(sess.uuid)) {
      send(sess, { t: 'msg', id: m.id, from: m.from_u, fromName: m.from_name, text: m.text, ts: m.ts });
    }
  }

  // ---------- handlers ----------
  const handlers = {
    presence(sess, m) {
      const server = m.server == null ? null : String(m.server).slice(0, 100);
      sess.server = server;
      sess.hideServer = !!m.hidden;
      broadcastPresence(sess);
    },

    settings(sess, m) {
      if (m.whoCanMessage != null) {
        if (!WHO_MSG.has(m.whoCanMessage)) return err(sess, 'bad_value', 'whoCanMessage must be everyone, friends or nobody', m.ref);
        s.setWhoMsg.run(m.whoCanMessage, sess.uuid);
      }
      send(sess, { t: 'settings_ok', ref: m.ref, settings: { whoCanMessage: s.getUser.get(sess.uuid).who_msg } });
    },

    friend_request(sess, m) {
      const name = String(m.name || '');
      if (!NAME_RE.test(name)) return err(sess, 'bad_name', 'That is not a valid Minecraft name', m.ref);
      const target = s.findByName.get(name.toLowerCase());
      if (!target) return err(sess, 'unknown_player', `${name} hasn't used Deflink yet`, m.ref);
      if (target.uuid === sess.uuid) return err(sess, 'self', "You can't add yourself", m.ref);
      if (s.areFriends.get(sess.uuid, target.uuid)) return err(sess, 'already_friends', `You're already friends with ${target.name}`, m.ref);
      if (s.countFriends.get(sess.uuid).n >= cfg.maxFriends) return err(sess, 'limit', 'Friend list is full', m.ref);
      if (s.isBlocked.get(sess.uuid, target.uuid)) return err(sess, 'you_blocked', `Unblock ${target.name} first`, m.ref);

      // They already asked us: accepting is the friendly thing to do.
      if (s.hasRequest.get(target.uuid, sess.uuid)) return handlers.friend_accept(sess, { uuid: target.uuid, ref: m.ref });

      if (s.countOutgoing.get(sess.uuid).n >= cfg.maxOutgoing) return err(sess, 'limit', 'Too many pending requests', m.ref);
      // If they blocked us we pretend it worked, so blocking stays private.
      const theyBlocked = !!s.isBlocked.get(target.uuid, sess.uuid);
      if (!theyBlocked) s.addRequest.run(sess.uuid, target.uuid, now());
      send(sess, { t: 'request_sent', ref: m.ref, uuid: target.uuid, name: target.name });
      if (!theyBlocked) send(online.get(target.uuid), { t: 'request_in', uuid: sess.uuid, name: sess.name });
    },

    friend_accept(sess, m) {
      const other = norm(m.uuid);
      if (!s.hasRequest.get(other, sess.uuid)) return err(sess, 'no_request', 'No request from that player', m.ref);
      const t = now();
      s.delRequestsBetween.run(other, sess.uuid, sess.uuid, other);
      s.addFriend.run(sess.uuid, other, t);
      s.addFriend.run(other, sess.uuid, t);
      const otherRow = s.getUser.get(other);
      send(sess, { t: 'friend_added', ref: m.ref, friend: friendView(otherRow) });
      send(online.get(other), { t: 'friend_added', friend: friendView(s.getUser.get(sess.uuid)) });
    },

    friend_decline(sess, m) {
      s.delRequest.run(norm(m.uuid), sess.uuid);
      send(sess, { t: 'request_gone', ref: m.ref, uuid: norm(m.uuid) });
    },

    friend_cancel(sess, m) {
      const other = norm(m.uuid);
      s.delRequest.run(sess.uuid, other);
      send(sess, { t: 'request_gone', ref: m.ref, uuid: other });
      send(online.get(other), { t: 'request_gone', uuid: sess.uuid });
    },

    friend_remove(sess, m) {
      const other = norm(m.uuid);
      s.removeFriend.run(sess.uuid, other, other, sess.uuid);
      send(sess, { t: 'friend_removed', ref: m.ref, uuid: other });
      send(online.get(other), { t: 'friend_removed', uuid: sess.uuid });
    },

    block(sess, m) {
      const other = norm(m.uuid);
      if (!UUID_RE.test(other) || other === sess.uuid) return err(sess, 'bad_value', 'Bad player', m.ref);
      const row = s.getUser.get(other);
      if (!row) return err(sess, 'unknown_player', 'Unknown player', m.ref);
      s.block.run(sess.uuid, other);
      s.removeFriend.run(sess.uuid, other, other, sess.uuid);
      s.delRequestsBetween.run(sess.uuid, other, other, sess.uuid);
      send(sess, { t: 'blocked', ref: m.ref, uuid: other, name: row.name });
      // The other side just sees the friendship end, not that they were blocked.
      send(online.get(other), { t: 'friend_removed', uuid: sess.uuid });
      send(online.get(other), { t: 'request_gone', uuid: sess.uuid });
    },

    unblock(sess, m) {
      s.unblock.run(sess.uuid, norm(m.uuid));
      send(sess, { t: 'unblocked', ref: m.ref, uuid: norm(m.uuid) });
    },

    msg(sess, m) {
      const to = norm(m.to);
      const text = typeof m.text === 'string' ? m.text.replace(/[\u0000-\u001f\u007f]/g, ' ').trim() : '';
      if (!text) return err(sess, 'empty', 'Message is empty', m.ref);
      if (text.length > cfg.maxText) return err(sess, 'too_long', `Max ${cfg.maxText} characters`, m.ref);
      const target = s.getUser.get(to);
      if (!target) return err(sess, 'unknown_player', 'Unknown player', m.ref);
      if (s.isBlocked.get(sess.uuid, to)) return err(sess, 'you_blocked', `You blocked ${target.name}`, m.ref);
      const friends = !!s.areFriends.get(sess.uuid, to);
      const allowed = !blockedEither(sess.uuid, to) &&
        (target.who_msg === 'everyone' || (target.who_msg === 'friends' && friends));
      if (!allowed) return err(sess, 'not_allowed', `${target.name} isn't accepting messages from you`, m.ref);

      const id = crypto.randomUUID();
      const ts = now();
      s.enqueue.run(id, sess.uuid, to, text, ts);
      const rcpt = online.get(to);
      send(rcpt, { t: 'msg', id, from: sess.uuid, fromName: sess.name, text, ts });
      send(sess, { t: 'msg_ok', ref: m.ref, id, to, ts, delivered: !!rcpt });
    },

    ack(sess, m) {
      // The recipient saved these messages, so the relay forgets them.
      const ids = Array.isArray(m.ids) ? m.ids.slice(0, 500) : [];
      for (const id of ids) s.ackQueued.run(String(id), sess.uuid);
    },

    report(sess, m) {
      const other = norm(m.uuid);
      if (!s.getUser.get(other)) return err(sess, 'unknown_player', 'Unknown player', m.ref);
      if (s.countRecentReports.get(sess.uuid, now() - 3600_000).n >= 10) return err(sess, 'limit', 'Too many reports, try later', m.ref);
      const reason = String(m.reason || '').slice(0, 500);
      const evidence = (Array.isArray(m.evidence) ? m.evidence : []).slice(-30).map((e) => String(e).slice(0, 300));
      s.addReport.run(sess.uuid, other, reason, JSON.stringify(evidence), now());
      send(sess, { t: 'report_ok', ref: m.ref });
    },

    lookup(sess, m) {
      const row = s.getUser.get(norm(m.uuid));
      send(sess, { t: 'lookup_result', ref: m.ref, user: row ? { uuid: row.uuid, name: row.name } : null });
    },
  };

  // ---------- connections ----------
  const httpServer = http.createServer((req, res) => {
    if (req.url === '/health') {
      res.writeHead(200, { 'content-type': 'application/json' });
      return res.end(JSON.stringify({ ok: true, online: online.size, protocol: PROTOCOL }));
    }
    res.writeHead(404); res.end();
  });
  const wss = new WebSocketServer({ server: httpServer, maxPayload: 16 * 1024 });

  wss.on('connection', (ws) => {
    const sess = { ws, authed: false, tokens: 30, last: now(), server: null, hideServer: false };
    const helloTimer = setTimeout(() => { if (!sess.authed) ws.close(4002, 'login timeout'); }, 15000);

    ws.on('message', async (raw) => {
      // Token bucket: 30 burst, refills 5 per second.
      const t = now();
      sess.tokens = Math.min(30, sess.tokens + ((t - sess.last) / 1000) * 5);
      sess.last = t;
      if (sess.tokens < 1) return err(sess, 'rate_limited', 'Slow down');
      sess.tokens -= 1;

      let m;
      try { m = JSON.parse(raw.toString()); } catch { return err(sess, 'bad_json', 'Bad message'); }
      if (!m || typeof m.t !== 'string') return err(sess, 'bad_json', 'Bad message');

      try {
        if (m.t === 'hello') {
          if (sess.claim) return err(sess, 'bad_state', 'Already said hello');
          if (m.v !== PROTOCOL) { err(sess, 'outdated', 'Please update Deflink'); return ws.close(4004, 'outdated'); }
          const uuid = norm(m.uuid);
          if (!NAME_RE.test(String(m.name)) || !UUID_RE.test(uuid)) return err(sess, 'bad_hello', 'Bad name or uuid');
          sess.claim = { name: String(m.name), uuid };
          sess.serverId = crypto.randomBytes(16).toString('hex');
          return send(sess, { t: 'challenge', serverId: sess.serverId });
        }
        if (m.t === 'auth') return await onAuth(sess);
        if (!sess.authed) return err(sess, 'not_logged_in', 'Log in first');
        const h = handlers[m.t];
        if (!h) return err(sess, 'unknown_type', `Unknown type ${m.t}`, m.ref);
        h(sess, m);
      } catch (e) {
        cfg.log('handler error', m.t, e);
        err(sess, 'server_error', 'Something went wrong', m.ref);
      }
    });

    ws.on('close', () => {
      clearTimeout(helloTimer);
      if (sess.authed && online.get(sess.uuid) === sess) {
        online.delete(sess.uuid);
        s.touchUser.run(now(), sess.uuid);
        notifyFriends(sess.uuid, { t: 'presence', uuid: sess.uuid, online: false, server: null, lastSeen: now() });
        cfg.log('logout', sess.name);
      }
    });
  });

  const heartbeat = setInterval(() => {
    for (const ws of wss.clients) {
      if (ws._dlAlive === false) { ws.terminate(); continue; }
      ws._dlAlive = false;
      ws.ping();
    }
  }, 30000);
  wss.on('connection', (ws) => { ws._dlAlive = true; ws.on('pong', () => { ws._dlAlive = true; }); });

  const cleanup = setInterval(() => s.expireQueue.run(now() - cfg.queueDays * 86400_000), 3600_000);

  return {
    listen: () => new Promise((r) => httpServer.listen(cfg.port, () => { cfg.log(`Deflink relay on port ${httpServer.address().port}`); r(httpServer.address().port); })),
    close: () => new Promise((r) => { clearInterval(heartbeat); clearInterval(cleanup); for (const c of wss.clients) c.terminate(); wss.close(); httpServer.close(() => { db.close(); r(); }); }),
    store: s,
  };
}

if (require.main === module) {
  const relay = createRelay();
  relay.listen();
  for (const sig of ['SIGINT', 'SIGTERM']) process.on(sig, () => relay.close().then(() => process.exit(0)));
}

module.exports = { createRelay, PROTOCOL };
