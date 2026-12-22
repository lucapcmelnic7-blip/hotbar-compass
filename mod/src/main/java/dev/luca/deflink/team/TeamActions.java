package dev.luca.deflink.team;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.Link;
import dev.luca.deflink.net.StandIn;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.stream.Lines;
import net.minecraft.client.MinecraftClient;

/** Create, join, leave and close teams. Used by the menu, the setup wizard and invite links. Game thread only. */
public final class TeamActions {
	private TeamActions() {}

	/** A team code seen in chat recently (offered in the Join tab). */
	public static volatile String seenCode = "";
	public static volatile String seenFrom = "";

	/** Something is being closed or set up in the background right now. */
	private static volatile boolean busy;
	public static boolean busy() { return busy; }

	/** I'm in a team (connected or still trying). */
	public static boolean inTeam() {
		return HostServer.isRunning() || busy || !Config.get().teamAddress.isBlank() || Link.isTeamCode(Link.normalize(Config.get().inviteCode));
	}

	/** This PC hosts its own team right now (not just standing in for someone). */
	public static boolean hostingOwn() {
		HostServer h = HostServer.running();
		return HostServer.isRunning() && h != null && !h.isBackupMode();
	}

	/** Nothing of a team I was in may linger: chat, teammates, screens, straight lines, my copy of it. */
	private static void forgetTeam() {
		TeamClient.get().leave();
		StandIn.reset();
		TeamStore.get().reset();
		Lines.reset();
		Config c = Config.get();
		c.inviteCode = "";
		c.teamAddress = "";
		c.teamName = "";
		c.backupAddresses.clear();
		Config.save();
	}

	/** Slow things (closing sockets, deleting files) off the game thread, then the rest back on it. */
	private static void slow(Runnable work, Runnable then) {
		busy = true;
		StandIn.background(() -> {
			try { work.run(); } finally {
				MinecraftClient.getInstance().execute(() -> { busy = false; then.run(); });
			}
		});
	}

	/** Returns null if fine, or a message saying what's wrong. If this PC hosts its own team, that one is paused (still saved). */
	public static String join(String raw) {
		String code = Link.normalize(raw);
		if (busy) return "One moment...";
		if (!Link.isTeamCode(code)) return "That doesn't look like a team code (DFL-XXXX-XXXX-XXXX)";
		HostServer h = HostServer.running();
		if (h != null && code.equals(h.data().code)) return "That's the team you're in";
		if (code.equals(Link.normalize(Config.get().inviteCode)) && TeamClient.get().isOnline()) return "That's the team you're in";
		boolean own = hostingOwn();
		forgetTeam();
		Config c = Config.get();
		if (own) c.hostOnStart = false;
		c.inviteCode = code;
		c.wizardDone = true;
		Config.save();
		slow(() -> {
			HostServer.stop("bye");
			HostServer.deleteReplica();
		}, () -> {
			if (!code.equals(Config.get().inviteCode)) return; // changed their mind
			TeamClient.get().start();
			TeamStore.get().notice("Joining the team...");
		});
		return null;
	}

	/** Make this PC the host of a brand new team; a team it hosted before is closed and deleted. Returns null if it's under way. */
	public static String create() {
		if (busy) return "One moment...";
		TeamStore ts = TeamStore.get();
		String me = ts.myUuid(), name = ts.myName();
		if (me.isEmpty()) return "You need a real Minecraft account to host a team";
		forgetTeam();
		Config c = Config.get();
		c.hostOnStart = false;
		c.inviteLinkId = ""; // the old link belonged to the old team
		Config.save();
		String[] err = new String[1];
		slow(() -> {
			HostServer h = HostServer.running();
			if (h != null && h.isBackupMode()) HostServer.stop("bye");
			HostServer.deleteReplica();
			if (HostServer.isRunning()) HostServer.disband(); // everyone in it is told it's over
			HostServer.deleteSaved();
			err[0] = HostServer.start(false, me, name);
		}, () -> {
			if (err[0] != null) { ts.notice(err[0]); return; }
			hostStarted(true);
		});
		return null;
	}

	/** Open the team saved on this PC again. */
	public static String hostSaved() {
		if (busy) return "One moment...";
		TeamStore ts = TeamStore.get();
		String me = ts.myUuid(), name = ts.myName();
		forgetTeam();
		String[] err = new String[1];
		slow(() -> {
			HostServer h = HostServer.running();
			if (h != null && h.isBackupMode()) HostServer.stop("bye");
			HostServer.deleteReplica();
			err[0] = HostServer.start(false, me, name);
		}, () -> {
			if (err[0] != null) { ts.notice(err[0]); return; }
			hostStarted(false);
		});
		return null;
	}

	private static void hostStarted(boolean fresh) {
		Config c = Config.get();
		HostServer h = HostServer.running();
		c.hostOnStart = true;
		c.wizardDone = true;
		if (h != null && Link.isTeamCode(h.data().code)) c.inviteCode = h.data().code;
		Config.save();
		TeamClient.get().start();
		if (fresh) {
			MinecraftClient.getInstance().keyboard.setClipboard(c.inviteCode);
			TeamStore.get().notice("Team created. The code is copied: send it to your teammates.");
		} else TeamStore.get().notice("Your team is open again.");
	}

	/** Stop hosting for now; the team stays saved here. */
	public static void pause() {
		if (busy) return;
		Config.get().hostOnStart = false;
		forgetTeam();
		slow(HostServer::stop, () -> TeamStore.get().notice("Hosting stopped. Your team stays saved on this PC."));
	}

	/** Close my own team for good: everyone is out and everything of it is deleted. */
	public static void disband() {
		if (busy) return;
		Config c = Config.get();
		c.hostOnStart = false;
		c.inviteLinkId = "";
		forgetTeam();
		slow(() -> {
			HostServer.disband();
			HostServer.deleteSaved();
			HostServer.deleteReplica();
		}, () -> TeamStore.get().notice("Team closed and deleted."));
	}

	/** Leave someone else's team. */
	public static void leave() {
		if (busy) return;
		forgetTeam();
		slow(() -> {
			HostServer h = HostServer.running();
			if (h != null && h.isBackupMode()) HostServer.stop("bye");
			HostServer.deleteReplica();
		}, () -> TeamStore.get().notice("You left the team."));
	}

	/** The host closed the team, removed us or said no: forget it, so we never try to get back into it. */
	static void thrownOut(String why, boolean gone) {
		forgetTeam();
		slow(HostServer::deleteReplica, () -> TeamStore.get().toast(gone ? "Team closed" : "Not in the team any more", why, "minecraft:barrier", 0xFFFF7A6B, null));
	}

	/** The message to send friends. Teammates with Deflink can click the code in Minecraft chat. */
	public static String invite(String code) { return "Join my Deflink team: " + code; }

	public static String currentCode() {
		TeamStore ts = TeamStore.get();
		return ts.code.isEmpty() ? Config.get().inviteCode : ts.code;
	}
}
