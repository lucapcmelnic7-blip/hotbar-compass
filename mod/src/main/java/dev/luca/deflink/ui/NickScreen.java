package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** A name for a teammate that only I see. */
class NickScreen extends PanelScreen {
	private final String uuid;
	private String nick;

	NickScreen(Screen parent, String uuid) {
		super("Nickname", parent, 280, 116);
		this.uuid = uuid;
		nick = Config.get().nicks.getOrDefault(uuid, "");
	}

	private String real() { TeamStore.Member m = TeamStore.get().members.get(uuid); return m == null ? "?" : m.name; }

	@Override
	protected void init() {
		super.init();
		DField f = new DField(textRenderer, px + 10, py + 50, pw - 20, 18, Text.literal("Nickname"));
		f.setMaxLength(16);
		f.setText(nick);
		f.setPlaceholder(Text.literal(real()));
		f.setChangedListener(t -> nick = t);
		addDrawableChild(f);
		setInitialFocus(f);
		int hw = (pw - 24) / 2;
		button(px + 10, py + ph - 28, hw, "Cancel", this::close);
		button(px + 14 + hw, py + ph - 28, hw, "Save", this::save);
	}

	private void save() {
		String n = nick.replace('§', ' ').trim();
		if (n.isEmpty() || n.equals(real())) Config.get().nicks.remove(uuid); else Config.get().nicks.put(uuid, n);
		Config.save();
		close();
	}

	@Override
	public boolean keyPressed(KeyInput k) {
		if (k.key() == GLFW.GLFW_KEY_ENTER || k.key() == GLFW.GLFW_KEY_KP_ENTER) { save(); return true; }
		return super.keyPressed(k);
	}

	@Override
	public void render(DrawContext ctx, int mx, int my, float d) {
		super.render(ctx, mx, my, d);
		ctx.drawText(textRenderer, "For " + real() + ". Only you see it. Empty = their own name.", px + 11, py + 37, MUT, false);
	}
}
