package dev.luca.deflink.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;

/** Join the server a teammate is playing on (asks first). */
public final class Join {
	private Join() {}

	/** Connect straight away (they already said yes). */
	public static void now(String address, String mateName) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (address == null || address.isBlank() || !ServerAddress.isValid(address)) return;
		String cur = mc.getCurrentServerEntry() == null ? "" : mc.getCurrentServerEntry().address;
		if (dev.luca.deflink.hud.TeamHud.normServer(cur).equals(dev.luca.deflink.hud.TeamHud.normServer(address))) {
			dev.luca.deflink.team.TeamStore.get().notice("You're already on that server");
			return;
		}
		if (mc.world != null) mc.world.disconnect(Text.literal("Joining teammate"));
		mc.disconnectWithProgressScreen();
		ServerInfo info = new ServerInfo(mateName + "'s server", address, ServerInfo.ServerType.OTHER);
		ConnectScreen.connect(new MultiplayerScreen(new TitleScreen()), mc, ServerAddress.parse(address), info, false, null);
	}

	public static void server(Screen parent, String address, String mateName) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (address == null || address.isBlank() || !ServerAddress.isValid(address)) return;
		mc.setScreen(new ConfirmScreen(yes -> {
			if (!yes) { mc.setScreen(parent); return; }
			if (mc.world != null) mc.world.disconnect(Text.literal("Joining teammate"));
			mc.disconnectWithProgressScreen();
			ServerInfo info = new ServerInfo(mateName + "'s server", address, ServerInfo.ServerType.OTHER);
			ConnectScreen.connect(new MultiplayerScreen(new TitleScreen()), mc, ServerAddress.parse(address), info, false, null);
		}, Text.literal("Join " + mateName + "?"), Text.literal("Leave this world and connect to " + address)));
	}
}
