package dev.defynex.worldsmith.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.defynex.worldsmith.DimSettings;
import dev.defynex.worldsmith.fx.Kind;
import dev.defynex.worldsmith.fx.Node;
import dev.defynex.worldsmith.net.Net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/** The effect editor: every trigger, logic and action node in a dimension, and the settings of the chosen one. */
public class NodeScreen extends UiScreen {
	static final int TRIGGER = 0xFF55FF77, LOGIC = 0xFF55CCFF, ACTION = 0xFFFF9944;

	private static String dim = "";
	private static List<Node> nodes = new ArrayList<>();
	private static int selectedId = 0;
	private static boolean[] sel = null; // has selection
	private static int[] selBox = new int[6];
	private static int[] focusBlock = null;
	private static boolean offline = false;

	private Node edit;
	private int dirty = 0;
	private boolean waitingNew = false;
	private int listX, listW, listScroll = 0;
	private long deleteArmed = 0;
	private final List<TextFieldWidget> fields = new ArrayList<>();

	public NodeScreen() { super(Text.literal("Worldsmith effects")); }

	// ================================================================== data in

	public static void receive(String dimId, String json, String focusJson, boolean open) {
		List<Node> list = new ArrayList<>();
		try {
			for (JsonElement e : JsonParser.parseString(json).getAsJsonArray()) list.add(DimSettings.GSON.fromJson(e, Node.class));
		} catch (Exception ignored) {}
		list.removeIf(n -> n == null || n.kind == null);
		list.sort(Comparator.comparingInt((Node n) -> n.kind.cat.ordinal()).thenComparingInt(n -> n.id));
		MinecraftClient mc = MinecraftClient.getInstance();
		if (open) {
			try {
				JsonObject f = JsonParser.parseString(focusJson).getAsJsonObject();
				sel = f.has("sx") ? new boolean[]{true} : null;
				if (sel != null) selBox = new int[]{f.get("sx").getAsInt(), f.get("sy").getAsInt(), f.get("sz").getAsInt(), f.get("sx2").getAsInt(), f.get("sy2").getAsInt(), f.get("sz2").getAsInt()};
				focusBlock = f.has("x") ? new int[]{f.get("x").getAsInt(), f.get("y").getAsInt(), f.get("z").getAsInt()} : null;
			} catch (Exception e) { sel = null; focusBlock = null; }
			if (!dimId.equals(dim)) selectedId = 0;
			dim = dimId;
			nodes = list;
			offline = false;
			if (focusBlock != null) {
				selectedId = 0;
				for (Node n : list)
					if (n.kind.zone ? n.contains(focusBlock[0] + 0.5, focusBlock[1] + 0.5, focusBlock[2] + 0.5) : n.x == focusBlock[0] && n.y == focusBlock[1] && n.z == focusBlock[2]) { selectedId = n.id; break; }
			}
			if (mc.currentScreen instanceof NodeScreen s) { s.edit = null; s.clearAndInit(); }
			else mc.setScreen(new NodeScreen());
			return;
		}
		if (!dimId.equals(dim)) return;
		if (mc.currentScreen instanceof NodeScreen s) {
			int before = nodes.stream().mapToInt(n -> n.id).max().orElse(0);
			nodes = list;
			if (s.waitingNew) {
				int newest = list.stream().mapToInt(n -> n.id).max().orElse(0);
				if (newest > before && s.edit != null) { s.edit.id = newest; selectedId = newest; s.waitingNew = false; s.dirty = 2; }
			}
			Node mine = s.edit == null ? null : find(s.edit.id);
			if (s.edit != null && s.edit.id != 0 && mine == null) { s.edit = null; selectedId = 0; s.clearAndInit(); return; }
			if (mine != null && s.dirty == 0) {
				// keep the working copy (so typing is never interrupted) but take the fresh state
				s.edit.done = mine.done;
				s.edit.counter = mine.counter;
				s.edit.flip = mine.flip;
				s.edit.hidden = mine.hidden;
				s.edit.enabled = mine.enabled;
				s.edit.snapshot = mine.snapshot;
				s.edit.fired = mine.fired;
			}
		} else nodes = list;
	}

	/** Screenshot test: sample nodes, no server. */
	public static void preview(List<Node> fake, int select) {
		dim = "sector_one";
		nodes = new ArrayList<>(fake);
		selectedId = select;
		sel = new boolean[]{true};
		selBox = new int[]{10, 64, 10, 14, 67, 18};
		focusBlock = null;
		offline = true;
	}

	private static Node find(int id) {
		for (Node n : nodes) if (n.id == id) return n;
		return null;
	}

	@Override
	public boolean shouldPause() { return false; }

	// ================================================================== layout

	@Override
	protected void init() {
		pw = Math.min(width - 12, 640);
		ph = Math.min(height - 12, 360);
		px = (width - pw) / 2;
		py = (height - ph) / 2;
		listX = px + 8;
		listW = Math.max(120, Math.min(170, pw / 4 + 10));
		cx = listX + listW + 14;
		cw = px + pw - 10 - cx;
		cy = py + 52;
		ch = py + ph - 8 - cy;
		if (edit == null || edit.id != selectedId) {
			Node n = find(selectedId);
			edit = n == null ? null : copy(n);
			scroll = 0;
		}
		searchField = textField(picker == null ? "" : picker.query, 40, s -> { if (picker != null) { picker.query = s; picker.scroll = 0; } });
		buildRows();
	}

	private static Node copy(Node n) { return DimSettings.GSON.fromJson(DimSettings.GSON.toJson(n), Node.class); }

	private TextFieldWidget field(String value, int max, java.util.function.Consumer<String> set) {
		TextFieldWidget f = textField(value, max, s -> { set.accept(s); changed(); });
		fields.add(f);
		return f;
	}

	// ================================================================== rows

	@Override
	void rebuild() { buildRows(); }

	private void buildRows() {
		for (TextFieldWidget f : fields) remove(f);
		fields.clear();
		rows.clear();
		if (edit == null) return;
		Node n = edit;
		Kind.Cat cat = n.kind.cat;
		rows.add(new HeaderRow(cat == Kind.Cat.TRIGGER ? "When" : cat == Kind.Cat.LOGIC ? "Logic" : "Do"));
		rows.add(new PickRow("Type", () -> n.kind.title, () -> {
			List<String> opts = new ArrayList<>();
			for (Kind k : Kind.of(cat)) opts.add(k.title);
			openPicker("Choose a " + cat.name().toLowerCase(Locale.ROOT), opts, v -> {
				for (Kind k : Kind.of(cat)) if (k.title.equals(v)) {
					if (k.zone && !n.kind.zone && sel != null) useSelection();
					n.kind = k;
				}
				changed();
				rebuild();
			});
		}));
		rows.add(new FieldRow("Name (optional)", field(n.label, 40, s -> n.label = s)));

		rows.add(new HeaderRow("Signal"));
		if (cat == Kind.Cat.TRIGGER) {
			rows.add(new FieldRow("Sends to channel", field(n.channel, 32, s -> n.channel = s)));
		} else {
			rows.add(new FieldRow("Listens to channel", field(n.channel, 32, s -> n.channel = s)));
			if (cat == Kind.Cat.LOGIC) rows.add(new FieldRow("Sends to channel", field(n.output, 32, s -> n.output = s)));
		}
		rows.add(new NoteRow(channelNote(n)));

		rows.add(new HeaderRow(n.kind.zone ? "Zone" : "Block"));
		if (n.kind.zone) {
			long v = (long) (n.maxX() - n.minX() + 1) * (n.maxY() - n.minY() + 1) * (n.maxZ() - n.minZ() + 1);
			rows.add(new NoteRow(n.minX() + " " + n.minY() + " " + n.minZ() + "  to  " + n.maxX() + " " + n.maxY() + " " + n.maxZ() + "   (" + v + " blocks)"));
			if (sel != null) rows.add(new ButtonsRow(new String[]{"Use my wand selection"}, new Runnable[]{() -> { useSelection(); changed(); rebuild(); }}));
			else rows.add(new NoteRow("Hold the wand: left-click one corner, right-click the other, then reopen this to use it."));
		} else {
			rows.add(new NoteRow("At " + n.x + " " + n.y + " " + n.z));
			List<String> labels = new ArrayList<>();
			List<Runnable> acts = new ArrayList<>();
			if (focusBlock != null) { labels.add("Use clicked block"); acts.add(() -> { n.x = n.x2 = focusBlock[0]; n.y = n.y2 = focusBlock[1]; n.z = n.z2 = focusBlock[2]; changed(); rebuild(); }); }
			labels.add("Move to my feet");
			acts.add(() -> { var p = MinecraftClient.getInstance().player; if (p != null) { var b = p.getBlockPos(); n.x = n.x2 = b.getX(); n.y = n.y2 = b.getY(); n.z = n.z2 = b.getZ(); changed(); rebuild(); } });
			rows.add(new ButtonsRow(labels.toArray(new String[0]), acts.toArray(new Runnable[0])));
		}
		if (n.kind == Kind.SHOW_BLOCKS || n.kind == Kind.HIDE_BLOCKS || n.kind == Kind.TOGGLE_BLOCKS) {
			rows.add(new NoteRow(n.snapshot.isEmpty()
					? "Build what should appear or vanish inside the zone, then press Remember. Nothing happens until it has been remembered."
					: "Remembers " + n.snapshot.size() + " blocks. Press Remember again after you change the build."));
			rows.add(new ButtonsRow(new String[]{"Remember blocks now"}, new Runnable[]{() -> { flushNow(); cmd("capture"); }}));
		}

		if (!n.kind.params.isEmpty()) rows.add(new HeaderRow("Settings"));
		for (Kind.Param prm : n.kind.params) addParam(n, prm);

		rows.add(new HeaderRow("State"));
		rows.add(new NoteRow(stateText(n)));
		rows.add(new ButtonsRow(new String[]{"Reset state", n.enabled ? "Turn off" : "Turn on"},
				new Runnable[]{() -> cmd("reset"), () -> { n.enabled = !n.enabled; changed(); rebuild(); }}));
	}

	private void addParam(Node n, Kind.Param prm) {
		switch (prm.type) {
			case NUMBER -> {
				double min = prm.min(), max = prm.max(), span = max - min;
				if (span > 5000) {
					rows.add(new FieldRow(prm.label, field(trim(n.num(prm)), 12, s -> n.p.put(prm.key, s.trim()))));
				} else {
					double step = span <= 2.5 ? 0.05 : span <= 25 ? 0.1 : span <= 700 ? 1 : 50;
					if (prm == Kind.Param.TIME) step = 250;
					rows.add(new SliderRow(prm.label, min, max, step, () -> n.num(prm), v -> n.p.put(prm.key, trim(v)),
							prm == Kind.Param.TIME ? v -> clock((long) v) : NodeScreen::trim));
				}
			}
			case BOOL -> rows.add(new SwitchRow(prm.label, () -> n.bool(prm), b -> n.p.put(prm.key, b.toString())));
			case CHOICE -> rows.add(new TextChoiceRow(prm.label, prm.choices(), () -> n.get(prm), v -> n.p.put(prm.key, v)));
			case TEXT -> rows.add(new FieldRow(prm.label, field(n.get(prm), prm == Kind.Param.COMMAND ? 256 : 120, s -> n.p.put(prm.key, s))));
			case COLOR -> rows.add(new ColorRow(prm.label, () -> {
				try { return Integer.parseInt(n.get(prm).replace("#", ""), 16) & 0xFFFFFF; } catch (Exception e) { return 0x8B0000; }
			}, c -> n.p.put(prm.key, String.format(Locale.ROOT, "%06X", c))));
			case ITEM -> pick(n, prm, "Choose an item", ids(Registries.ITEM));
			case BLOCK -> pick(n, prm, "Choose a block", ids(Registries.BLOCK));
			case EFFECT -> pick(n, prm, "Choose an effect", ids(Registries.STATUS_EFFECT));
			case SOUND -> pick(n, prm, "Choose a sound", ids(Registries.SOUND_EVENT));
			case PARTICLE -> pick(n, prm, "Choose a particle", Particles.available());
			case MUSIC -> {
				List<String> opts = new ArrayList<>();
				opts.add("(silence)");
				opts.add("(back to the dimension's music)");
				opts.addAll(SoundCache.names());
				rows.add(new PickRow(prm.label, () -> {
					String v = n.get(prm);
					return v.isEmpty() ? "(silence)" : v.equals("-") ? "(dimension music)" : v;
				}, () -> openPicker("Choose music", opts, v -> {
					n.p.put(prm.key, v.equals("(silence)") ? "" : v.startsWith("(back") ? "-" : v);
					changed();
				})));
			}
		}
	}

	private void pick(Node n, Kind.Param prm, String title, List<String> opts) {
		rows.add(new PickRow(prm.label, () -> pretty(n.get(prm)), () -> openPicker(title, opts, v -> { n.p.put(prm.key, v); changed(); })));
	}

	private static List<String> ids(Registry<?> r) {
		List<String> out = new ArrayList<>();
		for (var id : r.getIds()) out.add(id.toString());
		Collections.sort(out);
		return out;
	}

	static String trim(double v) {
		if (Math.abs(v - Math.round(v)) < 1e-6) return Long.toString(Math.round(v));
		String s = String.format(Locale.ROOT, "%.2f", v);
		while (s.endsWith("0")) s = s.substring(0, s.length() - 1);
		return s;
	}

	private static String clock(long t) {
		long h = (t / 1000 + 6) % 24, m = (t % 1000) * 60 / 1000;
		return String.format(Locale.ROOT, "%02d:%02d", h, m);
	}

	private void useSelection() {
		if (sel == null || edit == null) return;
		edit.x = selBox[0]; edit.y = selBox[1]; edit.z = selBox[2];
		edit.x2 = selBox[3]; edit.y2 = selBox[4]; edit.z2 = selBox[5];
	}

	private String channelNote(Node n) {
		String ch = Node.clean(n.kind.cat == Kind.Cat.TRIGGER ? n.channel : n.kind.cat == Kind.Cat.LOGIC ? n.output : n.channel);
		if (n.kind.cat != Kind.Cat.ACTION && ch.isEmpty()) return "Give it a channel name; every logic and action listening to that channel reacts.";
		if (n.kind.cat == Kind.Cat.ACTION) {
			String in = Node.clean(n.channel);
			if (in.isEmpty()) return "Give it the channel name of a trigger. Many actions can listen to the same channel.";
			int senders = 0;
			for (Node o : nodes) if (o.id != n.id && sends(o, in)) senders++;
			return senders == 0 ? "Nothing sends to \"" + in + "\" yet." : senders + (senders == 1 ? " effect sends" : " effects send") + " to \"" + in + "\".";
		}
		int listeners = 0;
		for (Node o : nodes) if (o.id != n.id && o.kind.cat != Kind.Cat.TRIGGER && Node.clean(o.channel).equals(ch)) listeners++;
		return listeners == 0 ? "Nothing listens to \"" + ch + "\" yet." : listeners + (listeners == 1 ? " effect listens" : " effects listen") + " to \"" + ch + "\".";
	}

	private static boolean sends(Node o, String ch) {
		if (o.kind.cat == Kind.Cat.TRIGGER) return Node.clean(o.channel).equals(ch);
		if (o.kind.cat == Kind.Cat.LOGIC)
			return Node.clean(o.output).equals(ch) || Node.clean(o.p.getOrDefault("out2", "")).equals(ch) || Node.clean(o.p.getOrDefault("out3", "")).equals(ch);
		return false;
	}

	private static String stateText(Node n) {
		List<String> s = new ArrayList<>();
		if (!n.enabled) s.add("Turned off.");
		if (n.done) s.add("Already fired (only fires once).");
		if (!n.fired.isEmpty()) s.add("Fired for " + n.fired.size() + (n.fired.size() == 1 ? " player." : " players."));
		if (n.kind == Kind.COUNTER) s.add("Count " + n.counter + " / " + trim(n.num(Kind.Param.COUNT)) + ".");
		if (n.kind == Kind.TOGGLE) s.add("Next goes to " + (n.flip ? "the second output." : "the first output."));
		if (n.kind == Kind.TOGGLE_BLOCKS || n.kind == Kind.SHOW_BLOCKS || n.kind == Kind.HIDE_BLOCKS) s.add(n.hidden ? "Blocks are hidden." : "Blocks are showing.");
		return s.isEmpty() ? "Fresh. Reset puts one-time effects and counters back to the start." : String.join(" ", s);
	}

	/** A selector over a list of strings (the CHOICE settings). */
	class TextChoiceRow extends Row {
		final String text;
		final String[] values;
		final java.util.function.Supplier<String> get;
		final java.util.function.Consumer<String> set;

		TextChoiceRow(String text, String[] values, java.util.function.Supplier<String> get, java.util.function.Consumer<String> set) {
			this.text = text; this.values = values; this.get = get; this.set = set;
		}

		@Override
		void draw(DrawContext ctx, int mx, int my) {
			label(ctx, text);
			selector(ctx, ctrlX(), y + 1, Math.min(ctrlW(), 200), pretty(get.get().toLowerCase(Locale.ROOT)), mx, my);
		}

		@Override
		boolean click(double mx, double my) {
			int x = ctrlX(), w = Math.min(ctrlW(), 200);
			if (mx < x || mx >= x + w) return false;
			int i = Arrays.asList(values).indexOf(get.get());
			int dir = mx < x + w / 2.0 ? values.length - 1 : 1;
			set.accept(values[(Math.max(0, i) + dir) % values.length]);
			changed();
			rebuild();
			return true;
		}
	}

	// ================================================================== actions

	private void add(Kind.Cat cat) {
		flush();
		Node n = new Node();
		n.kind = switch (cat) {
			case TRIGGER -> focusBlock != null ? Kind.CLICK : sel != null ? Kind.ZONE_ENTER : Kind.TIMER;
			case LOGIC -> Kind.DELAY;
			case ACTION -> Kind.MESSAGE;
		};
		var p = MinecraftClient.getInstance().player;
		if (focusBlock != null) { n.x = n.x2 = focusBlock[0]; n.y = n.y2 = focusBlock[1]; n.z = n.z2 = focusBlock[2]; }
		else if (p != null) { var b = p.getBlockPos(); n.x = n.x2 = b.getX(); n.y = n.y2 = b.getY(); n.z = n.z2 = b.getZ(); }
		edit = n;
		if (n.kind.zone) useSelection();
		// suggest a channel: the one the last trigger sends to
		if (cat != Kind.Cat.TRIGGER) {
			for (int i = nodes.size() - 1; i >= 0; i--) {
				Node o = nodes.get(i);
				if (o.kind.cat == Kind.Cat.TRIGGER && !o.channel.isEmpty()) { n.channel = o.channel; break; }
			}
		} else n.channel = "signal_" + (nodes.size() + 1);
		selectedId = 0;
		waitingNew = true;
		scroll = 0;
		if (offline) { n.id = nodes.stream().mapToInt(o -> o.id).max().orElse(0) + 1; nodes.add(copy(n)); selectedId = n.id; waitingNew = false; }
		else send(new Net.NodeSave(dim, DimSettings.GSON.toJson(n)));
		clearAndInit();
	}

	private void cmd(String c) {
		if (edit == null || edit.id == 0) return;
		send(new Net.NodeCmd(dim, edit.id, c));
	}

	// ================================================================== input

	@Override
	public boolean mouseClicked(Click click, boolean doubled) {
		double mx = click.x(), my = click.y();
		if (click.button() != 0) return super.mouseClicked(click, doubled);
		if (picker != null) { pickerClick(mx, my); return true; }
		if (super.mouseClicked(click, doubled)) return true;
		// node list
		int n = listVisible();
		for (int i = 0; i < n && i + listScroll < nodes.size(); i++) {
			int y = py + 30 + i * 24;
			if (mx >= listX && mx < listX + listW && my >= y && my < y + 22) {
				flush();
				selectedId = nodes.get(i + listScroll).id;
				edit = null;
				clearAndInit();
				return true;
			}
		}
		// add buttons
		int by = py + ph - 26, bw = (listW - 4) / 3;
		if (my >= by && my < by + 18) {
			if (mx >= listX && mx < listX + bw) { add(Kind.Cat.TRIGGER); return true; }
			if (mx >= listX + bw + 2 && mx < listX + 2 * bw + 2) { add(Kind.Cat.LOGIC); return true; }
			if (mx >= listX + 2 * bw + 4 && mx < listX + listW) { add(Kind.Cat.ACTION); return true; }
		}
		// header buttons
		if (edit != null && edit.id != 0 && my >= py + 10 && my < py + 26) {
			int bx = px + pw - 10;
			if (mx >= bx - 56 && mx < bx) {
				if (System.currentTimeMillis() - deleteArmed < 4000) {
					send(new Net.NodeCmd(dim, edit.id, "delete"));
					nodes.removeIf(o -> o.id == edit.id);
					dirty = 0;
					edit = null;
					selectedId = 0;
					deleteArmed = 0;
					clearAndInit();
				} else deleteArmed = System.currentTimeMillis();
				return true;
			}
			if (mx >= bx - 116 && mx < bx - 60) { flushNow(); cmd("fire"); return true; }
		}
		return clickRows(mx, my);
	}

	@Override
	public boolean mouseDragged(Click click, double dx, double dy) {
		if (dragRow != null && dragRow.drag(click.x(), click.y())) return true;
		return super.mouseDragged(click, dx, dy);
	}

	@Override
	public boolean mouseReleased(Click click) {
		if (dragRow != null) { dragRow.release(); dragRow = null; }
		return super.mouseReleased(click);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double h, double v) {
		if (picker != null) {
			picker.scroll = MathHelper.clamp(picker.scroll - (int) Math.signum(v) * 3, 0, Math.max(0, picker.filtered().size() - 10));
			return true;
		}
		if (mx < cx) {
			listScroll = MathHelper.clamp(listScroll - (int) Math.signum(v), 0, Math.max(0, nodes.size() - listVisible()));
			return true;
		}
		scroll = MathHelper.clamp(scroll - (int) (v * 18), 0, Math.max(0, contentHeight - ch));
		return true;
	}

	@Override
	public boolean keyPressed(KeyInput key) {
		if (key.key() == GLFW.GLFW_KEY_ESCAPE) {
			if (picker != null) { picker = null; return true; }
			close();
			return true;
		}
		if (picker != null && (key.key() == GLFW.GLFW_KEY_ENTER || key.key() == GLFW.GLFW_KEY_KP_ENTER)) {
			List<String> f = picker.filtered();
			if (!f.isEmpty()) { var d = picker.done; picker = null; d.accept(f.get(0)); }
			return true;
		}
		return super.keyPressed(key);
	}

	private int listVisible() { return Math.max(1, (ph - 30 - 34) / 24); }

	// ================================================================== sending

	@Override
	void changed() { if (edit != null) dirty = 5; }

	@Override
	public void tick() { if (dirty > 0 && --dirty == 0) flushNow(); }

	private void flush() { if (dirty > 0) { dirty = 0; flushNow(); } }

	private void flushNow() {
		dirty = 0;
		if (edit == null) return;
		Node old = find(edit.id);
		if (old != null) nodes.set(nodes.indexOf(old), copy(edit));
		if (edit.id == 0 && waitingNew) return; // the server hasn't given it a number yet
		send(new Net.NodeSave(dim, DimSettings.GSON.toJson(edit)));
	}

	private void send(net.minecraft.network.packet.CustomPayload p) {
		if (offline || client == null || client.getNetworkHandler() == null) return;
		if (ClientPlayNetworking.canSend(p.getId())) ClientPlayNetworking.send(p);
	}

	@Override
	public void close() {
		flush();
		if (client != null) client.setScreen(null);
	}

	// ================================================================== drawing

	@Override
	public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
		ctx.fill(0, 0, width, height, 0xA0000000);
	}

	static int color(Node n) {
		if (!n.enabled) return 0xFF6A6A70;
		return n.kind.cat == Kind.Cat.TRIGGER ? TRIGGER : n.kind.cat == Kind.Cat.LOGIC ? LOGIC : ACTION;
	}

	private static final ItemStack ICON = new ItemStack(Items.BREEZE_ROD);

	@Override
	public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
		renderBackground(ctx, mouseX, mouseY, delta);
		boolean modal = picker != null;
		int mx = modal ? -1 : mouseX, my = modal ? -1 : mouseY;
		ctx.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, 0xFF000000);
		ctx.fill(px, py, px + pw, py + ph, BG);
		ctx.fill(px, py, listX + listW + 6, py + ph, SIDE);
		ctx.fill(listX + listW + 6, py, listX + listW + 7, py + ph, LINE);
		ctx.drawItem(ICON, listX, py + 6);
		ctx.drawText(textRenderer, "EFFECTS", listX + 20, py + 11, ACC, false);
		String cnt = nodes.size() + "";
		ctx.drawText(textRenderer, cnt, listX + listW - textRenderer.getWidth(cnt) - 2, py + 11, DIM, false);
		// node list
		if (nodes.isEmpty()) {
			int yy = py + 36;
			for (var l : textRenderer.wrapLines(Text.literal("No effects here yet. Start with a trigger: something a player does. Then add actions that listen to its channel."), listW - 8)) {
				ctx.drawText(textRenderer, l, listX + 4, yy, MUT, false);
				yy += 10;
			}
		}
		int vis = listVisible();
		for (int i = 0; i < vis && i + listScroll < nodes.size(); i++) {
			Node n = nodes.get(i + listScroll);
			int y = py + 30 + i * 24;
			boolean on = edit != null && n.id == edit.id, hov = mx >= listX && mx < listX + listW && my >= y && my < y + 22;
			ctx.fill(listX, y, listX + listW, y + 22, on ? 0xFF2A2420 : hov ? CARD : SIDE);
			if (on) ctx.fill(listX, y, listX + 2, y + 22, ACC);
			int c = color(n);
			ctx.fill(listX + 7, y + 7, listX + 13, y + 13, c);
			Node shown = on ? edit : n;
			String title = shown.label.isBlank() ? shown.kind.title : shown.label;
			ctx.drawText(textRenderer, textRenderer.trimToWidth(title, listW - 24), listX + 19, y + 3, n.enabled ? (on ? TXT : 0xFFCFD1D6) : DIM, false);
			String sub = flow(shown);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(sub, listW - 24), listX + 19, y + 13, DIM, false);
		}
		if (nodes.size() > vis) {
			int total = nodes.size(), h = vis * 24, barH = Math.max(12, h * vis / total), barY = py + 30 + (h - barH) * listScroll / Math.max(1, total - vis);
			ctx.fill(listX + listW + 2, barY, listX + listW + 4, barY + barH, 0xFF4A4A52);
		}
		int by = py + ph - 26, bw = (listW - 4) / 3;
		addButton(ctx, listX, by, bw, "Trigger", TRIGGER, mx, my);
		addButton(ctx, listX + bw + 2, by, bw, "Logic", LOGIC, mx, my);
		addButton(ctx, listX + 2 * bw + 4, by, listW - 2 * bw - 4, "Action", ACTION, mx, my);
		ctx.drawText(textRenderer, "+ add", listX + 2, by - 11, DIM, false);

		if (edit == null) {
			int yy = py + ph / 2 - 30;
			String[] lines = {
					"Hold the Worldsmith Wand (/ws wand):",
					"left-click and right-click blocks to select a zone,",
					"sneak + right-click a block to put effects on it,",
					"right-click the air to open this screen.",
					"",
					"Triggers send a signal down a channel. Logic and actions",
					"that listen to the same channel react to it."};
			for (String l : lines) {
				ctx.drawCenteredTextWithShadow(textRenderer, l, cx + cw / 2, yy, l.startsWith("Hold") ? TXT : MUT);
				yy += 11;
			}
		} else {
			int c = color(edit);
			ctx.fill(cx, py + 13, cx + 8, py + 21, c);
			var m = ctx.getMatrices();
			m.pushMatrix();
			m.translate(cx + 14, py + 10);
			m.scale(1.4f, 1.4f);
			String title = edit.label.isBlank() ? edit.kind.title : edit.label;
			ctx.drawText(textRenderer, textRenderer.trimToWidth(title, (int) ((cw - 150) / 1.4f)), 0, 0, TXT, false);
			m.popMatrix();
			String kindLine = (edit.kind.cat == Kind.Cat.TRIGGER ? "Trigger" : edit.kind.cat == Kind.Cat.LOGIC ? "Logic" : "Action")
					+ (edit.label.isBlank() ? "" : "  ·  " + edit.kind.title) + (edit.id == 0 ? "  ·  saving..." : "  ·  #" + edit.id);
			ctx.drawText(textRenderer, textRenderer.trimToWidth(kindLine, cw - 130), cx + 14, py + 27, DIM, false);
			int bx = px + pw - 10;
			boolean armed = System.currentTimeMillis() - deleteArmed < 4000;
			flatButton(ctx, bx - 56, py + 10, 56, 16, armed ? "Sure?" : "Delete", edit.id != 0, mx, my, armed);
			flatButton(ctx, bx - 116, py + 10, 56, 16, "Test", edit.id != 0, mx, my, false);
			ctx.fill(cx, py + 40, cx + cw, py + 41, LINE);
			drawRows(ctx, mx, my);
			for (TextFieldWidget f : fields) f.visible = !modal && f.getY() >= cy && f.getY() + f.getHeight() <= cy + ch;
		}
		searchField.visible = picker != null;
		super.render(ctx, mouseX, mouseY, delta);
		if (picker != null) drawPicker(ctx, mouseX, mouseY);
	}

	private static String flow(Node n) {
		String in = Node.clean(n.channel), out = Node.clean(n.output);
		return switch (n.kind.cat) {
			case TRIGGER -> in.isEmpty() ? "no channel" : "→ " + in;
			case LOGIC -> (in.isEmpty() ? "?" : in) + " → " + (out.isEmpty() ? "?" : out);
			case ACTION -> in.isEmpty() ? "no channel" : "← " + in;
		};
	}

	private void addButton(DrawContext ctx, int x, int y, int w, String label, int color, int mx, int my) {
		boolean hov = mx >= x && mx < x + w && my >= y && my < y + 18;
		ctx.fill(x, y, x + w, y + 18, hov ? 0xFF33333A : 0xFF2A2A30);
		ctx.fill(x, y + 16, x + w, y + 18, hov ? color : (color & 0x00FFFFFF) | 0x80000000);
		String t = textRenderer.trimToWidth(label, w - 4);
		ctx.drawText(textRenderer, t, x + (w - textRenderer.getWidth(t)) / 2, y + 5, hov ? TXT : 0xFFCFD1D6, false);
	}
}
