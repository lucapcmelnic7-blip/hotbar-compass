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
