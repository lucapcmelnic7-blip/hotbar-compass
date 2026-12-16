package dev.luca.deflink.browser;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.texture.AbstractTexture;

/** Lets the game draw the browser's picture like any other texture (in menus, on the HUD and in the world). */
final class BrowserTexture extends AbstractTexture {
	void set(GpuTexture tex, GpuTextureView view) {
		glTexture = tex;
		glTextureView = view;
		if (sampler == null) sampler = RenderSystem.getSamplerCache().get(FilterMode.LINEAR);
	}

	boolean ready() { return glTextureView != null; }

	@Override
	public void close() {
		// the browser owns the GPU texture; never free it from here
		glTexture = null;
		glTextureView = null;
	}
}
