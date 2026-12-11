package dev.luca.deflink.ui;

import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemGroups;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/** Pick any item, like the creative inventory: tabs, search, scroll. Then choose how many. */
public class ItemPickerScreen extends PanelScreen {
	private static final String[] QUICK = {"minecraft:totem_of_undying", "minecraft:ender_pearl", "minecraft:golden_apple",
			"minecraft:enchanted_golden_apple", "minecraft:end_crystal", "minecraft:obsidian", "minecraft:respawn_anchor",
			"minecraft:glowstone", "minecraft:tnt_minecart", "minecraft:rail", "minecraft:experience_bottle", "minecraft:arrow",
			"minecraft:cobweb", "minecraft:wind_charge", "minecraft:cooked_beef", "minecraft:diamond", "minecraft:netherite_ingot"};

	private static int tabIndex = 0;
	private static int count = 1;
	private final BiConsumer<Item, Integer> done;
	private final List<String> tabNames = new ArrayList<>();
	private final List<List<ItemStack>> tabItems = new ArrayList<>();
	private List<ItemStack> shown = List.of();
	private TextFieldWidget search;
	private int scroll = 0;
	private Item chosen;
	private int gx, gy, cols, rows;
	private static final int CELL = 18;

	public ItemPickerScreen(Screen parent, BiConsumer<Item, Integer> done) {
		super("Ask for items", parent, 420, 260);
		this.done = done;
		buildTabs();
	}

	private void buildTabs() {
		List<ItemStack> quick = new ArrayList<>();
		for (String id : QUICK) {
			Item it = Registries.ITEM.get(net.minecraft.util.Identifier.of(id));
			if (it != Items.AIR) quick.add(new ItemStack(it));
		}
		tabNames.add("Common");
		tabItems.add(quick);
		// the real creative tabs, when the game can give them to us
		try {
			var mc = net.minecraft.client.MinecraftClient.getInstance();
			if (mc.player != null && mc.world != null) {
				ItemGroups.updateDisplayContext(mc.player.networkHandler.getEnabledFeatures(), false, mc.world.getRegistryManager());
				for (ItemGroup g : ItemGroups.getGroupsToDisplay()) {
					if (g.getType() != ItemGroup.Type.CATEGORY) continue;
					LinkedHashSet<Item> seen = new LinkedHashSet<>();
					List<ItemStack> list = new ArrayList<>();
					for (ItemStack st : g.getDisplayStacks()) if (seen.add(st.getItem())) list.add(new ItemStack(st.getItem()));
					if (list.isEmpty()) continue;
					tabNames.add(g.getDisplayName().getString());
					tabItems.add(list);
				}
			}
		} catch (Throwable ignored) {
		}
		List<ItemStack> all = new ArrayList<>();
		for (Item it : Registries.ITEM) if (it != Items.AIR) all.add(new ItemStack(it));
		tabNames.add("All");
		tabItems.add(all);
		if (tabIndex >= tabNames.size()) tabIndex = 0;
	}

	@Override
	protected void init() {
		super.init();
		int x = px + 10, w = pw - 20;
		search = new TextFieldWidget(textRenderer, x, py + 36, 140, 18, Text.literal("Search"));
		search.setPlaceholder(Text.literal("Search items..."));
		search.setChangedListener(s -> { scroll = 0; filter(); });
		addDrawableChild(search);
		setInitialFocus(search);
		// tabs as a row of small buttons (scrolls if many)
		int tx = x + 146;
		for (int i = 0; i < tabNames.size(); i++) {
			int idx = i;
			String name = tabNames.get(i);
			int bw = Math.min(70, textRenderer.getWidth(name) + 10);
			if (tx + bw > px + pw - 10) break;
			var b = addDrawableChild(net.minecraft.client.gui.widget.ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(name, bw - 6)), bb -> {
				tabIndex = idx; scroll = 0; search.setText(""); filter(); clearAndInit();
			}).dimensions(tx, py + 35, bw, 20).build());
			b.active = i != tabIndex;
			tx += bw + 2;
		}
		gx = x;
		gy = py + 60;
		cols = w / CELL;
		rows = (ph - 60 - 34) / CELL;
		int by = py + ph - 26;
		button(x, by, 20, "-", () -> count = Math.max(1, count - 1));
		button(x + 62, by, 20, "+", () -> count = Math.min(64, count + 1));
		button(x + 86, by, 30, "x16", () -> count = 16);
		button(x + 118, by, 30, "x64", () -> count = 64);
		button(px + pw - 170, by, 76, "Cancel", this::close);
		button(px + pw - 90, by, 80, "Ask team", () -> {
			if (chosen == null) return;
			done.accept(chosen, count);
			close();
		});
		filter();
	}

	private void filter() {
		String q = search == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
		List<ItemStack> src = q.isEmpty() ? tabItems.get(tabIndex) : tabItems.get(tabItems.size() - 1);
		if (q.isEmpty()) { shown = src; return; }
		List<ItemStack> out = new ArrayList<>();
		for (ItemStack st : src) {
			if (st.getName().getString().toLowerCase(Locale.ROOT).contains(q) || Registries.ITEM.getId(st.getItem()).getPath().contains(q)) out.add(st);
		}
		shown = out;
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		ctx.fill(gx - 1, gy - 1, gx + cols * CELL + 1, gy + rows * CELL + 1, 0xFF0E0E10);
		int start = scroll * cols;
		ItemStack hovered = null;
		for (int i = 0; i < rows * cols && start + i < shown.size(); i++) {
			ItemStack st = shown.get(start + i);
			int x = gx + (i % cols) * CELL, y = gy + (i / cols) * CELL;
			boolean h = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
			ctx.fill(x, y, x + CELL - 1, y + CELL - 1, st.getItem() == chosen ? 0xFF6A4632 : h ? 0xFF34343A : 0xFF232328);
			ctx.drawItem(st, x + 1, y + 1);
			if (h) hovered = st;
		}
		int total = (shown.size() + cols - 1) / Math.max(1, cols);
		if (total > rows) {
			int bh = Math.max(10, rows * CELL * rows / total);
			int by = gy + (rows * CELL - bh) * scroll / Math.max(1, total - rows);
			ctx.fill(gx + cols * CELL + 2, by, gx + cols * CELL + 4, by + bh, 0xFF5A5A60);
		}
		int x = px + 10, by = py + ph - 26;
		ctx.drawCenteredTextWithShadow(textRenderer, String.valueOf(count), x + 41, by + 6, TXT);
		if (chosen != null) {
			ctx.drawItem(new ItemStack(chosen), px + 160, by + 2);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(new ItemStack(chosen).getName().getString(), 70), px + 178, by + 6, ACC, false);
		}
		if (shown.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, "Nothing found", px + pw / 2, gy + 30, MUT);
		if (hovered != null) ctx.drawTooltip(textRenderer, hovered.getName(), mouseX, mouseY);
	}

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		if (super.mouseClicked(click, doubled)) return true;
		int start = scroll * cols;
		int cx = (int) ((click.x() - gx) / CELL), cy = (int) ((click.y() - gy) / CELL);
		if (click.x() >= gx && cx < cols && click.y() >= gy && cy < rows) {
			int i = start + cy * cols + cx;
			if (i < shown.size()) {
				chosen = shown.get(i).getItem();
				if (doubled) { done.accept(chosen, count); close(); }
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
		int total = (shown.size() + cols - 1) / Math.max(1, cols);
		scroll = Math.max(0, Math.min(Math.max(0, total - rows), scroll - (int) Math.signum(v)));
		return true;
	}
}
