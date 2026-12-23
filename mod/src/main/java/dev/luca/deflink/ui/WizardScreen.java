package dev.luca.deflink.ui;

import dev.luca.deflink.config.Config;
import dev.luca.deflink.net.Link;
import dev.luca.deflink.team.TeamActions;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;

/** First-time setup: team, look, keys. Three quick pages, skippable. */
public class WizardScreen extends PanelScreen {
	private enum Page { TEAM, JOIN, STYLE, KEYS }

	private Page page = Page.TEAM;
	private TextFieldWidget code;
	private String error = "";
	private String preset = "";

	public WizardScreen(Screen parent) {
		super("Setup", parent, 350, 220);
	}

	private void go(Page p) {
		page = p;
		error = "";
		clearAndInit();
	}

	@Override
	protected void init() {
		super.init();
		int x = px + 12, w = pw - 24, by = py + ph - 26;
		switch (page) {
			case TEAM -> {
				button(x, py + 70, w / 2 - 4, "Join a team", () -> go(Page.JOIN));
				button(x + w / 2 + 4, py + 70, w / 2 - 4, "Create a team", () -> {
					String err = TeamActions.create();
					if (err != null) { error = err; return; }
					go(Page.STYLE);
				});
				button(x, by, 80, "Skip setup", this::finish);
			}
			case JOIN -> {
				code = new DField(textRenderer, x, py + 66, 190, 20, Text.literal("Team code"));
				code.setMaxLength(24);
				code.setPlaceholder(Text.literal("DFL-XXXX-XXXX-XXXX"));
				// fill it in for them if a code is in the clipboard or was posted in chat
				String clip = Link.normalize(client.keyboard.getClipboard());
				if (clip.length() > 40) clip = "";
				java.util.regex.Matcher m = java.util.regex.Pattern.compile("DFL-[0-9A-Z]{4}-[0-9A-Z]{4}-[0-9A-Z]{4}").matcher(clip);
				code.setText(m.find() ? m.group() : TeamActions.seenCode);
				addDrawableChild(code);
				setInitialFocus(code);
				button(x + 194, py + 66, 50, "Paste", () -> code.setText(Link.normalize(client.keyboard.getClipboard())));
				button(x + 248, py + 66, w - 248, "Join", () -> {
					String err = TeamActions.join(code.getText());
					if (err != null) { error = err; return; }
					go(Page.STYLE);
				});
				button(x, by, 60, "Back", () -> go(Page.TEAM));
			}
			case STYLE -> {
				int bw = (w - 8) / 3;
				button(x, py + 96, bw, "PvP", () -> { pvp(); preset = "PvP"; });
				button(x + bw + 4, py + 96, bw, "Survival", () -> { survival(); preset = "Survival"; });
				button(x + 2 * (bw + 4), py + 96, bw, "Minimal", () -> { minimal(); preset = "Minimal"; });
				button(px + pw - 92, by, 80, "Next", () -> go(Page.KEYS));
			}
			case KEYS -> button(px + pw - 92, by, 80, "Done", this::finish);
		}
	}

	private void finish() {
		Config c = Config.get();
		c.wizardDone = true;
		Config.save();
		client.setScreen(new DeflinkScreen());
	}

	@Override
	public void close() {
		finish();
	}

	// ---- presets (only what's shown changes; everything stays editable in Settings)
	private static void pvp() {
		Config c = Config.get();
		c.cardStyle = Config.CardStyle.FULL;
		c.cardTotems = c.cardPearls = c.cardGapples = c.cardCrystals = c.cardCarts = true;
		c.framesEnabled = true;
		c.frameStyle = Config.FrameStyle.HEARTS;
		c.frameSort = Config.FrameSort.LOWEST_HP;
		c.alertLowHp.on = c.alertTotemPop.on = c.alertNoTotems.on = c.alertEnemyPing.on = true;
		c.countersEnabled = true;
		Config.save();
	}

	private static void survival() {
		Config c = Config.get();
		c.cardStyle = Config.CardStyle.COMPACT;
		c.cardGapples = c.cardCrystals = false;
		c.framesEnabled = true;
		c.frameStyle = Config.FrameStyle.BAR;
		c.frameSort = Config.FrameSort.DISTANCE;
		c.alertTotemPop.on = c.alertNoTotems.on = false;
		c.alertLowHp.on = c.alertDied.on = true;
		Config.save();
	}

	private static void minimal() {
		Config c = Config.get();
		c.cardStyle = Config.CardStyle.OFF;
		c.framesEnabled = false;
		c.countersEnabled = false;
		c.alertLowHp.on = c.alertTotemPop.on = c.alertNoTotems.on = c.alertArmor.on = false;
		c.alertDied.on = c.alertEnemyPing.on = true;
		Config.save();
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 12, w = pw - 24, y = py + 38;
		int step = page.ordinal() == 0 ? 1 : page == Page.JOIN ? 1 : page.ordinal();
		String dots = "Step " + step + " of 3";
		ctx.drawText(textRenderer, dots, px + pw - textRenderer.getWidth(dots) - 10, py + 10, DIM, false);
		switch (page) {
			case TEAM -> {
				ctx.drawText(textRenderer, "Welcome! Let's get you into a team.", x, y, TXT, true);
				para(ctx, "Got a code from a friend? Join. Starting fresh? Create one and send the code.", x, y + 14, w, MUT);
				ctx.drawItem(new ItemStack(Items.SPYGLASS), x, py + 100);
				para(ctx, "Only Deflink is needed. No server, no port forwarding.", x + 22, py + 104, w - 22, DIM);
			}
			case JOIN -> {
				ctx.drawText(textRenderer, "Join a team", x, y, TXT, true);
				para(ctx, "Paste the code a teammate sent you.", x, y + 14, w, MUT);
				para(ctx, "Tip: if they post it in Minecraft chat, you can just click it.", x, py + 96, w, DIM);
			}
			case STYLE -> {
				ctx.drawText(textRenderer, "How do you play?", x, y, TXT, true);
				para(ctx, "Picks what you see above teammates and which sounds warn you. Change anything later in Settings.", x, y + 14, w, MUT);
				ItemStack[] icons = {new ItemStack(Items.TOTEM_OF_UNDYING), new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.FEATHER)};
				int bw = (w - 8) / 3;
				for (int i = 0; i < 3; i++) ctx.drawItem(icons[i], x + i * (bw + 4) + bw / 2 - 8, py + 76);
				if (!preset.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, preset + " set ✔", px + pw / 2, py + 124, GOOD);
			}
			case KEYS -> {
				ctx.drawText(textRenderer, "The keys", x, y, TXT, true);
				String[][] keys = {
						{"J", "open Deflink"},
						{"G", "ping where you look  ·  hold for the ping wheel"},
						{"B", "hold to talk to your team"},
						{dev.luca.deflink.DeflinkClient.noteKey.getBoundKeyLocalizedText().getString(), "hold: leave a voice note here  ·  tap: listen to one"},
						{dev.luca.deflink.DeflinkClient.photoKey.getBoundKeyLocalizedText().getString(), "photo (hold: group photo)"}};
				int ky = y + 14;
				for (String[] k : keys) {
					ctx.fill(x, ky - 2, x + 16, ky + 10, 0xFF0E0E10);
					ctx.fill(x, ky - 2, x + 16, ky - 1, 0xFF3A3A40);
					ctx.drawCenteredTextWithShadow(textRenderer, k[0], x + 8, ky, ACC);
					ctx.drawText(textRenderer, k[1], x + 24, ky, TXT, false);
					ky += 15;
				}
				para(ctx, "Double-tap G = danger, sneak + G = loot. Change keys in Options > Controls.", x, ky + 4, w, MUT);
				String st = TeamStore.get().teamName;
				if (!st.isEmpty()) ctx.drawText(textRenderer, "Team: " + st, x, py + ph - 20, GOOD, false);
			}
		}
		if (!error.isEmpty()) para(ctx, error, x, py + ph - 44, w, BAD);
	}
}
