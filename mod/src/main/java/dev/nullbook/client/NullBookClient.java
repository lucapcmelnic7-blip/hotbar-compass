package dev.nullbook.client;

import dev.nullbook.NullBookMod;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.MinecraftClient;

/** With the mod on your client too, the book opens the full Null menu instead of a chest. */
public class NullBookClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// tell the server we have the menu, so it doesn't open its chest version
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
			if (handler.getCommandDispatcher().getRoot().getChild("nullwormhole") != null) handler.sendChatCommand("nullwormhole hello");
		}));
		NullBookMod.openClientMenu = () -> MinecraftClient.getInstance().setScreen(new NullScreen());
	}
}
