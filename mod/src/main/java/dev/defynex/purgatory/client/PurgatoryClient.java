package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.entity.Entities;
import dev.defynex.purgatory.net.MusicPayload;
import dev.defynex.purgatory.net.Net;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.util.Identifier;

public class PurgatoryClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityModelLayerRegistry.registerModelLayer(FerrymanModel.LAYER, FerrymanModel::getTexturedModelData);
		EntityModelLayerRegistry.registerModelLayer(FerryModel.LAYER, FerryModel::getTexturedModelData);
		EntityRendererRegistry.register(Entities.FERRYMAN, FerrymanRenderer::new);
		EntityRendererRegistry.register(Entities.FERRY, FerryRenderer::new);

		ClientPlayNetworking.registerGlobalReceiver(MusicPayload.ID, (p, ctx) -> ctx.client().execute(() -> Music.play(p.track())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Talk.ID, (p, ctx) -> ctx.client().execute(() -> Caption.show(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Fade.ID, (p, ctx) -> ctx.client().execute(() -> Fade.start(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Ask.ID, (p, ctx) -> ctx.client().execute(() ->
				ctx.client().setScreen(new ChoiceScreen(p.id(), p.prompt(), p.options().split("\n")))));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Music.tick(mc);
			Fade.tick();
			if (mc.world != null) Caption.tick(mc);
		});
		HudElementRegistry.addLast(Identifier.of(Purgatory.MOD_ID, "overlay"), (ctx, tick) -> {
			Caption.render(ctx);
			Fade.render(ctx);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> Music.play("")));
	}
}
