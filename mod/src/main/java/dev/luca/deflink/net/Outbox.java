package dev.luca.deflink.net;

import com.google.gson.JsonObject;
import dev.luca.deflink.DeflinkClient;

import java.io.DataOutputStream;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends frames on its own thread, so a slow network never freezes the game (or the host).
 *
 * Three lanes: normal messages always go first, then video, then bulk (pictures, files, the team copy). Bulk is cut
 * into small pieces, so a 5 MB file never holds up voice or chat, and the line never goes quiet while it's sent.
 * If the other side stops reading and too much piles up, the connection is dropped instead of eating memory.
 */
final class Outbox {
	static final int NORMAL = 0, VIDEO = 1, BULK = 2;
	private static final long MAX_QUEUED_BYTES = 48L * 1024 * 1024, MAX_VIDEO_BYTES = 3L * 1024 * 1024;
	static final long KEEPALIVE_MS = 4_000;

	@SuppressWarnings("unchecked")
	private final ArrayDeque<byte[]>[] lanes = new ArrayDeque[]{new ArrayDeque<>(), new ArrayDeque<>(), new ArrayDeque<>()};
	private final long[] bytes = new long[3];
	private final AtomicInteger pieceIds = new AtomicInteger();
	private final DataOutputStream out;
	private final Runnable onFail;
	private boolean closed;
	private volatile boolean finishing;

	Outbox(DataOutputStream out, String threadName, Runnable onFail) {
		this.out = out;
		this.onFail = onFail;
		Thread t = new Thread(this::run, threadName);
		t.setDaemon(true);
		t.start();
	}

	/** Bytes waiting to be sent. */
	synchronized long queued() { return bytes[0] + bytes[1] + bytes[2]; }

	/** Video bytes waiting (to skip frames when the line is busy). */
	synchronized long queuedVideo() { return bytes[VIDEO]; }

	/** Queue a message. Returns false if the connection is gone or hopelessly backed up. */
	boolean send(JsonObject m) {
		try {
			return sendFrame(Wire.encode(m), NORMAL);
		} catch (Exception e) {
			DeflinkClient.LOGGER.debug("Not sending {}: {}", Wire.str(m, "t", "?"), e.toString());
			return false;
		}
	}

	boolean sendFrame(byte[] frame) { return sendFrame(frame, NORMAL); }

	boolean sendFrame(byte[] frame, int lane) {
		// anything big goes the slow lane in pieces, whatever it is
		if (lane != VIDEO && frame.length > Wire.PIECE) lane = BULK;
		boolean overflow = false;
		synchronized (this) {
			if (closed || finishing) return false;
			if (lane == VIDEO && bytes[VIDEO] > 0 && bytes[VIDEO] + frame.length > MAX_VIDEO_BYTES) return false; // late video is useless
			if (queued() + frame.length > MAX_QUEUED_BYTES) overflow = true;
			else {
				if (lane != NORMAL && frame.length > Wire.PIECE) {
					for (byte[] p : Wire.split(frame, pieceIds.incrementAndGet())) add(p, lane);
				} else add(frame, lane);
				notifyAll();
			}
		}
		if (overflow) {
			DeflinkClient.LOGGER.warn("Connection backed up, dropping it");
			close();
			onFail.run();
		}
		return !overflow;
	}

	private void add(byte[] f, int lane) {
		lanes[lane].add(f);
		bytes[lane] += f.length;
	}

	synchronized void close() {
		closed = true;
		for (int i = 0; i < 3; i++) { lanes[i].clear(); bytes[i] = 0; }
		notifyAll();
	}

	/** Send what's queued in the normal lane, then stop (for goodbyes). */
	synchronized void finish() {
		finishing = true;
		notifyAll();
	}

	/** Next frame to send; null = nothing for a while (send a keepalive); empty = we're done. */
	private synchronized byte[] take() throws InterruptedException {
		long end = System.currentTimeMillis() + KEEPALIVE_MS;
		while (true) {
			if (closed) return new byte[0];
			for (int i = 0; i < 3; i++) {
				if (finishing && i > 0) break;
				byte[] f = lanes[i].poll();
				if (f != null) { bytes[i] -= f.length; return f; }
			}
			if (finishing) return new byte[0];
			long left = end - System.currentTimeMillis();
			if (left <= 0) return null;
			wait(left);
		}
	}

	private void run() {
		try {
			byte[] ka = Wire.encode(Wire.msg(Wire.KEEPALIVE));
			while (true) {
				byte[] f = take();
				if (f != null && f.length == 0) return;
				Wire.writeFrame(out, f == null ? ka : f);
			}
		} catch (Exception e) {
			boolean mine;
			synchronized (this) { mine = !closed; }
			close();
			if (mine) onFail.run();
		}
	}
}
