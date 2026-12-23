package dev.luca.deflink.pvp;

import dev.luca.deflink.pvp.train.Cast;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.util.AssetInfo;
import net.minecraft.util.Identifier;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/** What the training bots look like. */
public final class BotSkins {
	private BotSkins() {}
	private static final Map<Cast, SkinTextures> ALL = new EnumMap<>(Cast.class);

	/** The skin of a bot, or null for everybody else. */
	public static SkinTextures of(UUID id) {
		if (id == null || id.version() != 3) return null; // bots have made-up ids
		Cast c = Cast.by(id);
		return c == null ? null : of(c);
	}
	public static SkinTextures of(Cast c) {
		return ALL.computeIfAbsent(c, k -> { Identifier t = Identifier.of("deflink", k.texture()); return SkinTextures.create(new AssetInfo.TextureAssetInfo(t, t), null, null, PlayerSkinType.WIDE); });
	}
}
