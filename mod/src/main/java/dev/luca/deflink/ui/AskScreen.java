package dev.luca.deflink.ui;

import dev.luca.deflink.team.Events;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * A question from a teammate, answered with buttons instead of keys: watch my screen, take control,
 * join my server, play chess, "I need 2 totems". Opens on its own when no other screen is open;
 * Esc or waiting it out counts as "no".
 */
public class AskScreen extends PanelScreen {
	public static final long LIFE = 20_000;
	private final TeamStore.Toast ask;
	private final long shownAt = System.currentTimeMillis();
	private boolean done;

	public AskScreen(TeamStore.Toast ask) { this(ask, null); }

	public AskScreen(TeamStore.Toast ask, net.minecraft.client.gui.screen.Screen over) {
		super(ask.request != null ? "Item request" : "Question", over, 290, 124);
		this.ask = ask;
		ask.shown = true;
	}

	/** Opens the next waiting question, if any. Called every tick while no screen is open. */
	public static void openNext(MinecraftClient mc) {
		if (mc.player == null || mc.getOverlay() != null || dev.luca.deflink.team.Status.quiet() || dev.luca.deflink.team.Quiet.hours()) return;
		var cur = mc.currentScreen;
		// pops up over the game AND over menus (Deflink, inventories, pause); never while you're typing or dead
		boolean over = cur == null || cur instanceof DeflinkScreen || cur instanceof WatchScreen
				|| cur instanceof net.minecraft.client.gui.screen.ingame.HandledScreen<?>
				|| cur instanceof net.minecraft.client.gui.screen.GameMenuScreen;
		if (!over || cur instanceof AskScreen) return;
		if (cur == null && dev.luca.deflink.cosmetics.Cosmetics.fighting()) return; // not in the middle of a fight: it waits
		long now = System.currentTimeMillis();
		for (TeamStore.Toast t : TeamStore.get().toasts) {
			if (!t.isPopup() || t.answered || t.shown) continue;
			if (t.request != null && t.request.dismissed) continue;
			if (now - t.time > 45_000) continue;
			mc.setScreen(new AskScreen(t, cur));
			return;
		}
	}

	private String yesLabel() { return ask.request != null ? "I have it" : ask.yesLabel; }

	private String noLabel() { return ask.request != null ? "Ignore" : ask.noLabel; }

	@Override
	protected void init() {
		super.init();
		int bw = (pw - 30) / 2, by = py + ph - 30;
		button(px + 10, by, bw, yesLabel(), () -> answer(true));
		button(px + 20 + bw, by, bw, noLabel(), () -> answer(false));
	}

	private void answer(boolean yes) {
		if (done) return;
		done = true;
		ask.answered = true;
		MinecraftClient mc = MinecraftClient.getInstance();
		if (mc.currentScreen == this) mc.setScreen(parent); // back to what was open; the answer may open another screen
		if (ask.request != null) {
			if (yes) Events.onMyWay(ask.request); else ask.request.dismissed = true;
		} else if (yes) {
			if (ask.yes != null) ask.yes.run();
		} else if (ask.no != null) ask.no.run();
	}

	@Override
	public void tick() {
		if (System.currentTimeMillis() - shownAt > LIFE) answer(false); // no answer = no
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.key() == GLFW.GLFW_KEY_ESCAPE) { answer(false); return true; }
		return super.keyPressed(key);
	}

	@Override
	public void close() { answer(false); }

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 12, y = py + 40;
		ItemStack icon = ItemStack.EMPTY;
		Identifier id = ask.item == null ? null : Identifier.tryParse(ask.item);
		if (id != null && Registries.ITEM.containsId(id)) icon = new ItemStack(Registries.ITEM.get(id));
		if (!icon.isEmpty()) {
			// the item, large, on a dark tile
			ctx.fill(x, y, x + 36, y + 36, 0xFF101012);
			ctx.fill(x + 1, y + 1, x + 35, y + 35, 0xFF2A2A30);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(x + 2, y + 2);
			m.scale(2f, 2f);
			ctx.drawItem(icon, 0, 0);
			m.popMatrix();
			x += 46;
		}
		int w = px + pw - 12 - x;
		int ty = para(ctx, ask.text, x, y + 2, w, TXT);
		if (ask.sub != null && !ask.sub.isEmpty()) para(ctx, ask.sub, x, ty + 3, w, MUT);
		// time left to answer
		float left = 1f - Math.min(1f, (System.currentTimeMillis() - shownAt) / (float) LIFE);
		int bx = px + 10, bw = pw - 20, by = py + ph - 36;
		ctx.fill(bx, by, bx + bw, by + 2, 0xFF2A2A30);
		ctx.fill(bx, by, bx + Math.round(bw * left), by + 2, ACC);
	}
}
