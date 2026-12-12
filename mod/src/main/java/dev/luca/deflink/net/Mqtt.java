package dev.luca.deflink.net;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BiConsumer;

/**
 * A tiny MQTT 3.1.1 client (QoS 0 only) for free public message brokers.
 * Deflink uses these so teammates can find the host with just a code, no port forwarding or tunnel.
 * Everything sent through it is encrypted by {@link Link}; the broker only sees noise.
 */
final class Mqtt implements AutoCloseable {
	/** Public brokers, tried in this order. The host listens on all of them. */
	public static String[] brokers() {
		String test = System.getProperty("deflink.brokers");
		if (test != null && !test.isBlank()) return test.split(",");
		return new String[]{"broker.hivemq.com:1883", "broker.emqx.io:1883", "test.mosquitto.org:1883"};
	}

	private final Socket socket = new Socket();
	private final OutputStream out;
	private final DataInputStream in;
	private final BiConsumer<String, byte[]> onMessage;
	private final Runnable onClose;
	private final ScheduledExecutorService pinger = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread t = new Thread(r, "Deflink broker ping");
		t.setDaemon(true);
		return t;
	});
	private volatile boolean closed;
	private int packetId = 1;
	final String broker;

	/** Connects (blocking, ~a second). Messages arrive on a background thread. */
	Mqtt(String broker, BiConsumer<String, byte[]> onMessage, Runnable onClose) throws IOException {
		this.broker = broker;
		this.onMessage = onMessage;
		this.onClose = onClose;
		int colon = broker.lastIndexOf(':');
		String host = broker.substring(0, colon);
		int port = Integer.parseInt(broker.substring(colon + 1));
		socket.connect(new InetSocketAddress(host, port), 6000);
		socket.setTcpNoDelay(true);
		socket.setSoTimeout(10_000);
		out = new BufferedOutputStream(socket.getOutputStream());
		in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));

		// CONNECT
		byte[] rnd = new byte[8];
		new SecureRandom().nextBytes(rnd);
		StringBuilder id = new StringBuilder("dfl");
		for (byte b : rnd) id.append(String.format("%02x", b));
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		str(body, "MQTT");
		body.write(4);          // protocol level 3.1.1
		body.write(0x02);       // clean session
		body.write(0); body.write(30); // keepalive 30s
		str(body, id.toString());
		packet(0x10, body.toByteArray());

		// CONNACK
		int type = in.readUnsignedByte();
		int len = remaining();
		byte[] ack = new byte[len];
		in.readFully(ack);
		if ((type & 0xF0) != 0x20 || len < 2 || ack[1] != 0) throw new IOException("broker refused (" + (len >= 2 ? ack[1] : -1) + ")");
		socket.setSoTimeout(60_000);

		Thread reader = new Thread(this::readLoop, "Deflink broker");
		reader.setDaemon(true);
		reader.start();
		pinger.scheduleAtFixedRate(() -> {
			try { packet(0xC0, new byte[0]); } catch (Exception e) { close(); }
		}, 20, 20, TimeUnit.SECONDS);
	}

	boolean isClosed() { return closed; }

	void subscribe(String topic) throws IOException {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		int pid = nextId();
		body.write(pid >> 8); body.write(pid & 0xFF);
		str(body, topic);
		body.write(0); // QoS 0
		packet(0x82, body.toByteArray());
	}

	void publish(String topic, byte[] payload) throws IOException {
		publish(topic, payload, false);
	}

	/** Retained: the broker keeps the last one and gives it to anyone who subscribes later. */
	void publish(String topic, byte[] payload, boolean retain) throws IOException {
		ByteArrayOutputStream body = new ByteArrayOutputStream(payload.length + topic.length() + 4);
		str(body, topic);
		body.write(payload);
		packet(retain ? 0x31 : 0x30, body.toByteArray());
	}

	void unsubscribe(String topic) throws IOException {
		ByteArrayOutputStream body = new ByteArrayOutputStream();
		int pid = nextId();
		body.write(pid >> 8); body.write(pid & 0xFF);
		str(body, topic);
		packet(0xA2, body.toByteArray());
	}

	private synchronized int nextId() {
		packetId = packetId % 65535 + 1;
		return packetId;
	}

	private void packet(int header, byte[] body) throws IOException {
		synchronized (out) {
			out.write(header);
			int len = body.length;
			do {
				int b = len % 128;
				len /= 128;
				if (len > 0) b |= 0x80;
				out.write(b);
			} while (len > 0);
			out.write(body);
			out.flush();
		}
	}

	private static void str(ByteArrayOutputStream b, String s) {
		byte[] d = s.getBytes(StandardCharsets.UTF_8);
		b.write(d.length >> 8);
		b.write(d.length & 0xFF);
		b.writeBytes(d);
	}

	private int remaining() throws IOException {
		int mult = 1, value = 0, b;
		do {
			b = in.readUnsignedByte();
			value += (b & 0x7F) * mult;
			mult *= 128;
			if (mult > 128 * 128 * 128 * 128) throw new IOException("bad length");
		} while ((b & 0x80) != 0);
		return value;
	}

	private void readLoop() {
		try {
			while (!closed) {
				int header = in.readUnsignedByte();
				int len = remaining();
				if (len > 2 * 1024 * 1024) throw new IOException("packet too big");
				byte[] body = new byte[len];
				in.readFully(body);
				if ((header & 0xF0) == 0x30) { // PUBLISH
					int tl = ((body[0] & 0xFF) << 8) | (body[1] & 0xFF);
					String topic = new String(body, 2, tl, StandardCharsets.UTF_8);
					int start = 2 + tl + (((header >> 1) & 3) > 0 ? 2 : 0);
					byte[] payload = new byte[len - start];
					System.arraycopy(body, start, payload, 0, payload.length);
					try {
						onMessage.accept(topic, payload);
					} catch (Exception ignored) {
						// a bad message must not kill the connection
					}
				}
				// SUBACK, PINGRESP etc. need nothing
			}
		} catch (EOFException ignored) {
		} catch (Exception ignored) {
		} finally {
			close();
		}
	}

	@Override
	public void close() {
		if (closed) return;
		closed = true;
		pinger.shutdownNow();
		try { packet(0xE0, new byte[0]); } catch (Exception ignored) {}
		try { socket.close(); } catch (Exception ignored) {}
		if (onClose != null) onClose.run();
	}
}
