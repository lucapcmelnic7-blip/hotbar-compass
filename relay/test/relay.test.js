'use strict';
// End-to-end test: starts a relay with DEV_AUTH and drives it with fake players.
const test = require('node:test');
const assert = require('node:assert');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const WebSocket = require('ws');
const { createRelay } = require('../src/server');

const uuidOf = (n) => require('node:crypto').createHash('md5').update(n).digest('hex');

class Player {
  constructor(port, name) { this.port = port; this.name = name; this.uuid = uuidOf(name); this.inbox = []; this.waiters = []; }
  connect() {
    return new Promise((resolve, reject) => {
      this.ws = new WebSocket(`ws://127.0.0.1:${this.port}`);
      this.ws.on('message', (raw) => {
        const m = JSON.parse(raw.toString());
        this.inbox.push(m);
        this.waiters = this.waiters.filter((w) => (w.pred(m) ? (w.resolve(m), false) : true));
      });
      this.ws.on('open', async () => {
        this.send({ t: 'hello', v: 1, name: this.name, uuid: this.uuid });
        await this.next('challenge');
        this.send({ t: 'auth' });
        this.ready = await this.next('ready');
        resolve(this);
      });
      this.ws.on('error', reject);
    });
  }
  send(o) { this.ws.send(JSON.stringify(o)); }
  next(type, pred = () => true, ms = 2000) {
    const found = this.inbox.find((m) => m.t === type && pred(m));
    if (found) { this.inbox.splice(this.inbox.indexOf(found), 1); return Promise.resolve(found); }
    return new Promise((resolve, reject) => {
      const w = { pred: (m) => m.t === type && pred(m), resolve: (m) => { this.inbox.splice(this.inbox.indexOf(m), 1); clearTimeout(timer); resolve(m); } };
      const timer = setTimeout(() => reject(new Error(`${this.name} waited for ${type}`)), ms);
      this.waiters.push(w);
    });
  }
  close() { return new Promise((r) => { this.ws.once('close', r); this.ws.close(); }); }
}

test('friends, presence, messages, offline queue, privacy, blocking, reports', async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'deflink-'));
  const relay = createRelay({ port: 0, dbPath: path.join(dir, 'db.sqlite'), devAuth: true, log: () => {} });
  const port = await relay.listen();
  try {
    const luca = await new Player(port, 'Luca').connect();
    const mira = await new Player(port, 'Mira').connect();
    assert.deepStrictEqual(luca.ready.friends, []);

    // unknown player
    luca.send({ t: 'friend_request', name: 'Nobody123', ref: 1 });
    assert.strictEqual((await luca.next('error')).code, 'unknown_player');

    // request + accept
    luca.send({ t: 'friend_request', name: 'mira', ref: 2 });
    assert.strictEqual((await luca.next('request_sent')).name, 'Mira');
    const inc = await mira.next('request_in');
    assert.strictEqual(inc.name, 'Luca');
    mira.send({ t: 'friend_accept', uuid: inc.uuid });
    const added = await luca.next('friend_added');
    assert.strictEqual(added.friend.name, 'Mira');
    assert.strictEqual(added.friend.online, true);
    await mira.next('friend_added');

    // presence with server, and hidden server
    mira.send({ t: 'presence', server: 'play.cubecraft.net', hidden: false });
    assert.strictEqual((await luca.next('presence')).server, 'play.cubecraft.net');
    mira.send({ t: 'presence', server: 'secret.smp', hidden: true });
    assert.strictEqual((await luca.next('presence')).server, 'hidden');

    // live message
    luca.send({ t: 'msg', to: mira.uuid, text: 'you free for a call?', ref: 3 });
    const ok = await luca.next('msg_ok');
    assert.strictEqual(ok.delivered, true);
    const got = await mira.next('msg');
    assert.strictEqual(got.text, 'you free for a call?');
    mira.send({ t: 'ack', ids: [got.id] });

    // too long
    luca.send({ t: 'msg', to: mira.uuid, text: 'x'.repeat(257), ref: 4 });
    assert.strictEqual((await luca.next('error')).code, 'too_long');

    // offline queue: Mira leaves, gets the message when she comes back, then acks it
    await mira.close();
    const off = await luca.next('presence', (m) => m.online === false);
    assert.strictEqual(off.uuid, mira.uuid);
    luca.send({ t: 'msg', to: mira.uuid, text: 'msg while offline', ref: 5 });
    assert.strictEqual((await luca.next('msg_ok')).delivered, false);
    const mira2 = await new Player(port, 'Mira').connect();
    const queued = await mira2.next('msg');
    assert.strictEqual(queued.text, 'msg while offline');
    mira2.send({ t: 'ack', ids: [queued.id] });
    await new Promise((r) => setTimeout(r, 100));
    const mira3probe = relay.store.queuedFor.all(mira2.uuid);
    assert.strictEqual(mira3probe.length, 0, 'acked messages are deleted from the relay');
    // the earlier acked live message is gone too
    assert.strictEqual(relay.store.queuedFor.all(mira2.uuid).length, 0);

    // privacy: strangers can't message by default (friends only)
    const tom = await new Player(port, 'Tom_the_Builder').connect();
    tom.send({ t: 'msg', to: luca.uuid, text: 'hi', ref: 6 });
    assert.strictEqual((await tom.next('error')).code, 'not_allowed');
    luca.send({ t: 'settings', whoCanMessage: 'everyone', ref: 7 });
    await luca.next('settings_ok');
    tom.send({ t: 'msg', to: luca.uuid, text: 'hi again', ref: 8 });
    await tom.next('msg_ok');
    assert.strictEqual((await luca.next('msg')).text, 'hi again');

    // blocking: Luca blocks Tom, Tom can no longer message, request silently dropped
    luca.send({ t: 'block', uuid: tom.uuid, ref: 9 });
    await luca.next('blocked');
    tom.send({ t: 'msg', to: luca.uuid, text: 'spam', ref: 10 });
    assert.strictEqual((await tom.next('error')).code, 'not_allowed');
    tom.send({ t: 'friend_request', name: 'Luca', ref: 11 });
    await tom.next('request_sent');
    await assert.rejects(luca.next('request_in', () => true, 300));

    // report with evidence
    luca.send({ t: 'report', uuid: tom.uuid, reason: 'spam', evidence: ['Tom: spam'], ref: 12 });
    await luca.next('report_ok');
    assert.strictEqual(relay.store.openReports.all().length, 1);

    // remove friend
    luca.send({ t: 'friend_remove', uuid: mira2.uuid, ref: 13 });
    await luca.next('friend_removed');
    assert.strictEqual((await mira2.next('friend_removed')).uuid, luca.uuid);

    // second login kicks the first
    const lucaAgain = await new Player(port, 'Luca').connect();
    assert.strictEqual((await luca.next('error')).code, 'replaced');
    await Promise.all([lucaAgain.close(), mira2.close(), tom.close()]);
  } finally {
    await relay.close();
  }
});
