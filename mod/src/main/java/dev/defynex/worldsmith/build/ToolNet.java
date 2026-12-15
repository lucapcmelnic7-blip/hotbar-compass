package dev.defynex.worldsmith.build;

import dev.defynex.worldsmith.Players;
import dev.defynex.worldsmith.net.Net;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Talks to the build tools screen. */
public final class ToolNet {
	private ToolNet() {}

	public static void sendState(ServerPlayerEntity p, boolean open) {
		if (!Players.isBuilder(p)) return;
		Net.send(p, new Net.ToolState(Tools.state(p), open));
	}

	public static void receive(ServerPlayerEntity p, String op, String settingsJson, String arg) {
		if (!Players.isBuilder(p)) {
			p.sendMessage(Text.literal("The build tools are for operators.").formatted(Formatting.RED), true);
			return;
		}
		if (!settingsJson.isEmpty()) Tools.setSettings(p.getUuid(), settingsJson);
		if (!op.isEmpty() && !op.equals("settings")) {
			String err = Tools.run(p, op, arg);
			if (err != null) p.sendMessage(Text.literal(err).formatted(Formatting.RED), true);
		}
		if (!op.equals("settings")) sendState(p, false);
	}
}
