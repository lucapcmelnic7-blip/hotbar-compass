package dev.luca.deflink.ui;

import dev.luca.deflink.data.Friend;
import dev.luca.deflink.data.Store;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class FriendsScreen extends PanelScreen {
	private static final int ROW = 24;

	private record Line(int y, String name, int nameColor, String sub, int subColor, boolean header) {}

	private final List<Line> lines = new ArrayList<>();
	private TextFieldWidget addField;
	private String typed = "";
	private int page;

	public FriendsScreen() {
		super("Deflink - Friends");
	}

	@Override
	protected Tab tab() { return Tab.FRIENDS; }

	@Override
	protected void beforeRebuild() {
		if (addField != null) typed = addField.getText();
	}

	@Override
	protected void build() {
		Store st = Store.get();
		lines.clear();

		addField = new TextFieldWidget(textRenderer, cx, cy, cw - 64, 18, Text.literal("Add a friend"));
		addField.setMaxLength(16);
		addField.setPlaceholder(Text.literal("Add a friend by username..."));
		addField.setText(typed);
		addDrawableChild(addField);
		addDrawableChild(ButtonWidget.builder(Text.literal("Add"), b -> {
			String name = addField.getText().trim();
			if (!name.isEmpty()) {
				st.addFriend(name);
				typed = "";
				addField.setText("");
			}
		}).dimensions(cx + cw - 60, cy - 1, 60, 20).build());

		int listTop = cy + 26;
		int perPage = Math.max(1, (cy + ch - 22 - listTop) / ROW);

		List<Object> entries = new ArrayList<>();
		if (!st.incoming.isEmpty()) {
			entries.add("Friend requests (" + st.incoming.size() + ")");
			entries.addAll(st.incoming);
		}
		List<Friend> friends = st.sortedFriends();
		long onlineCount = friends.stream().filter(f -> f.online).count();
		entries.add("Friends - " + onlineCount + " online");
		if (friends.isEmpty()) entries.add("Nobody yet. Add a friend by their Minecraft name above.");
		entries.addAll(friends);
		if (!st.outgoing.isEmpty()) {
			entries.add("Sent requests");
			for (Store.Person p : st.outgoing) entries.add(new Pending(p));
		}

		int pages = Math.max(1, (entries.size() + perPage - 1) / perPage);
		page = Math.min(page, pages - 1);
		int from = page * perPage;
		int y = listTop;
		for (int i = from; i < Math.min(entries.size(), from + perPage); i++) {
			Object e = entries.get(i);
			int rowY = y;
			if (e instanceof String s) {
				boolean hint = s.startsWith("Nobody");
				lines.add(new Line(rowY, s, hint ? Colors.MUTED : Colors.TEXT, "", 0, true));
			} else if (e instanceof Store.Person p) {
				lines.add(new Line(rowY, p.name(), Colors.forPlayer(p.uuid()), "wants to be friends", Colors.MUTED, false));
				button("Accept", cx + cw - 124, rowY, 60, () -> st.request("friend_accept", p.uuid()));
				button("Decline", cx + cw - 60, rowY, 60, () -> st.request("friend_decline", p.uuid()));
			} else if (e instanceof Friend f) {
				lines.add(new Line(rowY, f.name, f.online ? Colors.forPlayer(f.uuid) : Colors.MUTED, f.statusLine(), Colors.MUTED, false));
				int bx = cx + cw - 20;
				button("x", bx, rowY, 20, () -> client.setScreen(new ConfirmRemove(this, f)));
				bx -= 52;
				button("Chat", bx, rowY, 50, () -> client.setScreen(new ChatScreen(f.uuid)));
				if (f.joinable()) {
					bx -= 52;
					button("Join", bx, rowY, 50, () -> Join.server(this, f));
				}
			} else if (e instanceof Pending p) {
				lines.add(new Line(rowY, p.person.name(), Colors.MUTED, "request sent", Colors.MUTED, false));
				button("Cancel", cx + cw - 60, rowY, 60, () -> st.request("friend_cancel", p.person.uuid()));
			}
			y += ROW;
		}

		if (pages > 1) {
			int by = cy + ch - 20;
			ButtonWidget prev = button("<", cx + cw - 44, by, 20, () -> { page--; clearAndInit(); });
			ButtonWidget next = button(">", cx + cw - 20, by, 20, () -> { page++; clearAndInit(); });
			prev.active = page > 0;
			next.active = page < pages - 1;
		}
		setInitialFocus(addField);
	}

	private record Pending(Store.Person person) {}

	private ButtonWidget button(String label, int x, int y, int w, Runnable action) {
		return addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> action.run()).dimensions(x, y + 2, w, 18).build());
	}

	@Override
	protected void draw(DrawContext ctx, int mouseX, int mouseY) {
		for (Line l : lines) {
			if (l.header) {
				ctx.drawTextWithShadow(textRenderer, l.name, cx, l.y + 8, l.nameColor);
				continue;
			}
			ctx.fill(cx - 4, l.y, cx + cw + 4, l.y + ROW - 2, Colors.ROW_SOFT);
			ctx.drawTextWithShadow(textRenderer, l.name, cx + 2, l.y + 3, l.nameColor);
			ctx.drawTextWithShadow(textRenderer, fit(l.sub, cw - 190), cx + 2, l.y + 13, l.subColor);
		}
	}

	/** "Remove X?" with a Block option. */
	private static class ConfirmRemove extends net.minecraft.client.gui.screen.ConfirmScreen {
		ConfirmRemove(FriendsScreen parent, Friend f) {
			super(yes -> {
				if (yes) Store.get().request("friend_remove", f.uuid);
				net.minecraft.client.MinecraftClient.getInstance().setScreen(new FriendsScreen());
			}, Text.literal("Remove " + f.name + " from your friends?"),
					Text.literal("You can add them again later. To stop them contacting you, block them from your chat with them."));
		}
	}
}
