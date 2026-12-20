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
		ClientPlayNetworking.registerGlobalReceiver(Net.Sink.ID, (p, ctx) -> ctx.client().execute(() -> dev.defynex.purgatory.Clouds.sync(p.sinking(), p.still())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Storm.ID, (p, ctx) -> ctx.client().execute(() -> Weather.storm(p)));

		ClientPlayNetworking.registerGlobalReceiver(MusicPayload.ID, (p, ctx) -> ctx.client().execute(() -> Music.play(p.track())));
		ClientPlayNetworking.registerGlobalReceiver(Net.Talk.ID, (p, ctx) -> ctx.client().execute(() -> Caption.show(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Shrine.ID, (p, ctx) -> ctx.client().execute(() -> ThickFog.shrine(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Fade.ID, (p, ctx) -> ctx.client().execute(() -> Fade.start(p)));
		ClientPlayNetworking.registerGlobalReceiver(Net.Ask.ID, (p, ctx) -> ctx.client().execute(() ->
				ctx.client().setScreen(new ChoiceScreen(p.id(), p.prompt(), p.options().split("\n")))));

		ClientTickEvents.END_CLIENT_TICK.register(new ClientTickEvents.EndTick() {
			boolean hooked;
			@Override public void onEndTick(net.minecraft.client.MinecraftClient mc) {
				if (hooked || mc.getSoundManager() == null) return;
				hooked = true;
				// every sound heard in the Hollow sends out an echo ring
				mc.getSoundManager().registerListener((sound, set, range) -> {
					if (mc.world == null || !mc.world.getRegistryKey().getValue().toString().equals("purgatory:hollow")) return;
					if (sound.getCategory() == net.minecraft.sound.SoundCategory.AMBIENT || sound.getCategory() == net.minecraft.sound.SoundCategory.MUSIC) return;
					Echo.ping(new net.minecraft.util.math.Vec3d(sound.getX(), sound.getY(), sound.getZ()), sound.getVolume() * 1.4f);
				});
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			Music.tick(mc);
			Fade.tick();
			Weather.tick(mc);
			if (mc.world != null) Caption.tick(mc);
			CloudPuffs.tick(mc);
		});
		// the land overhead in the Inverted Sky: green grass, from below
		net.fabricmc.fabric.api.client.rendering.v1.BlockRenderLayerMap.putBlocks(net.minecraft.client.render.BlockRenderLayer.CUTOUT,
				dev.defynex.purgatory.Blocks2.INVERTED_GRASS, dev.defynex.purgatory.Blocks2.HANGING_PLANT);
		net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry.BLOCK.register((state, world, pos, tint) -> {
			if (pos == null) return 0x6DAA45;
			// a little variety across the meadows overhead
			double n = Math.sin(pos.getX() * 0.021) * Math.cos(pos.getZ() * 0.017);
			return n > 0.35 ? 0x79B44C : n < -0.35 ? 0x5E9B3E : 0x6DAA45;
		}, dev.defynex.purgatory.Blocks2.INVERTED_GRASS, dev.defynex.purgatory.Blocks2.HANGING_PLANT);
		net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.AFTER_ENTITIES.register(ctx -> { CloudPuffs.render(ctx); WindLines.render(ctx); });
		HudElementRegistry.addLast(Identifier.of(Purgatory.MOD_ID, "overlay"), (ctx, tick) -> {
			Weather.render(ctx);
			Caption.render(ctx);
			Fade.render(ctx);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> { Music.play(""); Weather.reset(); }));
	}
}
