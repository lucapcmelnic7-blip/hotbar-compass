package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.net.MusicPayload;
import dev.defynex.purgatory.net.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.util.Identifier;

public class PurgatoryClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(Net.Frost.ID, (p, ctx) -> ctx.client().execute(() -> Weather.frost(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Wind.ID, (p, ctx) -> ctx.client().execute(() -> Weather.wind(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Storm.ID, (p, ctx) -> ctx.client().execute(() -> Weather.storm(p)));

		ClientPlayNetworking.registerGlobalReceiver(MusicPayload.ID, (p, ctx) -> ctx.client().execute(() -> Music.play(p.track())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Talk.ID, (p, ctx) -> ctx.client().execute(() -> Caption.show(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Fade.ID, (p, ctx) -> ctx.client().execute(() -> Fade.start(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Ask.ID, (p, ctx) -> ctx.client().execute(() ->
				ctx.client().setScreen(new ChoiceScreen(p.id(), p.prompt(), p.options().split("\n")))));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Music.tick(mc);
			Fade.tick();
			Weather.tick(mc);
			if (mc.world != null) Caption.tick(mc);
		});
		HudElementRegistry.addLast(Identifier.of(Purgatory.MOD_ID, "overlay"), (ctx, tick) -> {
			Weather.render(ctx);
			Caption.render(ctx);
			Fade.render(ctx);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> { Music.play(""); Weather.reset(); }));
	}
}
