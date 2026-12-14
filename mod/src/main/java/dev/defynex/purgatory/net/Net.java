package dev.defynex.purgatory.net;

import dev.defynex.purgatory.Purgatory;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Every message between the server and the Purgatory client. */
public final class Net {
	private Net() {}

	private static <T extends CustomPayload> CustomPayload.Id<T> key(String name) {
		return new CustomPayload.Id<>(Identifier.of(Purgatory.MOD_ID, name));
	}

	/** A line of speech: typed out at the bottom of the screen with a voice blip. */
	public record Talk(String name, String text, String voice, float pitch) implements CustomPayload {
		public static final Id<Talk> ID = key("talk");
		public static final PacketCodec<RegistryByteBuf, Talk> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, Talk::name, PacketCodecs.STRING, Talk::text, PacketCodecs.STRING, Talk::voice, PacketCodecs.FLOAT, Talk::pitch, Talk::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** A question with choices (options separated by '\n'). */
	public record Ask(String id, String prompt, String options) implements CustomPayload {
		public static final Id<Ask> ID = key("ask");
		public static final PacketCodec<RegistryByteBuf, Ask> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, Ask::id, PacketCodecs.STRING, Ask::prompt, PacketCodecs.STRING, Ask::options, Ask::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** The player's answer (-1 = walked away). */
	public record Answer(String id, int choice) implements CustomPayload {
		public static final Id<Answer> ID = key("answer");
		public static final PacketCodec<RegistryByteBuf, Answer> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, Answer::id, PacketCodecs.VAR_INT, Answer::choice, Answer::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** Fade the screen to black and back, in ticks. */
	public record Fade(int in, int hold, int out) implements CustomPayload {
		public static final Id<Fade> ID = key("fade");
		public static final PacketCodec<RegistryByteBuf, Fade> CODEC = PacketCodec.tuple(
				PacketCodecs.VAR_INT, Fade::in, PacketCodecs.VAR_INT, Fade::hold, PacketCodecs.VAR_INT, Fade::out, Fade::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public static void register() {
		PayloadTypeRegistry.playS2C().register(MusicPayload.ID, MusicPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(Talk.ID, Talk.CODEC);
		PayloadTypeRegistry.playS2C().register(Ask.ID, Ask.CODEC);
		PayloadTypeRegistry.playS2C().register(Fade.ID, Fade.CODEC);
		PayloadTypeRegistry.playC2S().register(Answer.ID, Answer.CODEC);
	}

	public static void send(ServerPlayerEntity p, CustomPayload payload) {
		if (ServerPlayNetworking.canSend(p, payload.getId())) ServerPlayNetworking.send(p, payload);
	}
}
