package dev.luca.deflink.ui;

import dev.luca.deflink.data.Ago;
import dev.luca.deflink.data.ChatMessage;
import dev.luca.deflink.data.Friend;
import dev.luca.deflink.data.Store;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.OrderedText;
import net.minecraft.text.StringVisitable;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/** One conversation. */
public class ChatScreen extends PanelScreen {
	private static final int MAX = 256;

	private final String friendUuid;
	private TextFieldWidget input;
	private String typed = "";
	private int scroll; // pixels scrolled up from the newest message
	private int contentHeight;

	public ChatScreen(String friendUuid) {
		super("Deflink - Chat");
		this.friendUuid = friendUuid;
	}

	@Override
	protected Tab tab() { return Tab.CHATS; }

	@Override
	protected void beforeRebuild() {
		if (input != null) typed = input.getText();
	}

	@Override
	protected void build() {
		Store st = Store.get();
		st.openChat(friendUuid);

		addDrawableChild(ButtonWidget.builder(Text.literal("<"), b -> open(Tab.CHATS)).dimensions(cx, cy, 20, 20).build());

		int bx = cx + cw;
		bx -= 54;
		addDrawableChild(ButtonWidget.builder(Text.literal("Report"), b -> confirmReport()).dimensions(bx, cy, 54, 20).build());
		bx -= 52;
		addDrawableChild(ButtonWidget.builder(Text.literal("Block"), b -> confirmBlock()).dimensions(bx, cy, 50, 20).build());
		if (!st.friends.containsKey(friendUuid)) {
			bx -= 72;
			String name = st.nameOf(friendUuid);
			addDrawableChild(ButtonWidget.builder(Text.literal("Add friend"), b -> st.addFriend(name)).dimensions(bx, cy, 70, 20).build());
		}

		int iy = cy + ch - 20;
		input = new TextFieldWidget(textRenderer, cx, iy, cw - 62, 18, Text.literal("Message"));
		input.setMaxLength(MAX);
		input.setPlaceholder(Text.literal("Message " + st.nameOf(friendUuid) + "..."));
		input.setText(typed);
		addDrawableChild(input);
		addDrawableChild(ButtonWidget.builder(Text.literal("Send"), b -> sendTyped()).dimensions(cx + cw - 58, iy - 1, 58, 20).build());

		List<ChatMessage> c = st.chat(friendUuid);
		if (!c.isEmpty()) {
			ChatMessage last = c.get(c.size() - 1);
			if (last.mine && last.state == ChatMessage.State.FAILED) {
				addDrawableChild(ButtonWidget.builder(Text.literal("Retry"), b -> st.retry(friendUuid, last))
						.dimensions(cx + cw - 58, iy - 24, 58, 18).build());
			}
		}
		setInitialFocus(input);
	}

	private void sendTyped() {
		String text = input.getText().trim();
		if (text.isEmpty()) return;
		Store.get().sendMessage(friendUuid, text);
		input.setText("");
		typed = "";
		scroll = 0;
	}

	private void confirmBlock() {
		String name = Store.get().nameOf(friendUuid);
		MinecraftClient.getInstance().setScreen(new ConfirmScreen(yes -> {
			if (yes) Store.get().request("block", friendUuid);
			MinecraftClient.getInstance().setScreen(yes ? new FriendsScreen() : new ChatScreen(friendUuid));
		}, Text.literal("Block " + name + "?"),
				Text.literal("They won't be able to message you or send friend requests, and they're removed from your friends. They aren't told.")));
	}

	private void confirmReport() {
		String name = Store.get().nameOf(friendUuid);
		MinecraftClient.getInstance().setScreen(new ConfirmScreen(yes -> {
			if (yes) Store.get().report(friendUuid, "Reported from chat");
			MinecraftClient.getInstance().setScreen(new ChatScreen(friendUuid));
		}, Text.literal("Report " + name + "?"),
				Text.literal("Your last 20 messages with them are sent along so a moderator can see what happened. You can also block them.")));
	}

	@Override
	public boolean keyPressed(KeyInput input) {
		if ((input.key() == GLFW.GLFW_KEY_ENTER || input.key() == GLFW.GLFW_KEY_KP_ENTER) && this.input.isFocused()) {
			sendTyped();
			return true;
		}
		return super.keyPressed(input);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int view = (cy + ch - 26) - (cy + 26);
		scroll = (int) Math.max(0, Math.min(Math.max(0, contentHeight - view), scroll + verticalAmount * 20));
		return true;
	}

	@Override
	public void removed() {
		if (Store.get().openChat != null && Store.get().openChat.equals(friendUuid)) Store.get().openChat = null;
		super.removed();
	}

	@Override
	protected void draw(DrawContext ctx, int mouseX, int mouseY) {
		Store st = Store.get();
		Friend f = st.friends.get(friendUuid);
		String name = st.nameOf(friendUuid);
		int nameColor = Colors.forPlayer(friendUuid);
		ctx.drawTextWithShadow(textRenderer, name, cx + 28, cy + 1, nameColor);
		ctx.drawTextWithShadow(textRenderer, f != null ? f.statusLine() : "Not your friend", cx + 28, cy + 11, Colors.MUTED);

		// counter like vanilla chat's limit
		String count = input.getText().length() + "/" + MAX;
		ctx.drawTextWithShadow(textRenderer, count, cx + cw - 62 - 4 - textRenderer.getWidth(count), cy + ch - 34, Colors.MUTED);

		int top = cy + 26;
		int bottom = cy + ch - 26 - 12;
		int textWidth = cw - 12;

		// Lay out from the newest message upwards.
		record Block(String head, int headColor, String time, List<OrderedText> body, String foot, int footColor) {}
		List<Block> blocks = new ArrayList<>();
		for (ChatMessage m : st.chat(friendUuid)) {
			String foot = null;
			int footColor = Colors.MUTED;
			if (m.mine) {
				switch (m.state) {
					case SENDING -> foot = "sending...";
					case WAITING -> foot = "waiting - delivers when " + name + " is online";
					case FAILED -> { foot = "not sent: " + (m.error == null ? "error" : m.error); footColor = Colors.ERROR; }
					default -> {}
				}
			}
			blocks.add(new Block(m.mine ? "You" : name, m.mine ? Colors.ME : nameColor, Ago.clock(m.ts),
					textRenderer.wrapLines(StringVisitable.plain(m.text), textWidth), foot, footColor));
		}

		int total = 0;
		for (Block b : blocks) total += 10 + b.body.size() * 10 + (b.foot != null ? 10 : 0) + 6;
		contentHeight = total;

		ctx.enableScissor(cx, top, cx + cw, bottom);
		int y = bottom + scroll;
		for (int i = blocks.size() - 1; i >= 0 && y > top - 400; i--) {
			Block b = blocks.get(i);
			int h = 10 + b.body.size() * 10 + (b.foot != null ? 10 : 0);
			y -= h + 6;
			int yy = y;
			ctx.drawTextWithShadow(textRenderer, b.head, cx + 4, yy, b.headColor);
			ctx.drawTextWithShadow(textRenderer, b.time, cx + 8 + textRenderer.getWidth(b.head), yy, Colors.MUTED);
			yy += 10;
			for (OrderedText line : b.body) {
				ctx.drawTextWithShadow(textRenderer, line, cx + 4, yy, Colors.TEXT);
				yy += 10;
			}
			if (b.foot != null) ctx.drawTextWithShadow(textRenderer, b.foot, cx + 4, yy, b.footColor);
		}
		ctx.disableScissor();

		if (blocks.isEmpty()) {
			ctx.drawCenteredTextWithShadow(textRenderer, "Say hi to " + name + "!", px + pw / 2, (top + bottom) / 2, Colors.MUTED);
		}
	}
}
