'use strict';
// Storage for the relay. Uses Node's built-in SQLite (Node 22.5+), so there are no native packages to install.
const { DatabaseSync } = require('node:sqlite');
const fs = require('node:fs');
const path = require('node:path');

function open(file) {
  fs.mkdirSync(path.dirname(path.resolve(file)), { recursive: true });
  const db = new DatabaseSync(file);
  db.exec(`
    PRAGMA journal_mode = WAL;
    PRAGMA foreign_keys = ON;
    CREATE TABLE IF NOT EXISTS users (
      uuid TEXT PRIMARY KEY,
      name TEXT NOT NULL,
      name_lower TEXT NOT NULL,
      created INTEGER NOT NULL,
      last_seen INTEGER NOT NULL,
      who_msg TEXT NOT NULL DEFAULT 'friends',
      banned INTEGER NOT NULL DEFAULT 0
    );
    CREATE INDEX IF NOT EXISTS users_name ON users(name_lower);
    CREATE TABLE IF NOT EXISTS friends (
      a TEXT NOT NULL, b TEXT NOT NULL, since INTEGER NOT NULL,
      PRIMARY KEY (a, b)
    );
    CREATE TABLE IF NOT EXISTS requests (
      from_u TEXT NOT NULL, to_u TEXT NOT NULL, ts INTEGER NOT NULL,
      PRIMARY KEY (from_u, to_u)
    );
    CREATE TABLE IF NOT EXISTS blocks (
      blocker TEXT NOT NULL, blocked TEXT NOT NULL,
      PRIMARY KEY (blocker, blocked)
    );
    CREATE TABLE IF NOT EXISTS queue (
      id TEXT PRIMARY KEY, from_u TEXT NOT NULL, to_u TEXT NOT NULL,
      text TEXT NOT NULL, ts INTEGER NOT NULL
    );
    CREATE INDEX IF NOT EXISTS queue_to ON queue(to_u);
    CREATE TABLE IF NOT EXISTS reports (
      id INTEGER PRIMARY KEY AUTOINCREMENT,
      reporter TEXT NOT NULL, target TEXT NOT NULL,
      reason TEXT NOT NULL, evidence TEXT NOT NULL, ts INTEGER NOT NULL,
      handled INTEGER NOT NULL DEFAULT 0
    );
  `);

  const q = (sql) => db.prepare(sql);
  const s = {
    upsertUser: q(`INSERT INTO users (uuid, name, name_lower, created, last_seen) VALUES (?, ?, ?, ?, ?)
                   ON CONFLICT(uuid) DO UPDATE SET name = excluded.name, name_lower = excluded.name_lower, last_seen = excluded.last_seen`),
    touchUser: q('UPDATE users SET last_seen = ? WHERE uuid = ?'),
    getUser: q('SELECT * FROM users WHERE uuid = ?'),
    findByName: q('SELECT * FROM users WHERE name_lower = ? ORDER BY last_seen DESC LIMIT 1'),
    setWhoMsg: q('UPDATE users SET who_msg = ? WHERE uuid = ?'),
    setBanned: q('UPDATE users SET banned = ? WHERE uuid = ?'),

    friendsOf: q('SELECT u.uuid, u.name, u.last_seen FROM friends f JOIN users u ON u.uuid = f.b WHERE f.a = ?'),
    areFriends: q('SELECT 1 FROM friends WHERE a = ? AND b = ?'),
    addFriend: q('INSERT OR IGNORE INTO friends (a, b, since) VALUES (?, ?, ?)'),
    removeFriend: q('DELETE FROM friends WHERE (a = ? AND b = ?) OR (a = ? AND b = ?)'),
    countFriends: q('SELECT COUNT(*) AS n FROM friends WHERE a = ?'),

    addRequest: q('INSERT OR IGNORE INTO requests (from_u, to_u, ts) VALUES (?, ?, ?)'),
    hasRequest: q('SELECT 1 FROM requests WHERE from_u = ? AND to_u = ?'),
    delRequest: q('DELETE FROM requests WHERE from_u = ? AND to_u = ?'),
    delRequestsBetween: q('DELETE FROM requests WHERE (from_u = ? AND to_u = ?) OR (from_u = ? AND to_u = ?)'),
    incoming: q('SELECT u.uuid, u.name FROM requests r JOIN users u ON u.uuid = r.from_u WHERE r.to_u = ? ORDER BY r.ts'),
    outgoing: q('SELECT u.uuid, u.name FROM requests r JOIN users u ON u.uuid = r.to_u WHERE r.from_u = ? ORDER BY r.ts'),
    countOutgoing: q('SELECT COUNT(*) AS n FROM requests WHERE from_u = ?'),

    block: q('INSERT OR IGNORE INTO blocks (blocker, blocked) VALUES (?, ?)'),
    unblock: q('DELETE FROM blocks WHERE blocker = ? AND blocked = ?'),
    isBlocked: q('SELECT 1 FROM blocks WHERE blocker = ? AND blocked = ?'),
    blockedBy: q('SELECT u.uuid, u.name FROM blocks b JOIN users u ON u.uuid = b.blocked WHERE b.blocker = ?'),

    enqueue: q('INSERT INTO queue (id, from_u, to_u, text, ts) VALUES (?, ?, ?, ?, ?)'),
    queuedFor: q(`SELECT q.id, q.from_u, u.name AS from_name, q.text, q.ts FROM queue q
                  JOIN users u ON u.uuid = q.from_u WHERE q.to_u = ? ORDER BY q.ts LIMIT 500`),
    ackQueued: q('DELETE FROM queue WHERE id = ? AND to_u = ?'),
    expireQueue: q('DELETE FROM queue WHERE ts < ?'),

    addReport: q('INSERT INTO reports (reporter, target, reason, evidence, ts) VALUES (?, ?, ?, ?, ?)'),
    countRecentReports: q('SELECT COUNT(*) AS n FROM reports WHERE reporter = ? AND ts > ?'),
    openReports: q(`SELECT r.*, a.name AS reporter_name, b.name AS target_name FROM reports r
                    LEFT JOIN users a ON a.uuid = r.reporter LEFT JOIN users b ON b.uuid = r.target
                    WHERE r.handled = 0 ORDER BY r.ts`),
    handleReport: q('UPDATE reports SET handled = 1 WHERE id = ?'),
  };
  return { db, s };
}

module.exports = { open };
