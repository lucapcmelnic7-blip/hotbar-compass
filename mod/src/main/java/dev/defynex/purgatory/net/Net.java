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

	/** The frost bar, 0..100. */
	public record Frost(int value) implements CustomPayload {
		public static final Id<Frost> ID = key("frost");
		public static final PacketCodec<RegistryByteBuf, Frost> CODEC = PacketCodec.tuple(PacketCodecs.VAR_INT, Frost::value, Frost::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** A gust is coming from (dx, dz): visible wind thickens for `warn` ticks, then blows for about `gust`. */
	public record Wind(float dx, float dz, int warn, int gust) implements CustomPayload {
		public static final Id<Wind> ID = key("wind");
		public static final PacketCodec<RegistryByteBuf, Wind> CODEC = PacketCodec.tuple(
				PacketCodecs.FLOAT, Wind::dx, PacketCodecs.FLOAT, Wind::dz, PacketCodecs.VAR_INT, Wind::warn, PacketCodecs.VAR_INT, Wind::gust, Wind::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** Snowstorm strength for the client's whiteout (0 = clear). */
	public record Storm(float strength, float dx, float dz) implements CustomPayload {
		public static final Id<Storm> ID = key("storm");
		public static final PacketCodec<RegistryByteBuf, Storm> CODEC = PacketCodec.tuple(PacketCodecs.FLOAT, Storm::strength,
				PacketCodecs.FLOAT, Storm::dx, PacketCodecs.FLOAT, Storm::dz, Storm::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** The Inverted Sky: whether the clouds have stopped holding you (the server decides; the client only follows). */
	public record Sink(boolean sinking, int still) implements CustomPayload {
		public static final Id<Sink> ID = key("sink");
		public static final PacketCodec<RegistryByteBuf, Sink> CODEC = PacketCodec.tuple(PacketCodecs.BOOLEAN, Sink::sinking, PacketCodecs.VAR_INT, Sink::still, Sink::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** Where the skull stands (world id, centre), for the fog around it. Empty world = none. */
	public record Shrine(String world, int x, int y, int z) implements CustomPayload {
		public static final Id<Shrine> ID = key("shrine");
		public static final PacketCodec<RegistryByteBuf, Shrine> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Shrine::world,
				PacketCodecs.VAR_INT, Shrine::x, PacketCodecs.VAR_INT, Shrine::y, PacketCodecs.VAR_INT, Shrine::z, Shrine::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public static void register() {
		PayloadTypeRegistry.playS2C().register(Shrine.ID, Shrine.CODEC);
		PayloadTypeRegistry.playS2C().register(Sink.ID, Sink.CODEC);
		PayloadTypeRegistry.playS2C().register(Frost.ID, Frost.CODEC);
		PayloadTypeRegistry.playS2C().register(Wind.ID, Wind.CODEC);
		PayloadTypeRegistry.playS2C().register(Storm.ID, Storm.CODEC);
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
