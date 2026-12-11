package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;

import java.io.DataOutputStream;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Sends frames on its own thread, so a slow network never freezes the game (or the host).
 * Sends a keepalive when nothing else went out for a while. If the other side stops reading
 * and too much piles up, the connection is dropped instead of eating memory.
 */
final class Outbox {
	private static final byte[] STOP = new byte[0];
	private static final long MAX_QUEUED_BYTES = 24L * 1024 * 1024;
	private static final long KEEPALIVE_MS = 10_000;

	private final LinkedBlockingDeque<byte[]> queue = new LinkedBlockingDeque<>();
	private final AtomicLong queuedBytes = new AtomicLong();

	/** Bytes waiting to be sent (to skip video frames when the line is busy). */
	public long queued() { return queuedBytes.get(); }
	private final DataOutputStream out;
	private final Runnable onFail;
	private volatile boolean closed;

	Outbox(DataOutputStream out, String threadName, Runnable onFail) {
		this.out = out;
		this.onFail = onFail;
		Thread t = new Thread(this::run, threadName);
		t.setDaemon(true);
		t.start();
	}

	/** Queue a message. Returns false if the connection is gone or hopelessly backed up. */
	boolean send(JsonObject m) {
		try {
			return sendFrame(Wire.encode(m));
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Not sending {}: {}", Wire.str(m, "t", "?"), e.toString());
			return false;
		}
	}

	boolean sendFrame(byte[] frame) {
		if (closed) return false;
		if (queuedBytes.addAndGet(frame.length) > MAX_QUEUED_BYTES) {
			DeflinkClient.LOGGER.warn("Connection backed up, dropping it");
			close();
			onFail.run();
			return false;
		}
		queue.add(frame);
		return true;
	}

	void close() {
		closed = true;
		queue.clear();
		queue.add(STOP);
	}

	private void run() {
		byte[] ka;
		try {
			ka = Wire.encode(Wire.msg(Wire.KEEPALIVE));
		} catch (Exception e) {
			return;
		}
		try {
			while (!closed) {
				byte[] f = queue.poll(KEEPALIVE_MS, TimeUnit.MILLISECONDS);
				if (f == STOP) break;
				if (f == null) f = ka;
				else queuedBytes.addAndGet(-f.length);
				Wire.writeFrame(out, f);
			}
		} catch (Exception e) {
			if (!closed) {
				closed = true;
				onFail.run();
			}
		}
	}
}
