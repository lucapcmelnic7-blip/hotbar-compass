package dev.defynex.worldsmith.client;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** The "Config" button in the Mods list opens the dimension editor. */
public class ModMenuEntry implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return parent -> {
			MinecraftClient mc = MinecraftClient.getInstance();
			if (mc.player == null || !ClientPlayNetworking.canSend(Net.Action.ID)) return new Notice(parent);
			EditorScreen s = new EditorScreen(parent);
			ClientPlayNetworking.send(new Net.Action("edit", "", ""));
			return s;
		};
	}

	/** Shown when you open it from the main menu. */
	static class Notice extends Screen {
		private final Screen parent;

		Notice(Screen parent) {
			super(Text.literal("Worldsmith"));
			this.parent = parent;
		}

		@Override
		protected void init() {
			addDrawableChild(ButtonWidget.builder(Text.literal("Back"), b -> close()).dimensions(width / 2 - 60, height / 2 + 30, 120, 20).build());
		}

		@Override
		public void render(DrawContext ctx, int mx, int my, float d) {
			super.render(ctx, mx, my, d);
			ctx.drawCenteredTextWithShadow(textRenderer, "Worldsmith", width / 2, height / 2 - 40, 0xFFE89868);
			ctx.drawCenteredTextWithShadow(textRenderer, "The dimension editor works inside a world.", width / 2, height / 2 - 20, 0xFFEBECF0);
			ctx.drawCenteredTextWithShadow(textRenderer, "Open a world with cheats on (or join your server as op), then press U or type /ws edit.", width / 2, height / 2 - 6, 0xFF96989F);
		}

		@Override
		public void close() { if (client != null) client.setScreen(parent); }
	}
}
