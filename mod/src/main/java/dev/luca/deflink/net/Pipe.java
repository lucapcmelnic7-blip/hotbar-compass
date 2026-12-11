package dev.luca.deflink.net;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;

/** A two-way byte stream to one teammate: a real TCP socket, or a "virtual" one through a broker ({@link Link}). */
public interface Pipe {
	InputStream in() throws IOException;

	OutputStream out() throws IOException;

	/** Reading fails with a timeout after this long without data. */
	void timeout(int ms) throws IOException;

	void close();

	static Pipe of(Socket s) {
		return new Pipe() {
			public InputStream in() throws IOException { return s.getInputStream(); }
			public OutputStream out() throws IOException { return s.getOutputStream(); }
			public void timeout(int ms) throws IOException { s.setSoTimeout(ms); }
			public void close() { try { s.close(); } catch (Exception ignored) {} }
		};
	}
}
