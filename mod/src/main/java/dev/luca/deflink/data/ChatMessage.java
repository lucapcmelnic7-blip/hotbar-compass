package dev.luca.deflink.data;

public class ChatMessage {
	public enum State { SENDING, SENT, WAITING, FAILED, RECEIVED }

	/** Relay id (null while sending). */
	public String id;
	public boolean mine;
	public String text;
	public long ts;
	public State state;
	/** Why sending failed, shown under the message. */
	public String error;
	/** Matches our send to the relay's reply. Not saved. */
	public transient int ref;

	public ChatMessage() {}

	public ChatMessage(String id, boolean mine, String text, long ts, State state) {
		this.id = id;
		this.mine = mine;
		this.text = text;
		this.ts = ts;
		this.state = state;
	}
}
