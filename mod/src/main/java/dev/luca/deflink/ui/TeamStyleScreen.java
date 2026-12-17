package dev.luca.deflink.ui;

import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import dev.luca.deflink.team.TeamStore;
import com.google.gson.JsonObject;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

/** Admins: the team's name, icon, colour and tag (everyone in the team sees them). */
public class TeamStyleScreen extends PanelScreen {
	private static final Item[] ICONS = {
			Items.WHITE_BANNER, Items.NETHERITE_SWORD, Items.DIAMOND_SWORD, Items.MACE, Items.BOW, Items.TRIDENT,
			Items.SHIELD, Items.TOTEM_OF_UNDYING, Items.END_CRYSTAL, Items.ENDER_PEARL, Items.DRAGON_HEAD, Items.WITHER_SKELETON_SKULL,
			Items.NETHER_STAR, Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT, Items.TNT, Items.FIRE_CHARGE,
			Items.ELYTRA, Items.BEACON, Items.ENCHANTED_GOLDEN_APPLE, Items.HEART_OF_THE_SEA, Items.ECHO_SHARD, Items.AMETHYST_SHARD,
			Items.CREEPER_HEAD, Items.ZOMBIE_HEAD, Items.SKELETON_SKULL, Items.PIGLIN_HEAD, Items.BLAZE_ROD, Items.CAKE,
			Items.OAK_SAPLING, Items.CHERRY_LEAVES, Items.CRIMSON_FUNGUS, Items.SCULK_CATALYST, Items.LODESTONE, Items.COMPASS};

	private TextFieldWidget name, tag;
	private String icon;
	private int color;

	public TeamStyleScreen(Screen parent) {
		super("Team look", parent, 300, 250);
		TeamStore ts = TeamStore.get();
		icon = ts.teamIcon.isEmpty() ? "minecraft:white_banner" : ts.teamIcon;
		color = ts.teamColor;
	}

	@Override
	protected void init() {
		super.init();
		TeamStore ts = TeamStore.get();
		int x = px + 12, y = py + 40, w = pw - 24;
		String keepName = name != null ? name.getText() : ts.teamName, keepTag = tag != null ? tag.getText() : ts.teamTag;
		name = new TextFieldWidget(textRenderer, x + 40, y, w - 40, 16, Text.literal("Name"));
		name.setMaxLength(32);
		name.setText(keepName);
		addDrawableChild(name);
		tag = new TextFieldWidget(textRenderer, x + 40, y + 22, 50, 16, Text.literal("Tag"));
		tag.setMaxLength(5);
		tag.setText(keepTag);
		tag.setPlaceholder(Text.literal("none"));
		addDrawableChild(tag);
		button(x + 150, y + 20, w - 150, "Colour…", () -> client.setScreen(new ColorPickerScreen(this, "Team colour", color, c -> color = c)));
		button(x, py + ph - 28, (w - 4) / 2, "Cancel", this::close);
		button(x + (w - 4) / 2 + 4, py + ph - 28, w - (w - 4) / 2 - 4, "Save", this::save);
	}

	private int gridX() { return px + 12; }
	private int gridY() { return py + 96; }
	private int cell() { return Math.max(18, Math.min(22, (pw - 24) / 12)); }

	private void save() {
		TeamStore ts = TeamStore.get();
		String n = name.getText().trim();
		if (!n.isEmpty() && !n.equals(ts.teamName)) ts.admin("rename", null, "name", n);
		JsonObject m = Wire.msg("admin");
		m.addProperty("op", "style");
		m.addProperty("icon", icon);
		m.addProperty("color", color);
		m.addProperty("tag", tag.getText().trim().replaceAll("[^\\p{L}\\p{N}]", ""));
		TeamClient.get().send(m);
		ts.notice("Team look saved");
		close();
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		int c = cell(), per = Math.max(1, (pw - 24) / c);
		for (int i = 0; i < ICONS.length; i++) {
			int ix = gridX() + (i % per) * c, iy = gridY() + (i / per) * c;
			if (click.x() >= ix && click.x() < ix + c && click.y() >= iy && click.y() < iy + c) {
				icon = Registries.ITEM.getId(ICONS[i]).toString();
				return true;
			}
		}
		return super.mouseClicked(click, doubled);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 12, y = py + 40;
		ctx.drawText(textRenderer, "Name", x, y + 4, MUT, false);
		ctx.drawText(textRenderer, "Tag", x, y + 26, MUT, false);
		ctx.fill(x + 96, y + 22, x + 144, y + 38, 0xFF000000 | color);
		ctx.drawText(textRenderer, "Icon", x, gridY() - 12, MUT, false);
		int c = cell(), per = Math.max(1, (pw - 24) / c);
		for (int i = 0; i < ICONS.length; i++) {
			int ix = gridX() + (i % per) * c, iy = gridY() + (i / per) * c;
			boolean sel = Registries.ITEM.getId(ICONS[i]).toString().equals(icon);
			boolean hov = mouseX >= ix && mouseX < ix + c && mouseY >= iy && mouseY < iy + c;
			ctx.fill(ix, iy, ix + c - 2, iy + c - 2, sel ? 0xFF000000 | color : hov ? 0x50FFFFFF : 0x30000000);
			ctx.drawItem(new ItemStack(ICONS[i]), ix + (c - 18) / 2, iy + (c - 18) / 2);
		}
		// preview: how names look
		int py0 = py + ph - 48;
		String tg = tag.getText().trim();
		ItemStack st = new ItemStack(Registries.ITEM.get(net.minecraft.util.Identifier.tryParse(icon)));
		ctx.drawItem(st, x, py0 - 4);
		ctx.drawText(textRenderer, name.getText(), x + 20, py0, 0xFF000000 | color, true);
		String p = (tg.isEmpty() ? "" : "[" + tg + "] ") + "Steve";
		ctx.drawText(textRenderer, p, x + w2() , py0, 0xFF000000 | color, true);
	}

	private int w2() { return pw / 2; }
}
