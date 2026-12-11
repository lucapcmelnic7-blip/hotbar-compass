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
			final long started = System.currentTimeMillis();
			Partial(int n) { parts = new byte[n][]; }
		}

		private final SecretKeySpec key;
		private final int expectDir;
		private final Map<Key, Partial> partial = new ConcurrentHashMap<>();
		private final Map<String, Long> lastSeq = new ConcurrentHashMap<>();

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
				byte[] frame = new byte[plain.length - 8];
				System.arraycopy(plain, 8, frame, 0, frame.length);
				return new Object[]{sid, frame};
			} catch (Exception e) {
				return null; // wrong key or tampered
			}
		}

		void forget(String sid) {
			lastSeq.remove(sid);
		}

		private void cleanup() {
			long now = System.currentTimeMillis();
			partial.values().removeIf(p -> now - p.started > 30_000);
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

	// ------------------------------------------------------------------ host side

	/**
	 * Listens for teammates on every public broker at once, so it doesn't matter which one
	 * their network can reach. Each new session becomes a {@link Pipe} for the host.
	 */
	static final class HostListener {
		private final String code;
		private final String box;
		private final Consumer<Pipe> accept;
		private final SecretKeySpec key;
		private final Assembler assembler;
		private final Map<String, LinkPipe> sessions = new ConcurrentHashMap<>();
		private final List<Mqtt> conns = new ArrayList<>();
		private final AtomicInteger msgIds = new AtomicInteger(RND.nextInt());
		private volatile boolean stopped;

		HostListener(String code, boolean backup, Consumer<Pipe> accept) {
			this.code = code;
			this.box = backup ? "b" : "h";
			this.accept = accept;
			this.key = key(code);
			this.assembler = new Assembler(key, 0);
			for (String broker : Mqtt.brokers()) {
				Thread t = new Thread(() -> keepConnected(broker), "Deflink link " + broker);
				t.setDaemon(true);
				t.start();
			}
		}

		/** How many brokers we're reachable on right now. */
		int brokersUp() {
			synchronized (conns) {
				int n = 0;
				for (Mqtt m : conns) if (!m.isClosed()) n++;
				return n;
			}
		}

		private void keepConnected(String broker) {
			int wait = 1;
			while (!stopped) {
				Mqtt[] holder = new Mqtt[1];
				long began = System.currentTimeMillis();
				try {
					Object lock = new Object();
					holder[0] = new Mqtt(broker, (t, payload) -> onMessage(holder, payload), () -> { synchronized (lock) { lock.notifyAll(); } });
					holder[0].subscribe(topic(code, box));
					synchronized (conns) { conns.add(holder[0]); }
					synchronized (lock) {
						while (!stopped && !holder[0].isClosed()) lock.wait(5000);
					}
				} catch (Exception e) {
					DeflinkClient.LOGGER.debug("Broker {} unavailable: {}", broker, e.toString());
				} finally {
					if (holder[0] != null) {
						holder[0].close();
						synchronized (conns) { conns.remove(holder[0]); }
					}
				}
				// came back quickly before: retry fast; a broker that keeps failing waits longer (max 15s)
				wait = System.currentTimeMillis() - began > 60_000 ? 1 : Math.min(wait * 2, 15);
				if (!stopped) sleep(wait * 1000L);
			}
		}

		private void onMessage(Mqtt[] via, byte[] payload) {
			Object[] got = assembler.add(payload);
			if (got == null) return;
			String sid = (String) got[0];
			byte[] frame = (byte[]) got[1];
			LinkPipe p = sessions.get(sid);
			if (p == null) {
				if (sessions.size() >= 64) return;
				Mqtt broker = via[0];
				byte[] sessionBytes = HexFormat.of().parseHex(sid);
				String replyTopic = topic(code, "c/" + sid);
				LinkPipe np = new LinkPipe((data, seq) -> {
					for (byte[] chunk : seal(key, 1, sessionBytes, seq, msgIds.incrementAndGet(), data)) broker.publish(replyTopic, chunk);
				}, () -> { sessions.remove(sid); assembler.forget(sid); });
				sessions.put(sid, np);
				np.feed(frame);
				accept.accept(np);
				return;
			}
			p.feed(frame);
		}

		void stop() {
			stopped = true;
			synchronized (conns) {
				for (Mqtt m : new ArrayList<>(conns)) m.close();
			}
			for (LinkPipe p : new ArrayList<>(sessions.values())) p.close();
		}
	}

	// ------------------------------------------------------------------ client side

	/** Opens a session to the host (or backup host) of this team code, through one broker. */
	static Pipe connect(String code, boolean backupBox, String broker) throws IOException {
		SecretKeySpec key = key(code);
		byte[] session = new byte[8];
		RND.nextBytes(session);
		String sid = HexFormat.of().formatHex(session);
		Assembler asm = new Assembler(key, 1);
		LinkPipe[] pipe = new LinkPipe[1];
		Mqtt mqtt = new Mqtt(broker, (t, payload) -> {
			Object[] got = asm.add(payload);
			if (got != null && sid.equals(got[0]) && pipe[0] != null) pipe[0].feed((byte[]) got[1]);
		}, () -> { if (pipe[0] != null) pipe[0].close(); });
		try {
			mqtt.subscribe(topic(code, "c/" + sid));
		} catch (IOException e) {
			mqtt.close();
			throw e;
		}
		String hostTopic = topic(code, backupBox ? "b" : "h");
		AtomicInteger ids = new AtomicInteger(RND.nextInt());
		pipe[0] = new LinkPipe((data, seq) -> {
			for (byte[] chunk : seal(key, 0, session, seq, ids.incrementAndGet(), data)) mqtt.publish(hostTopic, chunk);
		}, mqtt::close);
		return pipe[0];
	}

	private static void sleep(long ms) {
		try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
	}
}
