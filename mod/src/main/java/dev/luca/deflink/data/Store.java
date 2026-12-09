package dev.luca.deflink.data;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luca.deflink.config.DeflinkConfig;
import dev.luca.deflink.net.RelayConnection;
import dev.luca.deflink.ui.Notify;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything Deflink knows right now. Only touched on the game thread. */
public final class Store {
	private static final Store INSTANCE = new Store();
	public static Store get() { return INSTANCE; }

	public record Person(String uuid, String name) {}

	public String myUuid;
	public String myName;
	public String whoCanMessage = "friends";
	public final Map<String, Friend> friends = new LinkedHashMap<>();
	public final List<Person> incoming = new ArrayList<>();
	public final List<Person> outgoing = new ArrayList<>();
	public final List<Person> blocked = new ArrayList<>();
	private final Map<String, List<ChatMessage>> chats = new HashMap<>();
	private final Map<String, Integer> unread = new HashMap<>();
	private Map<String, String> names = new HashMap<>();

	/** The friend whose chat is open, so their messages don't count as unread. */
	public String openChat;
	/** Last error or info line for the status bar. */
	public String notice = "";
	public long noticeAt;
	/** Bumped on every change, so screens know to rebuild. */
	public int version;

	private Store() {}

	// ---------- reading ----------

	public String nameOf(String uuid) {
		Friend f = friends.get(uuid);
		if (f != null) return f.name;
		return names.getOrDefault(uuid, uuid.substring(0, 8));
	}

	public List<Friend> sortedFriends() {
		List<Friend> list = new ArrayList<>(friends.values());
		list.sort(Comparator.comparing((Friend f) -> !f.online).thenComparing(f -> f.name.toLowerCase()));
		return list;
	}

	public List<ChatMessage> chat(String uuid) {
		return chats.computeIfAbsent(uuid, u -> myUuid == null ? new ArrayList<>() : History.load(myUuid, u));
	}

	public int unread(String uuid) { return unread.getOrDefault(uuid, 0); }

	public int totalUnread() { return unread.values().stream().mapToInt(Integer::intValue).sum(); }

	/** Conversations newest first. */
	public List<String> conversations() {
		List<String> ids = new ArrayList<>();
		if (myUuid != null) ids.addAll(History.conversations(myUuid));
		for (String u : chats.keySet()) if (!ids.contains(u) && !chats.get(u).isEmpty()) ids.add(u);
		ids.removeIf(u -> chat(u).isEmpty());
		ids.sort(Comparator.comparingLong((String u) -> {
			List<ChatMessage> c = chat(u);
			return c.isEmpty() ? 0 : c.get(c.size() - 1).ts;
		}).reversed());
		return ids;
	}

	public boolean isBlocked(String uuid) {
		return blocked.stream().anyMatch(p -> p.uuid().equals(uuid));
	}

	// ---------- actions ----------

	public void openChat(String uuid) {
		openChat = uuid;
		if (unread.remove(uuid) != null) changed();
	}

	public void sendMessage(String to, String text) {
		ChatMessage m = new ChatMessage(null, true, text, System.currentTimeMillis(), ChatMessage.State.SENDING);
		JsonObject o = new JsonObject();
		o.addProperty("t", "msg");
		o.addProperty("to", to);
		o.addProperty("text", text);
		if (RelayConnection.get().isOnline()) {
			m.ref = RelayConnection.get().send(o);
		} else {
			m.state = ChatMessage.State.FAILED;
			m.error = "Not connected";
		}
		chat(to).add(m);
		saveChat(to);
		changed();
	}

	public void retry(String to, ChatMessage m) {
		chat(to).remove(m);
		sendMessage(to, m.text);
	}

	public void request(String type, String uuid) {
		JsonObject o = new JsonObject();
		o.addProperty("t", type);
		o.addProperty("uuid", uuid);
		RelayConnection.get().send(o);
	}

	public void addFriend(String name) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "friend_request");
		o.addProperty("name", name.trim());
		RelayConnection.get().send(o);
	}

	public void setWhoCanMessage(String value) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "settings");
		o.addProperty("whoCanMessage", value);
		RelayConnection.get().send(o);
	}

	public void report(String uuid, String reason) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "report");
		o.addProperty("uuid", uuid);
		o.addProperty("reason", reason);
		JsonArray ev = new JsonArray();
		List<ChatMessage> c = chat(uuid);
		for (ChatMessage m : c.subList(Math.max(0, c.size() - 20), c.size())) {
			ev.add((m.mine ? myName : nameOf(uuid)) + ": " + m.text);
		}
		o.add("evidence", ev);
		RelayConnection.get().send(o);
	}

	public void sendPresence(String server) {
		JsonObject o = new JsonObject();
		o.addProperty("t", "presence");
		if (server == null) o.add("server", com.google.gson.JsonNull.INSTANCE);
		else o.addProperty("server", server);
		o.addProperty("hidden", !DeflinkConfig.get().shareServer);
		RelayConnection.get().send(o);
	}

	// ---------- relay events ----------

	public void handle(JsonObject m) {
		String t = str(m, "t");
		switch (t) {
			case "_status" -> {}
			case "ready" -> onReady(m);
			case "presence" -> {
				Friend f = friends.get(str(m, "uuid"));
				if (f != null) {
					boolean wasOnline = f.online;
					f.online = m.get("online").getAsBoolean();
					f.server = optStr(m, "server");
					if (m.has("lastSeen")) f.lastSeen = m.get("lastSeen").getAsLong();
					if (!wasOnline && f.online) Notify.friendOnline(f.name);
				}
			}
			case "request_in" -> {
				Person p = person(m);
				if (incoming.stream().noneMatch(x -> x.uuid().equals(p.uuid()))) incoming.add(p);
				Notify.toast(p.name() + " wants to be friends", "Open Deflink to accept");
			}
			case "request_sent" -> {
				Person p = person(m);
				if (outgoing.stream().noneMatch(x -> x.uuid().equals(p.uuid()))) outgoing.add(p);
				notice("Friend request sent to " + p.name());
			}
			case "request_gone" -> {
				String u = str(m, "uuid");
				incoming.removeIf(p -> p.uuid().equals(u));
				outgoing.removeIf(p -> p.uuid().equals(u));
			}
			case "friend_added" -> {
				Friend f = friend(m.getAsJsonObject("friend"));
				friends.put(f.uuid, f);
				incoming.removeIf(p -> p.uuid().equals(f.uuid));
				outgoing.removeIf(p -> p.uuid().equals(f.uuid));
				rememberName(f.uuid, f.name);
				Notify.toast("You're now friends with " + f.name, null);
			}
			case "friend_removed" -> friends.remove(str(m, "uuid"));
			case "blocked" -> {
				Person p = person(m);
				friends.remove(p.uuid());
				if (!isBlocked(p.uuid())) blocked.add(p);
				notice("Blocked " + p.name());
			}
			case "unblocked" -> blocked.removeIf(p -> p.uuid().equals(str(m, "uuid")));
			case "msg" -> onMessage(m);
			case "msg_ok" -> {
				String to = str(m, "to");
				int ref = m.get("ref").getAsInt();
				for (ChatMessage c : chat(to)) {
					if (c.mine && c.ref == ref && c.state == ChatMessage.State.SENDING) {
						c.id = str(m, "id");
						c.ts = m.get("ts").getAsLong();
						c.state = m.get("delivered").getAsBoolean() ? ChatMessage.State.SENT : ChatMessage.State.WAITING;
					}
				}
				saveChat(to);
			}
			case "settings_ok" -> whoCanMessage = str(m.getAsJsonObject("settings"), "whoCanMessage");
			case "report_ok" -> notice("Report sent. Thanks for keeping Deflink safe.");
			case "error" -> onError(m);
			default -> {}
		}
		changed();
	}

	private void onReady(JsonObject m) {
		JsonObject me = m.getAsJsonObject("me");
		String newMe = str(me, "uuid");
		if (!newMe.equals(myUuid)) {
			chats.clear();
			unread.clear();
			names = History.loadNames(newMe);
		}
		myUuid = newMe;
		myName = str(me, "name");
		whoCanMessage = str(m.getAsJsonObject("settings"), "whoCanMessage");
		friends.clear();
		for (JsonElement e : m.getAsJsonArray("friends")) {
			Friend f = friend(e.getAsJsonObject());
			friends.put(f.uuid, f);
			rememberName(f.uuid, f.name);
		}
		fill(incoming, m.getAsJsonArray("incoming"));
		fill(outgoing, m.getAsJsonArray("outgoing"));
		fill(blocked, m.getAsJsonArray("blocked"));
	}

	private void onMessage(JsonObject m) {
		String from = str(m, "from");
		String id = str(m, "id");
		rememberName(from, str(m, "fromName"));
		List<ChatMessage> c = chat(from);
		if (c.stream().noneMatch(x -> id.equals(x.id))) {
			c.add(new ChatMessage(id, false, str(m, "text"), m.get("ts").getAsLong(), ChatMessage.State.RECEIVED));
			c.sort(Comparator.comparingLong(x -> x.ts));
			saveChat(from);
			if (!from.equals(openChat) || !Notify.deflinkOpen()) {
				unread.merge(from, 1, Integer::sum);
				Notify.message(nameOf(from), str(m, "text"));
			}
		}
		// Saved on our side, so the relay can delete it.
		JsonObject ack = new JsonObject();
		ack.addProperty("t", "ack");
		JsonArray ids = new JsonArray();
		ids.add(id);
		ack.add("ids", ids);
		RelayConnection.get().send(ack);
	}

	private void onError(JsonObject m) {
		String text = str(m, "message");
		if (m.has("ref") && !m.get("ref").isJsonNull()) {
			int ref = m.get("ref").getAsInt();
			for (Map.Entry<String, List<ChatMessage>> e : chats.entrySet()) {
				for (ChatMessage c : e.getValue()) {
					if (c.mine && c.ref == ref && c.state == ChatMessage.State.SENDING) {
						c.state = ChatMessage.State.FAILED;
						c.error = text;
						saveChat(e.getKey());
						return;
					}
				}
			}
		}
		notice(text);
	}

	// ---------- helpers ----------

	public void notice(String text) {
		notice = text;
		noticeAt = System.currentTimeMillis();
		changed();
	}

	private void changed() { version++; }

	private void saveChat(String uuid) {
		if (myUuid != null) History.save(myUuid, uuid, chat(uuid));
	}

	private void rememberName(String uuid, String name) {
		if (name == null || myUuid == null) return;
		if (!name.equals(names.put(uuid, name))) History.saveNames(myUuid, names);
	}

	private static void fill(List<Person> list, JsonArray arr) {
		list.clear();
		if (arr != null) for (JsonElement e : arr) list.add(person(e.getAsJsonObject()));
	}

	private static Person person(JsonObject o) { return new Person(str(o, "uuid"), str(o, "name")); }

	private static Friend friend(JsonObject o) {
		Friend f = new Friend(str(o, "uuid"), str(o, "name"));
		f.online = o.has("online") && o.get("online").getAsBoolean();
		f.server = optStr(o, "server");
		if (o.has("lastSeen") && !o.get("lastSeen").isJsonNull()) f.lastSeen = o.get("lastSeen").getAsLong();
		return f;
	}

	private static String str(JsonObject o, String k) {
		return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
	}

	private static String optStr(JsonObject o, String k) {
		return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
	}
}
