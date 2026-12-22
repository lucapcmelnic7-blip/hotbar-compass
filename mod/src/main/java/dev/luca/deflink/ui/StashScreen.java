package dev.luca.deflink.ui;

import dev.luca.deflink.hud.Project;
import dev.luca.deflink.team.StateSender;
import dev.luca.deflink.team.TeamStore;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Team stash: search every chest your teammates looked into. */
public class StashScreen extends PanelScreen {
	private TextFieldWidget search;
	private int scroll;
	private static final int ROW = 22;

	private record Hit(TeamStore.Stash st, int count, String item) {}

	public StashScreen(Screen parent) {
		super("Team stash", parent, 400, 260);
	}

	@Override
	protected void init() {
		super.init();
		search = new TextFieldWidget(textRenderer, px + 10, py + 36, pw - 20, 18, Text.literal("Search"));
		search.setPlaceholder(Text.literal("What are you looking for? (diamond, totem, pearl...)"));
		search.setChangedListener(s -> scroll = 0);
		addDrawableChild(search);
		setInitialFocus(search);
		button(px + pw - 90, py + ph - 26, 80, "Done", this::close);
	}

	private List<Hit> hits() {
		String q = search == null ? "" : search.getText().trim().toLowerCase(Locale.ROOT);
		List<Hit> out = new ArrayList<>();
		for (TeamStore.Stash st : TeamStore.get().stash.values()) {
			if (q.isEmpty()) {
				int total = 0;
				for (int c : st.items.values()) total += c;
				out.add(new Hit(st, total, st.items.isEmpty() ? null : st.items.keySet().iterator().next()));
				continue;
			}
			for (Map.Entry<String, Integer> e : st.items.entrySet()) {
				Item it = item(e.getKey());
				String name = new ItemStack(it).getName().getString().toLowerCase(Locale.ROOT);
				if (name.contains(q) || e.getKey().contains(q)) out.add(new Hit(st, e.getValue(), e.getKey()));
			}
		}
		Vec3d me = client.player == null ? Vec3d.ZERO : client.player.getEntityPos();
		if (q.isEmpty()) out.sort((a, b) -> Long.compare(b.st.time, a.st.time));
		else out.sort((a, b) -> b.count != a.count ? Integer.compare(b.count, a.count)
				: Double.compare(me.squaredDistanceTo(a.st.x, a.st.y, a.st.z), me.squaredDistanceTo(b.st.x, b.st.y, b.st.z)));
		return out;
	}

	private static Item item(String id) {
		Identifier i = Identifier.tryParse(id);
		return i == null || !Registries.ITEM.containsId(i) ? Items.BARRIER : Registries.ITEM.get(i);
	}

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		super.render(ctx, mouseX, mouseY, delta);
		int x = px + 10, w = pw - 20, y0 = py + 60, rows = (ph - 60 - 32) / ROW;
		ctx.fill(x - 1, y0 - 1, x + w + 1, y0 + rows * ROW + 1, 0xFF0E0E10);
		List<Hit> l = hits();
		String mySrv = client.world == null ? "" : StateSender.currentServer(client);
		String myDim = client.world == null ? "" : client.world.getRegistryKey().getValue().toString();
		boolean searching = !search.getText().isBlank();
		for (int i = 0; i < rows && scroll + i < l.size(); i++) {
			Hit hh = l.get(scroll + i);
			TeamStore.Stash st = hh.st;
			int y = y0 + i * ROW;
			if (i % 2 == 1) ctx.fill(x, y, x + w, y + ROW, 0xFF16161A);
			if (hh.item != null) ctx.drawItem(new ItemStack(item(hh.item)), x + 3, y + 3);
			String title = searching ? hh.count + " × " + new ItemStack(item(hh.item)).getName().getString() : st.block + "  ·  " + st.items.size() + " kinds, " + hh.count + " items";
			ctx.drawText(textRenderer, textRenderer.trimToWidth(title, w - 120), x + 24, y + 3, TXT, false);
			ctx.drawText(textRenderer, st.x + " " + st.y + " " + st.z + "  ·  " + st.block + "  ·  " + st.by, x + 24, y + 12, DIM, false);
			boolean here = (st.server.isEmpty() || dev.luca.deflink.hud.TeamHud.sameServer(st.server, mySrv)) && st.dim.equals(myDim);
			String right;
			if (here && client.player != null) {
				Vec3d me = client.player.getEntityPos();
				Vec3d p = new Vec3d(st.x + 0.5, st.y + 0.5, st.z + 0.5);
				right = Math.round(p.distanceTo(me)) + "m " + Project.dir8(Project.bearing(me, p));
			} else right = st.server.isEmpty() ? "other world" : st.server;
			ctx.drawText(textRenderer, right, x + w - 6 - textRenderer.getWidth(right), y + 7, here ? ACC : MUT, false);
		}
		if (l.isEmpty()) ctx.drawCenteredTextWithShadow(textRenderer, searching ? "Not found in any known chest" : "Open some chests: they show up here for the whole team",
				px + pw / 2, y0 + 30, MUT);
		ctx.drawText(textRenderer, TeamStore.get().stash.size() + " chests known  ·  ender chests are never shared", x, py + ph - 20, DIM, false);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		int rows = (ph - 60 - 32) / ROW;
		scroll = Math.max(0, Math.min(Math.max(0, hits().size() - rows), scroll - (int) Math.signum(v)));
		return true;
	}
}
