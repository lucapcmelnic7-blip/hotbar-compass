package dev.luca.deflink.ui;

import dev.luca.deflink.data.Ago;
import dev.luca.deflink.data.ChatMessage;
import dev.luca.deflink.data.Friend;
import dev.luca.deflink.data.Store;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class ChatsScreen extends PanelScreen {
	private static final int ROW = 30;

	private record Row(int y, String uuid) {}

	private final List<Row> rows = new ArrayList<>();
	private int page;

	public ChatsScreen() {
		super("Deflink - Chats");
	}

	@Override
	protected Tab tab() { return Tab.CHATS; }

	@Override
	protected void build() {
		rows.clear();
		List<String> convs = Store.get().conversations();
		int perPage = Math.max(1, (ch - 24) / ROW);
		int pages = Math.max(1, (convs.size() + perPage - 1) / perPage);
		page = Math.min(page, pages - 1);
		int y = cy;
		for (int i = page * perPage; i < Math.min(convs.size(), (page + 1) * perPage); i++) {
			String uuid = convs.get(i);
			rows.add(new Row(y, uuid));
			// An invisible-label button makes the whole row clickable; the text is drawn on top.
			addDrawableChild(ButtonWidget.builder(Text.empty(), b -> client.setScreen(new ChatScreen(uuid)))
					.dimensions(cx, y, cw, ROW - 4).build());
			y += ROW;
		}
		if (pages > 1) {
			ButtonWidget prev = addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> { page--; clearAndInit(); }).dimensions(cx + cw - 44, cy + ch - 20, 20, 18).build());
			ButtonWidget next = addDrawableChild(ButtonWidget.builder(Text.literal(">"), b -> { page++; clearAndInit(); }).dimensions(cx + cw - 20, cy + ch - 20, 20, 18).build());
			prev.active = page > 0;
			next.active = page < pages - 1;
		}
	}

	@Override
	protected void draw(DrawContext ctx, int mouseX, int mouseY) {
		Store st = Store.get();
		if (rows.isEmpty()) {
			ctx.drawCenteredTextWithShadow(textRenderer, "No chats yet. Go to Friends and press Chat.", px + pw / 2, cy + 40, Colors.MUTED);
			return;
		}
		for (Row r : rows) {
			Friend f = st.friends.get(r.uuid);
			List<ChatMessage> c = st.chat(r.uuid);
			ChatMessage last = c.isEmpty() ? null : c.get(c.size() - 1);
			int unread = st.unread(r.uuid);

			int nameColor = f != null && f.online ? Colors.forPlayer(r.uuid) : Colors.MUTED;
			ctx.drawTextWithShadow(textRenderer, st.nameOf(r.uuid), cx + 8, r.y + 4, nameColor);
			if (f != null && f.online) ctx.fill(cx + 3, r.y + 6, cx + 6, r.y + 9, Colors.ONLINE);

			if (last != null) {
				String preview = (last.mine ? "You: " : "") + last.text;
				ctx.drawTextWithShadow(textRenderer, fit(preview, cw - 110), cx + 8, r.y + 15, unread > 0 ? Colors.TEXT : Colors.MUTED);
				String when = Ago.of(last.ts);
				ctx.drawTextWithShadow(textRenderer, when, cx + cw - 8 - textRenderer.getWidth(when), r.y + 4, Colors.MUTED);
			}
			if (unread > 0) {
				// Drawn like an item stack count.
				String n = String.valueOf(unread);
				ctx.drawTextWithShadow(textRenderer, n, cx + cw - 8 - textRenderer.getWidth(n), r.y + 15, Colors.ACCENT);
			}
		}
	}
}
