package dev.luca.deflink.ui;

import dev.luca.deflink.data.Friend;
import dev.luca.deflink.data.Store;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;

/** "Join" button: connect to the server a friend is playing on. */
public final class Join {
	private Join() {}

	public static void server(Screen from, Friend f) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (!f.joinable()) return;
		if (mc.world != null) {
			// Leaving a world safely differs between singleplayer and servers; keep it simple and explicit.
			Store.get().notice("Leave your world first, then press Join");
			return;
		}
		String address = f.server;
		if (!ServerAddress.isValid(address)) {
			Store.get().notice("Can't join " + address);
			return;
		}
		ServerInfo info = new ServerInfo(f.name + "'s server", address, ServerInfo.ServerType.OTHER);
		ConnectScreen.connect(new TitleScreen(), mc, ServerAddress.parse(address), info, false, null);
	}
}
