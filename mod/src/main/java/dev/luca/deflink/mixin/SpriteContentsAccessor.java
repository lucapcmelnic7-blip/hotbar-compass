package dev.luca.deflink.mixin;

import net.minecraft.client.texture.SpriteContents;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The texture name behind a block's sprite (for the 3D chunk view). */
@Mixin(SpriteContents.class)
public interface SpriteContentsAccessor {
	@Accessor("id")
	Identifier deflink$id();
}
