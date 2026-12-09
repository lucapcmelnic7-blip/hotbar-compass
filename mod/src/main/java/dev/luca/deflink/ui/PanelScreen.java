package dev.luca.deflink.ui;

import dev.luca.deflink.data.Store;
import dev.luca.deflink.net.RelayConnection;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * The floating dark panel every Deflink screen sits in: tabs on top, status bar at the bottom.
 * Subclasses lay out their content inside (cx, cy, cw, ch).
 */
public abstract class PanelScreen extends Screen {
	public enum Tab { FRIENDS, CHATS, SETTINGS }

	protected int px, py, pw, ph;   // panel
	protected int cx, cy, cw, ch;   // content area
	private int seenVersion = -1;

	protected PanelScreen(String title) {
		super(Text.literal(title));
	}

	protected abstract Tab tab();

	/** Lay out widgets inside the content area. */
	protected abstract void build();

	/** Draw text and shapes on top of the widgets. */
	protected void draw(DrawContext ctx, int mouseX, int mouseY) {}

	@Override
	protected final void init() {
		pw = Math.min(560, width - 16);
		ph = Math.min(330, height - 16);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		cx = px + 10;
		cy = py + 30;
		cw = pw - 20;
		ch = ph - 30 - 18;

		int tx = px + 70;
		tabButton(Tab.FRIENDS, "Friends", tx);
		int unread = Store.get().totalUnread();
		tabButton(Tab.CHATS, unread > 0 ? "Chats (" + unread + ")" : "Chats", tx + 74);
		tabButton(Tab.SETTINGS, "Settings", tx + 148);
		addDrawableChild(ButtonWidget.builder(Text.literal("x"), b -> close()).dimensions(px + pw - 22, py + 6, 16, 16).build());

		seenVersion = Store.get().version;
		build();
	}

	private void tabButton(Tab t, String label, int x) {
		ButtonWidget b = addDrawableChild(ButtonWidget.builder(Text.literal(label), btn -> open(t)).dimensions(x, py + 5, 70, 18).build());
		b.active = t != tab();
	}

	protected void open(Tab t) {
		if (client == null) return;
		client.setScreen(switch (t) {
			case FRIENDS -> new FriendsScreen();
			case CHATS -> new ChatsScreen();
			case SETTINGS -> new SettingsScreen();
		});
	}

	/** Rebuild when the relay changes something. Subclasses keep typed text themselves. */
	@Override
	public void tick() {
		super.tick();
		if (Store.get().version != seenVersion) {
			beforeRebuild();
			clearAndInit();
		}
	}

	protected void beforeRebuild() {}

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.renderBackground(ctx, mouseX, mouseY, delta);
		ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, Colors.PANEL_EDGE);
		ctx.fill(px, py, px + pw, py + ph, Colors.PANEL);
		ctx.fill(px, py + 26, px + pw, py + 27, Colors.PANEL_EDGE);
		ctx.fill(px, py + ph - 17, px + pw, py + ph - 16, Colors.PANEL_EDGE);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.drawTextWithShadow(textRenderer, "Deflink", px + 10, py + 10, Colors.ACCENT);

		// status bar
		RelayConnection rc = RelayConnection.get();
		int dot = switch (rc.status()) {
			case ONLINE -> Colors.ONLINE;
			case CONNECTING, LOGGING_IN -> Colors.YELLOW;
			default -> Colors.ERROR;
		};
		int sy = py + ph - 12;
		ctx.fill(px + 10, sy + 1, px + 15, sy + 6, dot);
		Store st = Store.get();
		String left = rc.isOnline() ? "Connected as " + st.myName : rc.statusDetail();
		ctx.drawTextWithShadow(textRenderer, left, px + 20, sy, Colors.MUTED);
		if (!st.notice.isEmpty() && System.currentTimeMillis() - st.noticeAt < 8000) {
			int w = textRenderer.getWidth(st.notice);
			ctx.drawTextWithShadow(textRenderer, st.notice, px + pw - 10 - w, sy, Colors.YELLOW);
		}

		draw(ctx, mouseX, mouseY);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/** Shorten text to fit a width, adding "..." */
	protected String fit(String s, int maxWidth) {
		if (textRenderer.getWidth(s) <= maxWidth) return s;
		return textRenderer.trimToWidth(s, Math.max(0, maxWidth - textRenderer.getWidth("..."))) + "...";
	}
}
