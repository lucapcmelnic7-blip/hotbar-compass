package dev.luca.deflink.data;

public class Friend {
	public final String uuid;
	public String name;
	public boolean online;
	/** Server address, "hidden", or null when not on a server. */
	public String server;
	public long lastSeen;

	public Friend(String uuid, String name) {
		this.uuid = uuid;
		this.name = name;
	}

	/** True when we can offer a "Join" button. */
	public boolean joinable() {
		return online && server != null && !server.equals("hidden") && !server.equals("singleplayer");
	}

	public String statusLine() {
		if (!online) return lastSeen > 0 ? "Last seen " + Ago.of(lastSeen) : "Offline";
		if (server == null) return "Online - main menu";
		if (server.equals("hidden")) return "Online - server hidden";
		if (server.equals("singleplayer")) return "Online - singleplayer";
		return "Online - " + server;
	}
}
