package dev.luca.deflink.ui;

import dev.luca.deflink.DeflinkClient;
import dev.luca.deflink.config.DeflinkConfig;
import dev.luca.deflink.data.Store;
import dev.luca.deflink.net.RelayConnection;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

public class SettingsScreen extends PanelScreen {
	private static final String[] WHO = {"everyone", "friends", "nobody"};

	private record Label(int y, String text, int color) {}

	private final List<Label> labels = new ArrayList<>();
	private TextFieldWidget relayField;
	private String typedRelay;

	public SettingsScreen() {
		super("Deflink - Settings");
	}

	@Override
	protected Tab tab() { return Tab.SETTINGS; }

	@Override
	protected void beforeRebuild() {
		if (relayField != null) typedRelay = relayField.getText();
	}

	@Override
	protected void build() {
		Store st = Store.get();
		DeflinkConfig cfg = DeflinkConfig.get();
		labels.clear();
		int half = (cw - 10) / 2;
		int rx = cx + half + 10;
		int y = cy;

		// --- privacy (left) ---
		labels.add(new Label(y, "Privacy", Colors.TEXT));
		y += 12;
		addDrawableChild(ButtonWidget.builder(Text.literal("Who can message me: " + cap(st.whoCanMessage)), b -> {
			int i = 0;
			for (int k = 0; k < WHO.length; k++) if (WHO[k].equals(st.whoCanMessage)) i = k;
			st.setWhoCanMessage(WHO[(i + 1) % WHO.length]);
		}).dimensions(cx, y, half, 20).build()).active = RelayConnection.get().isOnline();
		y += 24;
		addDrawableChild(ButtonWidget.builder(Text.literal("Show my server to friends: " + onOff(cfg.shareServer)), b -> {
			cfg.shareServer = !cfg.shareServer;
			DeflinkConfig.save();
			DeflinkClient.resendPresence();
			clearAndInit();
		}).dimensions(cx, y, half, 20).build());
		y += 24;
		addDrawableChild(ButtonWidget.builder(Text.literal("Popups and sounds: " + onOff(cfg.toasts)), b -> {
			cfg.toasts = !cfg.toasts;
			DeflinkConfig.save();
			clearAndInit();
		}).dimensions(cx, y, half, 20).build());
		y += 30;

		// --- blocked players (left, below) ---
		labels.add(new Label(y, "Blocked players (" + st.blocked.size() + ")", Colors.TEXT));
		y += 12;
		if (st.blocked.isEmpty()) labels.add(new Label(y + 4, "Nobody blocked.", Colors.MUTED));
		for (Store.Person p : st.blocked) {
			if (y > cy + ch - 24) break;
			labels.add(new Label(y + 6, p.name(), Colors.MUTED));
			addDrawableChild(ButtonWidget.builder(Text.literal("Unblock"), b -> st.request("unblock", p.uuid()))
					.dimensions(cx + half - 60, y, 60, 20).build());
			y += 22;
		}

		// --- relay (right) ---
		int ry = cy;
		labels.add(new Label(ry, "Relay server", Colors.TEXT));
		ry += 12;
		relayField = new TextFieldWidget(textRenderer, rx, ry, half, 18, Text.literal("Relay address"));
		relayField.setMaxLength(200);
		relayField.setText(typedRelay != null ? typedRelay : cfg.relayUrl);
		addDrawableChild(relayField);
		ry += 22;
		addDrawableChild(ButtonWidget.builder(Text.literal("Save and reconnect"), b -> {
			cfg.relayUrl = relayField.getText().trim();
			DeflinkConfig.save();
			typedRelay = null;
			RelayConnection.get().reconnect();
		}).dimensions(rx, ry, half, 20).build());
		ry += 28;
		labels.add(new Label(ry, "Your chat history is saved on your PC.", Colors.MUTED));
		labels.add(new Label(ry + 10, "The relay deletes messages once delivered.", Colors.MUTED));
	}

	private static String onOff(boolean b) { return b ? "On" : "Off"; }

	private static String cap(String s) {
		return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	@Override
	protected void draw(DrawContext ctx, int mouseX, int mouseY) {
		int half = (cw - 10) / 2;
		for (Label l : labels) {
			boolean right = l.text.startsWith("Relay") || l.text.startsWith("Your chat") || l.text.startsWith("The relay");
			ctx.drawTextWithShadow(textRenderer, fit(l.text, half), right ? cx + half + 10 : cx, l.y, l.color);
		}
	}
}
