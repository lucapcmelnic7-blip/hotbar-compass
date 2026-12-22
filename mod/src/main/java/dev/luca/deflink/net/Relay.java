package dev.luca.deflink.net;

import dev.luca.deflink.DeflinkClient;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * A connection to one public message relay that repairs itself: if it drops, it dials again and listens to the same
 * topics, so whoever uses it only notices a short gap. Used by the host and by teammates.
 */
final class Relay {
	/** How long a send waits for a dropped relay to come back before giving up. */
	private static final long PATIENCE = 9_000;

	final String name;
	private final Map<String, Consumer<byte[]>> topics = new ConcurrentHashMap<>();
	private volatile Mqtt conn;
	private volatile boolean closed;
	private final Object change = new Object();
	/** Called every time the relay is (back) up. */
	private final Runnable onUp;

	Relay(String broker, Runnable onUp) {
		this.name = broker;
		this.onUp = onUp;
		Thread t = new Thread(this::keep, "Deflink relay " + broker);
		t.setDaemon(true);
		t.start();
	}

	boolean up() {
		Mqtt m = conn;
		return m != null && !m.isClosed();
	}

	private void keep() {
		int wait = 500;
		while (!closed) {
			long began = System.currentTimeMillis();
			try {
				Mqtt m = new Mqtt(name, this::received, this::signal);
				for (String t : topics.keySet()) m.subscribe(t);
				conn = m;
				// a topic added while we were subscribing: subscribing twice is harmless
				for (String t : topics.keySet()) m.subscribe(t);
				signal();
				if (onUp != null) onUp.run();
				synchronized (change) { while (!closed && !m.isClosed()) change.wait(3000); }
				m.close();
			} catch (InterruptedException e) {
				return;
			} catch (Exception e) {
				DeflinkClient.LOGGER.debug("Relay {} unavailable: {}", name, e.toString());
			}
			conn = null;
			if (closed) return;
			// it worked for a while: come straight back; one that keeps failing waits longer (max 15 s)
			wait = System.currentTimeMillis() - began > 30_000 ? 300 : Math.min(wait * 2, 15_000);
			synchronized (change) { try { change.wait(wait); } catch (InterruptedException e) { return; } }
		}
	}

	private void signal() { synchronized (change) { change.notifyAll(); } }

	private void received(String topic, byte[] payload) {
		Consumer<byte[]> c = topics.get(topic);
		if (c != null) c.accept(payload);
	}

	void listen(String topic, Consumer<byte[]> handler) {
		topics.put(topic, handler);
		Mqtt m = conn;
		if (m != null) try { m.subscribe(topic); } catch (IOException ignored) {} // the reconnect subscribes again
	}

	void unlisten(String topic) {
		if (topics.remove(topic) == null) return;
		Mqtt m = conn;
		if (m != null) try { m.unsubscribe(topic); } catch (IOException ignored) {}
	}

	/** Send now, or as soon as the relay is back (waits up to 9 s). */
	void publish(String topic, byte[] data, boolean retain) throws IOException {
		long end = System.currentTimeMillis() + PATIENCE;
		while (!closed) {
			Mqtt m = conn;
			if (m != null && !m.isClosed()) {
				try { m.publish(topic, data, retain); return; } catch (IOException e) { m.close(); }
			}
			long left = end - System.currentTimeMillis();
			if (left <= 0) break;
			synchronized (change) { try { change.wait(Math.min(left, 250)); } catch (InterruptedException e) { throw new IOException(e); } }
		}
		throw new IOException("relay " + name + " is down");
	}

	/** Send only if it's up right now. */
	void tryPublish(String topic, byte[] data, boolean retain) {
		Mqtt m = conn;
		if (m != null) try { m.publish(topic, data, retain); } catch (IOException ignored) {}
	}

	void close() {
		closed = true;
		Mqtt m = conn;
		if (m != null) m.close();
		signal();
	}
}
