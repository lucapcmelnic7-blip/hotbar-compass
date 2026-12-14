package dev.defynex.purgatory.net;

import dev.defynex.purgatory.Purgatory;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Server tells the client which sector track to play ("" = silence). */
public record MusicPayload(String track) implements CustomPayload {
	public static final CustomPayload.Id<MusicPayload> ID = new CustomPayload.Id<>(Identifier.of(Purgatory.MOD_ID, "music"));
	public static final PacketCodec<RegistryByteBuf, MusicPayload> CODEC = PacketCodec.tuple(PacketCodecs.STRING, MusicPayload::track, MusicPayload::new);

	@Override
	public Id<? extends CustomPayload> getId() { return ID; }
}
