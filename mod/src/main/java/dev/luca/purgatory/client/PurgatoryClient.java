package dev.luca.purgatory.client;

import dev.luca.purgatory.net.MusicPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class PurgatoryClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(MusicPayload.ID, (payload, ctx) -> ctx.client().execute(() -> Music.play(payload.track())));
		ClientTickEvents.END_CLIENT_TICK.register(Music::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> Music.play("")));
	}
}
