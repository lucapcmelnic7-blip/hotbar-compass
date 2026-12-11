package dev.luca.deflink.team;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.HostServer;
import dev.luca.deflink.net.Link;
import dev.luca.deflink.net.TeamClient;
import net.minecraft.client.MinecraftClient;

/** Join / create a team. Used by the menu, the setup wizard and invite links. */
public final class TeamActions {
	private TeamActions() {}

	/** A team code seen in chat recently (offered in the Join tab). */
	public static volatile String seenCode = "";
	public static volatile String seenFrom = "";

	/** Returns null if fine, or a message saying what's wrong. */
	public static String join(String raw) {
		Config c = Config.get();
		String code = Link.normalize(raw);
		if (!Link.isTeamCode(code)) return "That doesn't look like a team code (DFL-XXXX-XXXX-XXXX)";
		if (HostServer.isRunning()) {
			HostServer h = HostServer.running();
			if (h != null && code.equals(h.data().code)) return "That's your own team";
			return "You're hosting a team. Stop hosting first (Members tab).";
		}
		c.inviteCode = code;
		c.teamAddress = "";
		c.wizardDone = true;
		Config.save();
		TeamClient.get().start();
		TeamStore.get().notice("Joining the team...");
		return null;
	}

	/** Make this PC the host of a new team. Returns null if fine. */
	public static String create() {
		Config c = Config.get();
		TeamStore ts = TeamStore.get();
		c.teamAddress = "";
		String err = HostServer.start(false, ts.myUuid(), ts.myName());
		if (err != null) return err;
		HostServer h = HostServer.running();
		c.hostOnStart = true;
		c.wizardDone = true;
		if (h != null && Link.isTeamCode(h.data().code)) c.inviteCode = h.data().code;
		Config.save();
		TeamClient.get().start();
		MinecraftClient.getInstance().keyboard.setClipboard(invite(c.inviteCode));
		ts.notice("Team created. An invite is copied: paste it to your teammates.");
		return null;
	}

	/** The message to send friends. Teammates with Deflink can click the code in Minecraft chat. */
	public static String invite(String code) {
		return "Join my Deflink team: " + code;
	}

	public static String currentCode() {
		TeamStore ts = TeamStore.get();
		return ts.code.isEmpty() ? Config.get().inviteCode : ts.code;
	}
}
