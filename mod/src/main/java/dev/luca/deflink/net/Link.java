package dev.luca.deflink.net;

import dev.luca.deflink.DeflinkClient;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * "Team code" connections: no port forwarding, no tunnel, just the mod.
 *
 * Host and teammates meet on free public MQTT brokers. The team code decides where they meet
 * (a topic nobody can guess) and the key everything is encrypted with (AES-GCM), so the broker
 * and anyone else only see noise. On top of that, every connection is a normal Deflink session:
 * the Minecraft account check and the host's approval still apply.
 */
public final class Link {
	private Link() {}

	static final int CHUNK = 30_000;
	private static final SecureRandom RND = new SecureRandom();
	private static final Map<String, SecretKeySpec> KEYS = new ConcurrentHashMap<>();

	// ------------------------------------------------------------------ team code

	private static final String ABC = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

	/** A new team code like DFL-7K2P-QX9M-4HTR (60 random bits). */
	public static String newCode() {
		StringBuilder sb = new StringBuilder("DFL");
		for (int g = 0; g < 3; g++) {
			sb.append('-');
			for (int i = 0; i < 4; i++) sb.append(ABC.charAt(RND.nextInt(ABC.length())));
		}
		return sb.toString();
	}

	/** Upper-case, no spaces, so "dfl-7k2p qx9m-4htr" still works. */
	public static String normalize(String code) {
		String c = code == null ? "" : code.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s_]+", "-");
		if (c.matches("[A-Z0-9]{3}[A-Z0-9]{12}")) c = c.substring(0, 3) + "-" + c.substring(3, 7) + "-" + c.substring(7, 11) + "-" + c.substring(11);
		return c;
	}

	/** Team codes made by "Create team" (old short invite codes are for direct connections only). */
	public static boolean isTeamCode(String code) {
		return normalize(code).matches("DFL-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}");
	}

	static String topic(String code, String box) {
		try {
			byte[] h = MessageDigest.getInstance("SHA-256").digest(("deflink-topic|" + normalize(code)).getBytes(StandardCharsets.UTF_8));
			return "dfl1/" + HexFormat.of().formatHex(h, 0, 16) + "/" + box;
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	static SecretKeySpec key(String code) {
		return KEYS.computeIfAbsent(normalize(code), c -> {
			try {
				PBEKeySpec spec = new PBEKeySpec(c.toCharArray(), "deflink-key-v1".getBytes(StandardCharsets.UTF_8), 60_000, 256);
				byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
				return new SecretKeySpec(k, "AES");
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
	}

	// ------------------------------------------------------------------ envelopes

	/*
	 * One message on the broker = one chunk:
	 *   'D' 1 dir session(8) msgId(4) index(2) count(2) | piece of ciphertext
	 * The full ciphertext = nonce(12) + AES-GCM( seq(8) + frame ), with 'D' 1 dir session as extra data.
	 */
	private static final int HEAD = 19;

	static List<byte[]> seal(SecretKeySpec key, int dir, byte[] session, long seq, int msgId, byte[] frame) throws Exception {
		byte[] nonce = new byte[12];
		RND.nextBytes(nonce);
		Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
		c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
		c.updateAAD(aad(dir, session));
		byte[] plain = ByteBuffer.allocate(8 + frame.length).putLong(seq).put(frame).array();
		byte[] ct = c.doFinal(plain);
		byte[] all = ByteBuffer.allocate(12 + ct.length).put(nonce).put(ct).array();
		int count = Math.max(1, (all.length + CHUNK - 1) / CHUNK);
		if (count > 65535) throw new IOException("too big");
		List<byte[]> out = new ArrayList<>(count);
		for (int i = 0; i < count; i++) {
			int from = i * CHUNK, len = Math.min(CHUNK, all.length - from);
			ByteBuffer b = ByteBuffer.allocate(HEAD + len);
			b.put((byte) 'D').put((byte) 1).put((byte) dir).put(session).putInt(msgId).putShort((short) i).putShort((short) count);
			b.put(all, from, len);
			out.add(b.array());
		}
		return out;
	}

	private static byte[] aad(int dir, byte[] session) {
		return ByteBuffer.allocate(11).put((byte) 'D').put((byte) 1).put((byte) dir).put(session).array();
	}

	/** Puts chunks back together and decrypts them. One per receiving side. */
	static final class Assembler {
		private record Key(String session, int msgId) {}

		private static final class Partial {
			final byte[][] parts;
			int have;
			long touched = System.currentTimeMillis();
			Partial(int n) { parts = new byte[n][]; }
		}

		private final SecretKeySpec key;
		private final int expectDir;
		private final Map<Key, Partial> partial = new ConcurrentHashMap<>();
		private final Map<String, Long> lastSeq = new java.util.LinkedHashMap<>();

		Assembler(SecretKeySpec key, int expectDir) {
			this.key = key;
			this.expectDir = expectDir;
		}

		/** Returns {session hex, frame} when a whole message is in, else null. Junk and replays are dropped. */
		synchronized Object[] add(byte[] chunk) {
			if (chunk.length < HEAD || chunk[0] != 'D' || chunk[1] != 1 || chunk[2] != expectDir) return null;
			ByteBuffer b = ByteBuffer.wrap(chunk);
			b.position(3);
			byte[] session = new byte[8];
			b.get(session);
			int msgId = b.getInt();
			int idx = b.getShort() & 0xFFFF, count = b.getShort() & 0xFFFF;
			if (count == 0 || idx >= count || count > 600) return null;
			String sid = HexFormat.of().formatHex(session);
			byte[] piece = new byte[chunk.length - HEAD];
			b.get(piece);
			byte[] all;
			if (count == 1) {
				all = piece;
			} else {
				cleanup();
				Key k = new Key(sid, msgId);
				Partial p = partial.computeIfAbsent(k, x -> new Partial(count));
				if (p.parts.length != count || p.parts[idx] != null) return null;
				p.parts[idx] = piece;
				p.touched = System.currentTimeMillis();
				if (++p.have < count) return null;
				partial.remove(k);
				ByteArrayOutputStream o = new ByteArrayOutputStream();
				for (byte[] part : p.parts) o.writeBytes(part);
				all = o.toByteArray();
			}
			try {
				if (all.length < 12 + 16 + 8) return null;
				Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
				c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
				c.updateAAD(aad(expectDir, session));
				byte[] plain = c.doFinal(all, 12, all.length - 12);
				long seq = ByteBuffer.wrap(plain, 0, 8).getLong();
				Long last = lastSeq.get(sid);
				if (last != null && seq <= last) return null; // replayed
				lastSeq.put(sid, seq);
				trim();
				byte[] frame = new byte[plain.length - 8];
				System.arraycopy(plain, 8, frame, 0, frame.length);
				return new Object[]{sid, frame};
			} catch (Exception e) {
				return null; // wrong key or tampered
			}
		}

		/** Remembers the newest sessions only (a closed one stays remembered for a while, so old packets can't reopen it). */
		private void trim() {
			while (lastSeq.size() > 2000) lastSeq.remove(lastSeq.keySet().iterator().next());
		}

		private void cleanup() {
			long now = System.currentTimeMillis();
			partial.values().removeIf(p -> now - p.touched > 30_000);
		}
	}

	// ------------------------------------------------------------------ virtual pipe

	/** A {@link Pipe} whose bytes travel as encrypted broker messages. */
	static final class LinkPipe implements Pipe {
		interface Sender { void send(byte[] frame, long seq) throws Exception; }

		private final LinkedBlockingQueue<byte[]> inbox = new LinkedBlockingQueue<>();
		private final Sender sender;
		private final Runnable onClose;
		private final AtomicLong seq = new AtomicLong();
		private volatile int timeoutMs = 0;
		private volatile boolean closed;
		private static final byte[] EOF = new byte[0];

		LinkPipe(Sender sender, Runnable onClose) {
			this.sender = sender;
			this.onClose = onClose;
		}

		void feed(byte[] bytes) {
			if (!closed) inbox.add(bytes);
		}

		private final InputStream in = new InputStream() {
			private byte[] cur = new byte[0];
			private int pos = 0;

			private boolean fill() throws IOException {
				while (pos >= cur.length) {
					if (closed && inbox.isEmpty()) throw new EOFException();
					byte[] next;
					try {
						next = timeoutMs > 0 ? inbox.poll(timeoutMs, TimeUnit.MILLISECONDS) : inbox.take();
					} catch (InterruptedException e) {
						throw new EOFException();
					}
					if (next == null) throw new SocketTimeoutException("no data");
					if (next == EOF) throw new EOFException();
					cur = next;
					pos = 0;
				}
				return true;
			}

			@Override
			public int read() throws IOException {
				fill();
				return cur[pos++] & 0xFF;
			}

			@Override
			public int read(byte[] b, int off, int len) throws IOException {
				if (len == 0) return 0;
				fill();
				int n = Math.min(len, cur.length - pos);
				System.arraycopy(cur, pos, b, off, n);
				pos += n;
				return n;
			}
		};

		private final OutputStream out = new OutputStream() {
			private final ByteArrayOutputStream buf = new ByteArrayOutputStream();

			@Override
			public synchronized void write(int b) { buf.write(b); }

			@Override
			public synchronized void write(byte[] b, int off, int len) { buf.write(b, off, len); }

			/** Each flush (= one Deflink frame) becomes one encrypted message. */
			@Override
			public synchronized void flush() throws IOException {
				if (buf.size() == 0) return;
				if (closed) throw new EOFException();
				byte[] data = buf.toByteArray();
				buf.reset();
				try {
					sender.send(data, seq.incrementAndGet());
				} catch (IOException e) {
					throw e;
				} catch (Exception e) {
					throw new IOException(e);
				}
			}
		};

		public InputStream in() { return in; }
		public OutputStream out() { return out; }
		public void timeout(int ms) { timeoutMs = ms; }

		public void close() {
			if (closed) return;
			closed = true;
			inbox.add(EOF);
			if (onClose != null) onClose.run();
		}
	}

	// ------------------------------------------------------------------ small team notes

	/** Encrypts a short note for everyone holding the team code (see {@link #status}). */
	static byte[] box(String code, byte[] data) throws Exception {
		return seal(key(code), 2, new byte[8], System.currentTimeMillis(), RND.nextInt(), data).get(0);
	}

	static byte[] unbox(String code, byte[] payload) {
		Object[] got = new Assembler(key(code), 2).add(payload);
		return got == null ? null : (byte[]) got[1];
	}

	/** Where a team's host says "I'm here" (so waiting teammates connect at once) or "this team is gone". */
	static String statusTopic(String code) { return topic(code, "s"); }

	// ------------------------------------------------------------------ host side

	/**
	 * Listens for teammates on every public relay at once, so it doesn't matter which one
	 * their network can reach. Each new session becomes a {@link Pipe} for the host.
	 * A relay that drops and comes back doesn't end the sessions on it.
	 */
	static final class HostListener {
		private final String code, box;
		private final Consumer<Pipe> accept;
		private final SecretKeySpec key;
		private final Assembler assembler;
		private final Map<String, LinkPipe> sessions = new ConcurrentHashMap<>();
		private final List<Relay> relays = new ArrayList<>();
		private final AtomicInteger msgIds = new AtomicInteger(RND.nextInt());
		private volatile boolean stopped;

		HostListener(String code, boolean backup, Consumer<Pipe> accept) {
			this.code = code;
			this.box = backup ? "b" : "h";
			this.accept = accept;
			this.key = key(code);
			this.assembler = new Assembler(key, 0);
			for (String broker : Mqtt.brokers()) {
				Relay[] me = new Relay[1];
				// tell teammates who are waiting that we're here
				me[0] = new Relay(broker, () -> { if (me[0] != null) hello(me[0]); });
				me[0].listen(topic(code, box), payload -> onMessage(me[0], payload));
				relays.add(me[0]);
				if (me[0].up()) hello(me[0]);
			}
		}

		private void hello(Relay r) {
			if (stopped) return;
			try { r.tryPublish(statusTopic(code), box(code, "up".getBytes(StandardCharsets.UTF_8)), false); } catch (Exception ignored) {}
		}

		/** How many relays we're reachable on right now. */
		int brokersUp() {
			int n = 0;
			for (Relay r : relays) if (r.up()) n++;
			return n;
		}

		private void onMessage(Relay via, byte[] payload) {
			if (stopped) return;
			Object[] got = assembler.add(payload);
			if (got == null) return;
			String sid = (String) got[0];
			byte[] frame = (byte[]) got[1];
			LinkPipe p = sessions.get(sid);
			if (p == null) {
				if (sessions.size() >= 96) return;
				byte[] sessionBytes = HexFormat.of().parseHex(sid);
				String replyTopic = topic(code, "c/" + sid);
				LinkPipe np = new LinkPipe((data, seq) -> {
					for (byte[] chunk : seal(key, 1, sessionBytes, seq, msgIds.incrementAndGet(), data)) via.publish(replyTopic, chunk, false);
				}, () -> sessions.remove(sid));
				sessions.put(sid, np);
				np.feed(frame);
				accept.accept(np);
				return;
			}
			p.feed(frame);
		}

		/** The team is over: leave a note the relays keep, so teammates who were away find out too. */
		void gone(byte[] signed) {
			for (Relay r : relays) try { r.tryPublish(statusTopic(code), box(code, signed), true); } catch (Exception ignored) {}
		}

		void stop() {
			stopped = true;
			for (LinkPipe p : new ArrayList<>(sessions.values())) p.close();
			for (Relay r : relays) r.close();
		}
	}

	// ------------------------------------------------------------------ client side

	/** This PC's side: one lasting connection to each relay, shared by every attempt to reach a host. */
	static final class Hub {
		final List<Relay> relays = new ArrayList<>();
		private volatile String watching;
		private volatile Consumer<byte[]> onStatus;

		Hub() { for (String b : Mqtt.brokers()) relays.add(new Relay(b, null)); }

		int up() {
			int n = 0;
			for (Relay r : relays) if (r.up()) n++;
			return n;
		}

		/** Listen for the host's "I'm here" / "this team is gone" notes. */
		synchronized void watch(String code, Consumer<byte[]> handler) {
			onStatus = handler;
			if (code != null && code.equals(watching)) return;
			if (watching != null) for (Relay r : relays) r.unlisten(statusTopic(watching));
			watching = code;
			if (code != null) for (Relay r : relays) r.listen(statusTopic(code), payload -> {
				byte[] d = code.equals(watching) ? unbox(code, payload) : null;
				Consumer<byte[]> h = onStatus;
				if (d != null && h != null) h.accept(d);
			});
		}

		void close() { for (Relay r : relays) r.close(); }
	}

	/** Opens a session to the host (or stand-in host) of this team code, through one relay. */
	static Pipe connect(String code, boolean backupBox, Relay relay) {
		SecretKeySpec key = key(code);
		byte[] session = new byte[8];
		RND.nextBytes(session);
		String sid = HexFormat.of().formatHex(session);
		Assembler asm = new Assembler(key, 1);
		String mine = topic(code, "c/" + sid), hostTopic = topic(code, backupBox ? "b" : "h");
		AtomicInteger ids = new AtomicInteger(RND.nextInt());
		LinkPipe pipe = new LinkPipe((data, seq) -> {
			for (byte[] chunk : seal(key, 0, session, seq, ids.incrementAndGet(), data)) relay.publish(hostTopic, chunk, false);
		}, () -> relay.unlisten(mine));
		relay.listen(mine, payload -> {
			Object[] got = asm.add(payload);
			if (got != null && sid.equals(got[0])) pipe.feed((byte[]) got[1]);
		});
		return pipe;
	}
}
