package dev.defynex.worldsmith.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

/** Every message between the Worldsmith server and client. */
public final class Net {
	private Net() {}

	private static <T extends CustomPayload> CustomPayload.Id<T> key(String name) {
		return new CustomPayload.Id<>(Identifier.of("worldsmith", name));
	}

	/** The settings of the dimension the player is in ("" = not in one). */
	public record Env(String json) implements CustomPayload {
		public static final Id<Env> ID = key("env");
		public static final PacketCodec<RegistryByteBuf, Env> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Env::json, Env::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** Opens or refreshes the editor: all dimensions, the one you are in, and the sounds available. */
	public record Editor(String dims, String current, String sounds, boolean open) implements CustomPayload {
		public static final Id<Editor> ID = key("editor");
		public static final PacketCodec<RegistryByteBuf, Editor> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, Editor::dims, PacketCodecs.STRING, Editor::current, PacketCodecs.STRING, Editor::sounds, PacketCodecs.BOOLEAN, Editor::open, Editor::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public record Toast(String title, String text) implements CustomPayload {
		public static final Id<Toast> ID = key("toast");
		public static final PacketCodec<RegistryByteBuf, Toast> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Toast::title, PacketCodecs.STRING, Toast::text, Toast::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public record Fade(int in, int hold, int out) implements CustomPayload {
		public static final Id<Fade> ID = key("fade");
		public static final PacketCodec<RegistryByteBuf, Fade> CODEC = PacketCodec.tuple(
				PacketCodecs.VAR_INT, Fade::in, PacketCodecs.VAR_INT, Fade::hold, PacketCodecs.VAR_INT, Fade::out, Fade::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** List of sound files on the server: JSON [{name, hash, size}]. */
	public record SoundList(String json) implements CustomPayload {
		public static final Id<SoundList> ID = key("sound_list");
		public static final PacketCodec<RegistryByteBuf, SoundList> CODEC = PacketCodec.tuple(PacketCodecs.STRING, SoundList::json, SoundList::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** A piece of a sound file. */
	public record SoundChunk(String hash, int index, int total, byte[] data) implements CustomPayload {
		public static final Id<SoundChunk> ID = key("sound_chunk");
		public static final PacketCodec<RegistryByteBuf, SoundChunk> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, SoundChunk::hash, PacketCodecs.VAR_INT, SoundChunk::index, PacketCodecs.VAR_INT, SoundChunk::total,
				PacketCodecs.BYTE_ARRAY, SoundChunk::data, SoundChunk::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** A client effect: "shake" (strength,seconds), "tint" (rrggbb,strength,seconds), "music" (name). */
	public record Fx(String kind, String args) implements CustomPayload {
		public static final Id<Fx> ID = key("fx");
		public static final PacketCodec<RegistryByteBuf, Fx> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Fx::kind, PacketCodecs.STRING, Fx::args, Fx::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** Opens or refreshes the effect editor: nodes of a dimension, plus what to focus (block, zone or all). */
	public record NodeEditor(String dim, String nodes, String focus, boolean open) implements CustomPayload {
		public static final Id<NodeEditor> ID = key("node_editor");
		public static final PacketCodec<RegistryByteBuf, NodeEditor> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, NodeEditor::dim, PacketCodecs.STRING, NodeEditor::nodes, PacketCodecs.STRING, NodeEditor::focus, PacketCodecs.BOOLEAN, NodeEditor::open, NodeEditor::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	// ---- client to server

	/** Saves a node (id 0 = new) in a dimension. */
	public record NodeSave(String dim, String json) implements CustomPayload {
		public static final Id<NodeSave> ID = key("node_save");
		public static final PacketCodec<RegistryByteBuf, NodeSave> CODEC = PacketCodec.tuple(PacketCodecs.STRING, NodeSave::dim, PacketCodecs.STRING, NodeSave::json, NodeSave::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** delete / capture / fire / reset / toggle on a node. */
	public record NodeCmd(String dim, int id, String cmd) implements CustomPayload {
		public static final Id<NodeCmd> ID = key("node_cmd");
		public static final PacketCodec<RegistryByteBuf, NodeCmd> CODEC = PacketCodec.tuple(PacketCodecs.STRING, NodeCmd::dim, PacketCodecs.VAR_INT, NodeCmd::id, PacketCodecs.STRING, NodeCmd::cmd, NodeCmd::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public record Update(String id, String json) implements CustomPayload {
		public static final Id<Update> ID = key("update");
		public static final PacketCodec<RegistryByteBuf, Update> CODEC = PacketCodec.tuple(PacketCodecs.STRING, Update::id, PacketCodecs.STRING, Update::json, Update::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	/** create / clone / delete / tp / setspawn / test / edit / leave, with a target id and an argument. */
	public record Action(String action, String id, String arg) implements CustomPayload {
		public static final Id<Action> ID = key("action");
		public static final PacketCodec<RegistryByteBuf, Action> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, Action::action, PacketCodecs.STRING, Action::id, PacketCodecs.STRING, Action::arg, Action::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public record SoundRequest(String hash) implements CustomPayload {
		public static final Id<SoundRequest> ID = key("sound_request");
		public static final PacketCodec<RegistryByteBuf, SoundRequest> CODEC = PacketCodec.tuple(PacketCodecs.STRING, SoundRequest::hash, SoundRequest::new);
		@Override public Id<? extends CustomPayload> getId() { return ID; }
	}

	public record ToolState(String json, boolean open) implements CustomPayload {
		public static final Id<ToolState> ID = key("tool_state");
		public static final PacketCodec<RegistryByteBuf, ToolState> CODEC = PacketCodec.tuple(PacketCodecs.STRING, ToolState::json, PacketCodecs.BOOLEAN, ToolState::open, ToolState::new);

		@Override
		public Id<? extends CustomPayload> getId() { return ID; }
	}

	public record ToolCmd(String op, String settings, String arg) implements CustomPayload {
		public static final Id<ToolCmd> ID = key("tool_cmd");
		public static final PacketCodec<RegistryByteBuf, ToolCmd> CODEC = PacketCodec.tuple(
				PacketCodecs.STRING, ToolCmd::op, PacketCodecs.STRING, ToolCmd::settings, PacketCodecs.STRING, ToolCmd::arg, ToolCmd::new);

		@Override
		public Id<? extends CustomPayload> getId() { return ID; }
	}

	public static void register() {
		PayloadTypeRegistry.playS2C().register(ToolState.ID, ToolState.CODEC);
		PayloadTypeRegistry.playC2S().register(ToolCmd.ID, ToolCmd.CODEC);
		PayloadTypeRegistry.playS2C().register(Env.ID, Env.CODEC);
		PayloadTypeRegistry.playS2C().register(Editor.ID, Editor.CODEC);
		PayloadTypeRegistry.playS2C().register(Toast.ID, Toast.CODEC);
		PayloadTypeRegistry.playS2C().register(Fade.ID, Fade.CODEC);
		PayloadTypeRegistry.playS2C().register(SoundList.ID, SoundList.CODEC);
		PayloadTypeRegistry.playS2C().register(SoundChunk.ID, SoundChunk.CODEC);
		PayloadTypeRegistry.playS2C().register(Fx.ID, Fx.CODEC);
		PayloadTypeRegistry.playS2C().register(NodeEditor.ID, NodeEditor.CODEC);
		PayloadTypeRegistry.playC2S().register(NodeSave.ID, NodeSave.CODEC);
		PayloadTypeRegistry.playC2S().register(NodeCmd.ID, NodeCmd.CODEC);
		PayloadTypeRegistry.playC2S().register(Update.ID, Update.CODEC);
		PayloadTypeRegistry.playC2S().register(Action.ID, Action.CODEC);
		PayloadTypeRegistry.playC2S().register(SoundRequest.ID, SoundRequest.CODEC);
	}

	public static void send(ServerPlayerEntity p, CustomPayload payload) {
		if (ServerPlayNetworking.canSend(p, payload.getId())) ServerPlayNetworking.send(p, payload);
	}
}
