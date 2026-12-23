package dev.luca.deflink.team;

import com.google.gson.JsonObject;
import dev.luca.deflink.cosmetics.Cosmetics;
import dev.luca.deflink.hud.TeamHud;
import dev.luca.deflink.net.TeamClient;
import dev.luca.deflink.net.Wire;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.Perspective;
import net.minecraft.util.math.Vec3d;

/**
 * A photo with everybody in it: whoever starts it sees themselves from the front, teammates nearby get the same
 * countdown, all strike a pose, and the picture lands in the album.
 */
public final class GroupPhoto {
	private GroupPhoto() {}

	private static final int COUNT = 5000, NEAR = 24;
	/** The countdown ends then (0 = none), and who takes the picture. */
	private static long at, flashAt;
	private static String by = "", byName = "";
	private static boolean mine, posed;
	private static int beeped;
	private static Perspective before;
	private static final String[] POSES = {"cheer", "victory", "flex", "wave", "dab"};

	public static boolean running() { return at > 0; }

	/** Start one: everyone near me joins. */
	public static void start() {
		MinecraftClient mc = MinecraftClient.getInstance();
		TeamStore ts = TeamStore.get();
		if (mc.player == null || mc.world == null) { ts.notice("Join a world first"); return; }
		if (!TeamClient.get().isOnline()) { ts.notice("Not connected to your team"); return; }
		if (running()) return;
		mc.setScreen(null);
		JsonObject d = new JsonObject();
		d.addProperty("x", mc.player.getX());
		d.addProperty("y", mc.player.getY());
		d.addProperty("z", mc.player.getZ());
		d.addProperty("dim", mc.world.getRegistryKey().getValue().toString());
		d.addProperty("srv", StateSender.currentServer(mc));
		ts.sendEvent("gphoto", d);
		before = mc.options.getPerspective();
		mc.options.setPerspective(Perspective.THIRD_PERSON_FRONT);
		begin(ts.myUuid(), ts.myName(), true);
	}

	private static void begin(String uuid, String name, boolean me) {
		at = System.currentTimeMillis() + COUNT;
		by = uuid;
		byName = name;
		mine = me;
		posed = false;
		beeped = 99;
	}

	static void received(JsonObject m, String from, String name, boolean me) {
		MinecraftClient mc = MinecraftClient.getInstance();
		if (me || running() || mc.player == null || mc.world == null || Status.quiet()) return;
		if (!TeamHud.sameWorldAs(name, Wire.str(m, "dim", ""), Wire.str(m, "srv", ""), mc.world.getRegistryKey().getValue().toString(), StateSender.currentServer(mc))) return;
		if (mc.player.getEntityPos().distanceTo(new Vec3d(Wire.dbl(m, "x", 0), Wire.dbl(m, "y", 0), Wire.dbl(m, "z", 0))) > NEAR) return;
		begin(from, name, false);
	}

	private static void restore(MinecraftClient mc) {
		if (before != null) mc.options.setPerspective(before);
		before = null;
	}

	/** The world is gone, or the photographer opened a menu. */
	private static void cancel(MinecraftClient mc, String why) {
		at = 0;
		restore(mc);
		if (!why.isEmpty()) TeamStore.get().notice(why);
	}

	public static void tick(MinecraftClient mc) {
		if (at == 0) return;
		if (mc.player == null || mc.world == null) { cancel(mc, ""); return; }
		if (mine && mc.currentScreen != null) { cancel(mc, "Group photo stopped"); return; }
		long left = at - System.currentTimeMillis();
		int s = (int) Math.ceil(left / 1000.0);
		if (s < beeped && s > 0) {
			beeped = s;
			Warnings.playId(s <= 3 ? "minecraft:block.note_block.pling" : "minecraft:block.note_block.hat");
		}
		// whoever isn't doing an emote yet gets a pose (each a different one), except in the middle of a fight
		if (!posed && left < 800) {
			posed = true;
			if (mc.currentScreen == null && !Cosmetics.fighting() && Cosmetics.emoteOf(mc.player.getUuid()) == null)
				Cosmetics.pose(POSES[Math.floorMod(TeamStore.get().myUuid().hashCode(), POSES.length)]);
		}
		if (left > 0) return;
		at = 0;
		if (mine) Photos.group(() -> { restore(mc); flash(); });
		else flash();
	}

	private static void flash() {
		flashAt = System.currentTimeMillis();
		Warnings.playId("minecraft:item.spyglass.use");
	}

	public static void render(DrawContext ctx, TextRenderer tr, int w, int h) {
		long now = System.currentTimeMillis();
		long f = now - flashAt;
		if (f < 350) ctx.fill(0, 0, w, h, (int) (200 * (1 - f / 350f)) << 24 | 0xFFFFFF);
		if (at == 0 || now >= at) return;
		long left = at - now;
		int s = (int) Math.ceil(left / 1000.0);
		float in = 1 - (left % 1000) / 1000f, big = 5 + (1 - Math.min(1, in * 5)) * 2; // each number lands with a little bounce
		var m = ctx.getMatrices();
		m.pushMatrix();
		m.translate(w / 2f, h * 0.24f);
		m.scale(big, big);
		String n = String.valueOf(s);
		ctx.drawText(tr, n, -tr.getWidth(n) / 2, -4, s <= 3 ? 0xFFFFD24A : 0xFFFFFFFF, true);
		m.popMatrix();
		String t = mine ? "Group photo: get everyone behind you" : "Group photo! Stand with " + byName;
		int tw = tr.getWidth(t), y = (int) (h * 0.24f) + 28;
		ctx.fill(w / 2 - tw / 2 - 6, y - 4, w / 2 + tw / 2 + 6, y + 22, 0x90101014);
		ctx.drawCenteredTextWithShadow(tr, t, w / 2, y, 0xFFFFFFFF);
		ctx.drawCenteredTextWithShadow(tr, "Do an emote, or you get a pose", w / 2, y + 11, 0xFFB4B6BC);
	}
}
