package dev.luca.deflink.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.ByteBuffer;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * A straight line between two teammates' PCs (UDP), for screen share. Far faster than going through relays and the host.
 *
 * The two sides swap addresses and one-off keys over the team connection, then both send to each other at the same time,
 * which opens a way through most home routers. Everything is encrypted (X25519 + AES-GCM). Lost packets are sent again,
 * and the speed follows what the line can take. If no way opens in a few seconds, callers keep using the team connection.
 *
 * A direct line shows both PCs' internet addresses to each other, so it's only made when someone watches a screen,
 * and it can be turned off (Settings > Privacy).
 */
public final class Direct {
	public interface Signal { void send(String uuid, JsonObject m); }
	public interface Receiver { void message(String uuid, int kind, byte[] data); }

	static final int MTU = 1180;
	private static final int HEAD = 13; // magic, connection id, counter
	private static final int HELLO = 1, DATA = 2, ACK = 3, BYE = 4;
	private static final SecureRandom RND = new SecureRandom();

	private final Signal signal;
	private final Receiver receiver;
	private final String me;
	private final Map<String, Peer> peers = new ConcurrentHashMap<>();
	private final Map<Integer, Peer> byId = new ConcurrentHashMap<>();
	private DatagramSocket socket;
	private volatile InetSocketAddress mapped;
	private volatile boolean closed;
	private long stunAt;
	private byte[] stunId = new byte[12];
	/** Tests: throws away packets. */
	java.util.function.Predicate<byte[]> dropTest;

	public Direct(String myUuid, Signal signal, Receiver receiver) {
		this.me = myUuid;
		this.signal = signal;
		this.receiver = receiver;
	}

	// ------------------------------------------------------------------ using it

	/** Try to open a line to a teammate (does nothing if there is one, or if it failed less than a minute ago). */
	public synchronized void open(String uuid) {
		Peer p = peers.get(uuid);
		long now = now();
		if (p != null && (!p.dead || now - p.born < 60_000)) return;
		if (!ready()) return;
		if (p != null) byId.remove(p.id);
		p = new Peer(uuid, RND.nextInt(), Ident.newExchangeKey(), me.compareTo(uuid) < 0);
		p.asked = true;
		peers.put(uuid, p);
		byId.put(p.id, p);
		offer(p, "offer");
	}

	private void offer(Peer p, String op) {
		JsonObject m = new JsonObject();
		m.addProperty("op", op);
		m.addProperty("id", p.id);
		m.addProperty("key", Ident.pub(p.mine));
		JsonArray a = new JsonArray();
		for (InetSocketAddress c : candidates()) a.add(c.getAddress().getHostAddress() + ":" + c.getPort());
		m.add("at", a);
		signal.send(p.uuid, m);
	}

	/** An offer or answer from a teammate (arrived over the team connection). */
	public synchronized void signalled(String from, JsonObject m, boolean allowed) {
		String op = Wire.str(m, "op", "");
		if (!allowed) return;
		if (!ready()) return;
		try {
			Peer p = peers.get(from);
			if (op.equals("offer")) {
				int id = Wire.num(m, "id", 0);
				// both asked at once: the one with the smaller id string keeps its own offer
				if (p != null && p.asked && !p.dead && !p.up && p.remotePub == null && me.compareTo(from) < 0) return;
				if (p != null) byId.remove(p.id);
				p = new Peer(from, id, Ident.newExchangeKey(), me.compareTo(from) < 0);
				peers.put(from, p);
				byId.put(id, p);
				p.agree(Wire.str(m, "key", ""), m);
				offer(p, "answer");
			} else if (op.equals("answer") && p != null && p.asked && p.id == Wire.num(m, "id", 0) && p.remotePub == null) {
				p.agree(Wire.str(m, "key", ""), m);
			}
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Bad direct-line offer", e);
		}
	}

	public boolean up(String uuid) {
		Peer p = peers.get(uuid);
		return p != null && p.up && !p.dead;
	}

	/** Bytes per second the line can take right now. */
	public long speed(String uuid) {
		Peer p = peers.get(uuid);
		return p == null ? 0 : (long) p.rate;
	}

	/** Bytes waiting to go out. */
	public long backlog(String uuid) {
		Peer p = peers.get(uuid);
		if (p == null) return 0;
		synchronized (p) { return p.queued + (long) p.flight.size() * MTU; }
	}

	public int ping(String uuid) {
		Peer p = peers.get(uuid);
		return p == null ? -1 : (int) p.srtt;
	}

	/** Send a message (any size up to 4 MB); arrives whole and in order. False = no line. */
	public boolean send(String uuid, int kind, byte[] data, int len) {
		Peer p = peers.get(uuid);
		if (p == null || !p.up || p.dead || len > 4_000_000) return false;
		synchronized (p) {
			if (p.queued > 24_000_000) return false;
			int max = MTU - HEAD - 16 - 6;
			for (int at = 0; at < len || at == 0; at += max) {
				int n = Math.min(max, len - at);
				byte[] b = new byte[6 + n];
				ByteBuffer.wrap(b).put((byte) DATA).putInt(p.nextSeq++).put((byte) ((at == 0 ? 0x80 : 0) | (at + n >= len ? 0x40 : 0) | kind & 0x3F));
				System.arraycopy(data, at, b, 6, n);
				p.queue.add(b);
				p.queued += b.length;
				if (n == 0) break;
			}
		}
		return true;
	}

	public void close(String uuid) {
		Peer p = peers.remove(uuid);
		if (p == null) return;
		byId.remove(p.id);
		if (p.up) for (int i = 0; i < 4; i++) p.push(new byte[]{BYE}); // any one of them may get lost
		p.dead = true;
	}

	public synchronized void close() {
		closed = true;
		for (String u : new ArrayList<>(peers.keySet())) close(u);
		if (socket != null) socket.close();
	}

	/** Forget everyone (left the team), but stay usable. */
	public synchronized void reset() { for (String u : new ArrayList<>(peers.keySet())) close(u); }

	// ------------------------------------------------------------------ the socket

	private static long now() { return System.nanoTime() / 1_000_000; }

	private boolean ready() {
		if (closed) return false;
		if (socket != null && !socket.isClosed()) { stun(); return true; }
		try {
			socket = new DatagramSocket();
			socket.setReceiveBufferSize(2 << 20);
			socket.setSendBufferSize(1 << 20);
			DatagramSocket s = socket;
			thread(() -> readLoop(s), "Deflink direct in");
			thread(() -> sendLoop(s), "Deflink direct out");
			stun();
			// the first offer should already carry our public address
			long end = now() + 900;
			while (mapped == null && System.getProperty("deflink.nostun") == null && now() < end) Thread.sleep(20);
			return true;
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("No direct lines here", e);
			return false;
		}
	}

	private static void thread(Runnable r, String n) {
		Thread t = new Thread(r, n);
		t.setDaemon(true);
		t.start();
	}

	/** "What's my public address?" (a public service every video-call app uses) */
	private static final String[] STUN = {"stun.l.google.com:19302", "stun.cloudflare.com:3478"};

	private void stun() {
		if (System.getProperty("deflink.nostun") != null) return;
		long t = now();
		if (t - stunAt < 20_000) return;
		stunAt = t;
		DatagramSocket s = socket;
		thread(() -> {
			RND.nextBytes(stunId);
			byte[] q = ByteBuffer.allocate(20).putShort((short) 1).putShort((short) 0).putInt(0x2112A442).put(stunId).array();
			for (int k = 0; k < 3; k++) for (String h : STUN) try {
				int c = h.indexOf(':');
				for (InetAddress a : InetAddress.getAllByName(h.substring(0, c))) if (a instanceof Inet4Address) {
					s.send(new DatagramPacket(q, 20, a, Integer.parseInt(h.substring(c + 1))));
					break;
				}
				Thread.sleep(120);
			} catch (Exception ignored) {}
		}, "Deflink direct address");
	}

	private boolean stunReply(byte[] b, int n) {
		if (n < 20 || b[0] != 1 || b[1] != 1) return false;
		ByteBuffer bb = ByteBuffer.wrap(b, 0, n);
		if (bb.getInt(4) != 0x2112A442) return false;
		for (int i = 0; i < 12; i++) if (b[8 + i] != stunId[i]) return true;
		int p = 20;
		while (p + 4 <= n) {
			int type = bb.getShort(p) & 0xFFFF, len = bb.getShort(p + 2) & 0xFFFF;
			if (p + 4 + len > n) break;
			if ((type == 0x20 || type == 1) && len >= 8 && b[p + 5] == 1) {
				int port = bb.getShort(p + 6) & 0xFFFF, ip = bb.getInt(p + 8);
				if (type == 0x20) { port ^= 0x2112; ip ^= 0x2112A442; }
				try { mapped = new InetSocketAddress(InetAddress.getByAddress(ByteBuffer.allocate(4).putInt(ip).array()), port); } catch (Exception ignored) {}
				return true;
			}
			p += 4 + (len + 3 & ~3);
		}
		return true;
	}

	private List<InetSocketAddress> candidates() {
		List<InetSocketAddress> out = new ArrayList<>();
		try {
			for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
				if (!ni.isUp() || ni.isLoopback() && System.getProperty("deflink.nostun") == null) continue;
				for (InetAddress a : Collections.list(ni.getInetAddresses())) if (a instanceof Inet4Address && out.size() < 6) out.add(new InetSocketAddress(a, socket.getLocalPort()));
			}
		} catch (Exception ignored) {}
		if (mapped != null) out.add(mapped);
		return out;
	}

	private void readLoop(DatagramSocket s) {
		byte[] buf = new byte[2048];
		DatagramPacket d = new DatagramPacket(buf, buf.length);
		while (!s.isClosed()) {
			try {
				d.setLength(buf.length);
				s.receive(d);
				int n = d.getLength();
				if (stunReply(buf, n)) continue;
				if (n < HEAD + 17 || buf[0] != 'd') continue;
				if (dropTest != null && dropTest.test(buf)) continue;
				ByteBuffer bb = ByteBuffer.wrap(buf, 1, 12);
				Peer p = byId.get(bb.getInt());
				if (p != null) p.received(bb.getLong(), buf, n, (InetSocketAddress) d.getSocketAddress());
			} catch (Exception e) {
				if (s.isClosed()) return;
			}
		}
	}

	private void sendLoop(DatagramSocket s) {
		while (!s.isClosed()) {
			boolean busy = false;
			for (Peer p : peers.values()) try { busy |= p.pump(); } catch (Exception e) { DeflinkClient.LOGGER.debug("Direct line", e); }
			try { Thread.sleep(busy ? 1 : peers.isEmpty() ? 50 : 4); } catch (InterruptedException e) { return; }
		}
	}

	// ------------------------------------------------------------------ one teammate

	private static final class Sent {
		final byte[] b;
		long at;
		int tries;
		Sent(byte[] b) { this.b = b; }
	}

	private final class Peer {
		final String uuid;
		final int id;
		final KeyPair mine;
		final byte dir; // so the two sides never use the same nonce
		final long born = now();
		boolean asked;
		volatile String remotePub;
		SecretKeySpec key;
		final Set<InetSocketAddress> tries = new HashSet<>();
		volatile InetSocketAddress to;
		volatile boolean up, dead, heard;
		long counter, lastHeard, lastHello, lastHelloFast;

		// sending
		int nextSeq = 1;
		final ArrayDeque<byte[]> queue = new ArrayDeque<>();
		long queued;
		final TreeMap<Integer, Sent> flight = new TreeMap<>();
		double rate = 600_000, budget;
		double srtt = 80, minRtt = 10_000;
		long lastPump = now(), roundAt = now(), minRttAt = now();
		int roundSent, roundLost;
		long roundBytes;
		boolean roundFull, slowStart = true;

		// receiving
		int expect = 1;
		final TreeMap<Integer, byte[]> early = new TreeMap<>();
		final java.io.ByteArrayOutputStream msg = new java.io.ByteArrayOutputStream();
		int unacked;
		long ackDue, echo, echoAt;

		Peer(String uuid, int id, KeyPair mine, boolean first) {
			this.uuid = uuid; this.id = id; this.mine = mine; this.dir = (byte) (first ? 1 : 2);
		}

		synchronized void agree(String pub, JsonObject m) throws Exception {
			key = Ident.shared(mine.getPrivate(), pub);
			if (m.has("at") && m.get("at").isJsonArray()) for (JsonElement e : m.getAsJsonArray("at")) {
				String a = e.getAsString();
				if (!a.matches("\\d{1,3}(\\.\\d{1,3}){3}:\\d{1,5}") || tries.size() >= 10) continue;
				int c = a.indexOf(':'), port = Integer.parseInt(a.substring(c + 1));
				InetAddress ip = InetAddress.getByName(a.substring(0, c));
				if (port < 1024 || port > 65535 || ip.isMulticastAddress() || ip.isAnyLocalAddress()) continue;
				tries.add(new InetSocketAddress(ip, port));
			}
			remotePub = pub;
		}

		private void push(byte[] plain) {
			InetSocketAddress t = to;
			if (t != null) push(plain, t);
		}

		private synchronized void push(byte[] plain, InetSocketAddress t) {
			try {
				long c = ++counter;
				byte[] out = new byte[HEAD + plain.length + 16];
				ByteBuffer.wrap(out).put((byte) 'd').putInt(id).putLong(c);
				Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
				ci.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce(dir, c)));
				ci.doFinal(plain, 0, plain.length, out, HEAD);
				socket.send(new DatagramPacket(out, out.length, t));
			} catch (Exception ignored) {
				// unreachable address: the others may work
			}
		}

		private byte[] nonce(byte d, long c) { return ByteBuffer.allocate(12).put(d).put((byte) 0).putShort((short) 0).putLong(c).array(); }

		void received(long c, byte[] buf, int n, InetSocketAddress from) {
			if (dead || key == null) return;
			byte[] b;
			try {
				Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
				ci.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, nonce((byte) (3 - dir), c)));
				b = ci.doFinal(buf, HEAD, n - HEAD);
			} catch (Exception e) {
				return; // not from them
			}
			if (b.length == 0) return;
			List<byte[]> done = new ArrayList<>();
			synchronized (this) {
				lastHeard = now();
				if (!heard || to == null) { to = from; heard = true; }
				switch (b[0]) {
					case HELLO -> {
						// they say whether they hear us too: then the line is open both ways
						if (b.length > 1 && b[1] == 1) { if (!up) { up = true; DeflinkClient.LOGGER.info("Direct line open"); } }
						else if (now() - lastHelloFast > 20) { lastHelloFast = now(); push(new byte[]{HELLO, 1}, from); }
					}
					case DATA -> data(b, done);
					case ACK -> ack(b);
					case BYE -> dead = true;
					default -> {}
				}
			}
			for (byte[] m : done) try {
				receiver.message(uuid, m[0], java.util.Arrays.copyOfRange(m, 1, m.length));
			} catch (Exception e) {
				DeflinkClient.LOGGER.debug("Direct message", e);
			}
		}

		private void data(byte[] b, List<byte[]> done) {
			int seq = ByteBuffer.wrap(b, 1, 4).getInt();
			echo = seq;
			echoAt = now();
			unacked++;
			if (ackDue == 0) ackDue = now() + 8;
			if (seq < expect || seq > expect + 30_000) return;
			early.putIfAbsent(seq, b);
			if (seq != expect) ackDue = Math.min(ackDue, now() + 2); // a gap: tell them soon
			byte[] x;
			while ((x = early.remove(expect)) != null) {
				expect++;
				if ((x[5] & 0x80) != 0) { msg.reset(); msg.write(x[5] & 0x3F); }
				msg.write(x, 6, x.length - 6);
				if ((x[5] & 0x40) != 0) { done.add(msg.toByteArray()); msg.reset(); }
				if (msg.size() > 5_000_000) { msg.reset(); dead = true; }
			}
		}

		private void sendAck() {
			ackDue = 0;
			unacked = 0;
			// everything up to "expect" arrived, plus a map of the next 512
			ByteBuffer a = ByteBuffer.allocate(1 + 4 + 4 + 2 + 64);
			a.put((byte) ACK).putInt(expect).putInt((int) echo).putShort((short) Math.min(30_000, now() - echoAt));
			byte[] map = new byte[64];
			for (int s : early.keySet()) { int k = s - expect; if (k >= 512) break; map[k >> 3] |= (byte) (1 << (k & 7)); }
			a.put(map);
			push(a.array());
		}

		private void ack(byte[] b) {
			if (b.length < 75) return;
			ByteBuffer a = ByteBuffer.wrap(b, 1, 74);
			int cum = a.getInt(), ech = a.getInt(), held = a.getShort();
			long t = now();
			Sent e = flight.get(ech);
			if (e != null && e.tries == 1) {
				double rtt = Math.max(1, t - e.at - held);
				srtt = srtt * 0.875 + rtt * 0.125;
				if (rtt < minRtt || t - minRttAt > 15_000) { minRtt = rtt; minRttAt = t; }
			}
			while (!flight.isEmpty() && flight.firstKey() < cum) { roundBytes += flight.pollFirstEntry().getValue().b.length; }
			int top = 0;
			for (int k = 0; k < 512; k++) if ((b[11 + (k >> 3)] >> (k & 7) & 1) != 0) {
				top = cum + k;
				Sent s = flight.remove(top);
				if (s != null) roundBytes += s.b.length;
			}
			// missing although later ones arrived: lost, send again
			if (top > 0) for (Map.Entry<Integer, Sent> s : flight.headMap(top - 2).entrySet()) {
				Sent x = s.getValue();
				if (t - x.at > srtt * 1.1 + 14) { roundLost++; again(x, t); }
			}
		}

		private void again(Sent x, long t) {
			x.at = t;
			x.tries++;
			budget -= x.b.length + HEAD + 44;
			push(x.b);
		}

		/** Sends what may go out now. Returns true while there's more to do. */
		synchronized boolean pump() {
			long t = now();
			if (dead) return false;
			if (key == null) { if (t - born > 12_000) dead = true; return false; }
			if (!up || t - lastHello > 1000) {
				if (!up && t - born > 9_000) { dead = true; DeflinkClient.LOGGER.info("No direct line possible, using the team connection"); return false; }
				if (t - lastHello > (up ? 1000 : 90)) {
					lastHello = t;
					byte[] h = {HELLO, (byte) (heard ? 1 : 0)};
					if (to != null) push(h);
					if (!up) for (InetSocketAddress a : tries) if (!a.equals(to)) push(h, a);
				}
			}
			if (!up) return false;
			if (t - lastHeard > 7_000) { dead = true; return false; }
			if (ackDue != 0 && (t >= ackDue || unacked >= 12)) sendAck();
			budget = Math.min(budget + rate * (t - lastPump) / 1000.0, Math.max(6 * MTU, rate * 0.012));
			lastPump = t;
			// nothing heard about a packet for a long time: again
			double rto = Math.max(60, srtt * 2 + 30);
			for (Sent x : flight.values()) {
				if (budget <= 0) break;
				if (t - x.at > rto * Math.min(4, x.tries)) { roundLost++; again(x, t); }
			}
			double window = Math.max(16 * MTU, rate * (Math.max(srtt, 20) + 60) / 1000.0);
			while (budget > 0 && !queue.isEmpty() && (long) flight.size() * MTU < window) {
				byte[] b = queue.poll();
				queued -= b.length;
				Sent x = new Sent(b);
				flight.put(ByteBuffer.wrap(b, 1, 4).getInt(), x);
				x.at = t;
				x.tries = 1;
				budget -= b.length + HEAD + 44;
				roundSent++;
				push(b);
			}
			if (!queue.isEmpty()) roundFull = true;
			if (t - roundAt > Math.max(60, srtt)) {
				double lost = roundSent == 0 ? 0 : roundLost / (double) (roundSent + roundLost);
				boolean late = srtt > minRtt * 1.6 + 45; // packets pile up in a router somewhere
				double good = roundBytes * 1000.0 / Math.max(1, t - roundAt); // what really arrived
				if (lost > 0.22 || late) { rate = Math.max(120_000, Math.max(rate * 0.7, Math.min(rate * 0.95, good * 0.95))); slowStart = false; }
				else if (roundFull && lost >= 0.04) { rate = Math.min(14_000_000, rate * (slowStart ? 1.15 : 1.015) + 2000); } // a line that just loses a little all the time
				else if (roundFull && lost < 0.04) rate = Math.min(14_000_000, rate * (slowStart ? 1.35 : 1.06) + 4000);
				roundAt = t;
				roundSent = roundLost = 0;
				roundBytes = 0;
				roundFull = false;
			}
			return !queue.isEmpty() || !flight.isEmpty() || ackDue != 0;
		}
	}
}
