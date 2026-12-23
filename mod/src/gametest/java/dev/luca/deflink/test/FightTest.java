package dev.luca.deflink.test;

import com.mojang.authlib.GameProfile;
import dev.luca.deflink.pvp.Enemies;
import dev.luca.deflink.pvp.Fight;
import dev.luca.deflink.pvp.Fights;
import dev.luca.deflink.team.ChestFinder;
import dev.luca.deflink.team.Ruler;
import dev.luca.deflink.team.TeamStore;
import dev.luca.deflink.ui.FightsView;
import dev.luca.deflink.ui.StashScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.damage.DamageType;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityAnimationS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityDamageS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;
import java.util.UUID;

/** A whole fight with real packets from the server, then the recap, player notes, chest search and the ruler. */
public class FightTest implements FabricClientGameTest {
	private static final int RIVAL = 90001, KYRO = 90002;
	private TestSingleplayerContext sp;
	private int me;

	private static void say(String what, boolean ok) {
		dev.luca.deflink.DeflinkClient.LOGGER.info("FIGHT {} {}", ok ? "passed" : "FAILED", what);
		if (!ok) throw new AssertionError(what);
	}

	private void hurt(int who, int by, RegistryKey<DamageType> type) {
		sp.getServer().runOnServer(s -> {
			var t = s.getRegistryManager().getOrThrow(RegistryKeys.DAMAGE_TYPE).getOrThrow(type);
			for (ServerPlayerEntity p : s.getPlayerManager().getPlayerList()) p.networkHandler.sendPacket(new EntityDamageS2CPacket(who, t, by, by, Optional.empty()));
		});
	}

	private void health(ClientGameTestContext c, int who, float hp) {
		if (who == me) sp.getServer().runOnServer(s -> s.getPlayerManager().getPlayerList().get(0).setHealth(hp));
		else c.runOnClient(mc -> ((OtherClientPlayerEntity) mc.world.getEntityById(who)).setHealth(hp));
	}

	private static OtherClientPlayerEntity add(net.minecraft.client.MinecraftClient mc, int id, String name, double x, double z, Item helm, Item weapon) {
		OtherClientPlayerEntity o = new OtherClientPlayerEntity(mc.world, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
		o.setId(id);
		o.refreshPositionAndAngles(x, 201, z, 180, 0);
		o.setHealth(20);
		o.equipStack(EquipmentSlot.HEAD, new ItemStack(helm));
		o.equipStack(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
		o.equipStack(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
		o.equipStack(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
		o.equipStack(EquipmentSlot.MAINHAND, new ItemStack(weapon));
		o.equipStack(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
		mc.world.addEntity(o);
		return o;
	}

	@Override
	public void runTest(ClientGameTestContext c) {
		if (System.getenv("DEFLINK_ONLY") != null && !"fight".equals(System.getenv("DEFLINK_ONLY"))) return;
		TestSpeed.set(c);
		try (TestSingleplayerContext ctx = c.worldBuilder().create()) {
			sp = ctx;
			for (String q : new String[]{"time set 6000", "gamerule minecraft:immediate_respawn true", "gamerule minecraft:natural_health_regeneration false", "fill -30 200 -30 30 200 30 grass_block", "fill 6 200 4 14 200 12 water", "fill -14 200 -12 -8 203 -6 stone_bricks",
					"fill -30 200 14 30 200 17 dirt_path", "fill 10 201 -14 13 205 -11 oak_leaves", "tp @p 0.5 201 0.5 0 10", "item replace entity @p weapon.mainhand with minecraft:diamond_sword", "item replace entity @p armor.chest with minecraft:diamond_chestplate[minecraft:damage=300]",
					"item replace entity @p armor.head with minecraft:netherite_helmet", "item replace entity @p armor.legs with minecraft:diamond_leggings", "item replace entity @p armor.feet with minecraft:netherite_boots", "give @p minecraft:totem_of_undying", "give @p minecraft:golden_apple 7", "give @p minecraft:ender_pearl 9"}) sp.getServer().runCommand(q);
			c.waitTicks(30);
			me = c.computeOnClient(mc -> mc.player.getId());
			int before = c.computeOnClient(mc -> Fights.LIST.size());
			c.runOnClient(mc -> { add(mc, RIVAL, "Rival", 0.5, 3.4, Items.NETHERITE_HELMET, Items.NETHERITE_SWORD); add(mc, KYRO, "Kyro", 8, 9, Items.DIAMOND_HELMET, Items.BOW); });
			c.waitTicks(5);
			// one stray punch isn't a fight
			float rival = 20, mine = 20;
			for (int i = 0; i < 26; i++) {
				int k = i;
				double a = i * 0.42;
				c.runOnClient(mc -> {
					Entity r = mc.world.getEntityById(RIVAL), q = mc.world.getEntityById(KYRO);
					r.setPosition(0.5 + Math.sin(a) * 2.9, 201, 0.5 + Math.cos(a) * 2.9);
					q.setPosition(8 - k * 0.3, 201, 9 - k * 0.15);
				});
				c.waitTicks(3);
				if (i % 5 != 3) {
					c.runOnClient(mc -> { mc.interactionManager.attackEntity(mc.player, mc.world.getEntityById(RIVAL)); });
					hurt(RIVAL, me, DamageTypes.PLAYER_ATTACK);
					if (i % 3 == 0) { c.waitTicks(1); c.runOnClient(mc -> mc.getNetworkHandler().onEntityAnimation(new EntityAnimationS2CPacket(mc.world.getEntityById(RIVAL), EntityAnimationS2CPacket.CRIT))); }
					c.waitTicks(2);
					rival -= 3;
					if (rival <= 0) {
						sp.getServer().runOnServer(s -> {});
						c.runOnClient(mc -> { ((OtherClientPlayerEntity) mc.world.getEntityById(RIVAL)).setHealth(1); mc.getNetworkHandler().onEntityStatus(new EntityStatusS2CPacket(mc.world.getEntityById(RIVAL), (byte) 35)); });
						c.waitTicks(8);
						rival = 14;
					}
					health(c, RIVAL, rival);
				}
				if (i % 2 == 1) {
					hurt(me, i % 4 == 1 ? RIVAL : KYRO, i % 4 == 1 ? DamageTypes.PLAYER_ATTACK : DamageTypes.ARROW);
					c.waitTicks(1);
					mine -= 2.5f;
					if (mine < 3) { // a real totem pop, from the server
						sp.getServer().runOnServer(s -> { var p = s.getPlayerManager().getPlayerList().get(0); p.setHealth(1); p.networkHandler.sendPacket(new EntityStatusS2CPacket(p, (byte) 35)); });
						c.waitTicks(8);
						mine = 16;
					}
					health(c, me, mine);
				}
				c.waitTicks(3);
			}
			c.runOnClient(mc -> say("it's being recorded", Fights.recording()));
			sp.getServer().runCommand("setblock 1 201 3 obsidian");
			sp.getServer().runCommand("summon end_crystal 1.5 202 3.5 {ShowBottom:0b}");
			c.waitTicks(20);
			sp.getServer().runCommand("setblock 2 201 3 obsidian");
			c.waitTicks(4);
			// a crystal ends it
			hurt(me, RIVAL, DamageTypes.PLAYER_EXPLOSION);
			c.waitTicks(1);
			sp.getServer().runCommand("kill @p");
			for (int i = 0; i < 100 && c.computeOnClient(mc -> Fights.recording()); i++) c.waitTicks(1);
			c.waitTicks(10);
			c.runOnClient(mc -> {
				say("the fight is kept", Fights.LIST.size() == before + 1);
				Fight f = Fights.get(Fights.lastId);
				dev.luca.deflink.DeflinkClient.LOGGER.info("FIGHT {} causes {} combo {} {} pops {} {} crits {} self {}", f, f.causes(-1, 0).stream().map(e -> e.getKey() + "=" + e.getValue()[0]).toList(), f.combo(0), f.combo(1), f.count('p', 0), f.count('p', 1), f.crits(0), f.self);
				say("lost to Rival and Kyro", f.result == Fight.LOST && f.who.size() == 3 && f.who.get(f.mainEnemy()).name.equals("Rival"));
				say("21 hits landed: " + f.hits(0, 1), f.hits(0, 1) == 21);
				say("damage adds up: " + f.damage(0, 1), f.damage(0, 1) > 55 && f.damage(0, 1) < 75);
				say("totems", f.count('p', 0) >= 1 && f.count('p', 1) >= 2);
				say("crits seen: " + f.crits(0), f.crits(0) >= 6);
				say("weapon known", f.causes(0, 1).get(0).getKey().equals("minecraft:diamond_sword"));
				say("arrows known", f.causes(2, 0).get(0).getKey().equals("minecraft:arrow"));
				say("timing known", f.self("charge") > 0);
				say("ground drawn", f.map != null && f.mapN >= 24);
				for (var q : f.insights()) dev.luca.deflink.DeflinkClient.LOGGER.info("FIGHT insight {}", q);
				Fight g = Fight.load(f.save());
				say("saved and read again (" + f.save().length + " bytes)", g != null && g.toString().equals(f.toString()) && g.frames.size() == f.frames.size() && java.util.Arrays.equals(g.frames.get(g.frames.size() - 1), f.frames.get(f.frames.size() - 1)) && java.util.Arrays.equals(g.map, f.map));
				JsonNotes();
				FightsView.openLast();
			});
			c.waitTicks(20);
			c.takeScreenshot("fight_detail");
			c.runOnClient(mc -> FightsView.test(0, Fights.lastId, "", 0.62f, 0));
			c.waitTicks(20);
			c.takeScreenshot("fight_replay");
			c.runOnClient(mc -> FightsView.test(0, Fights.lastId, "", 0.9f, 2000));
			c.waitTicks(20);
			c.takeScreenshot("fight_detail_down");
			c.runOnClient(mc -> FightsView.test(0, "", "", 0, 0));
			c.waitTicks(15);
			c.takeScreenshot("fight_list");
			c.runOnClient(mc -> FightsView.test(2, "", "", 0, 0));
			c.waitTicks(15);
			c.takeScreenshot("fight_notes");
			c.runOnClient(mc -> FightsView.test(2, "", "Rival", 0, 0));
			c.waitTicks(15);
			c.takeScreenshot("fight_player");
			c.getInput().resizeWindow(1600, 900);
			c.runOnClient(mc -> { mc.options.getGuiScale().setValue(2); mc.onResolutionChanged(); FightsView.test(0, Fights.lastId, "", 0.62f, 0); });
			c.waitTicks(20);
			c.takeScreenshot("fight_big");
			c.runOnClient(mc -> FightsView.test(0, Fights.lastId, "", 0.35f, 900));
			c.waitTicks(20);
			c.takeScreenshot("fight_big_down");
			c.runOnClient(mc -> { // older fights, so the progress page has something to show
				var base = Fights.LIST.get(0);
				for (int i = 1; i < 26; i++) {
					var o = base.deepCopy();
					o.addProperty("id", String.format("%016x", i)); o.addProperty("start", System.currentTimeMillis() - i * 2L * 86_400_000); o.remove("hl");
					o.addProperty("res", i % 3 == 0 ? 2 : i % 7 == 0 ? 0 : 1); o.addProperty("melee", 20 + i % 5); o.addProperty("miss", 10 + i); o.addProperty("crits", Math.max(2, 12 - i / 2)); o.addProperty("charge", 95 - i); o.addProperty("combo", 7 - i / 6); o.addProperty("taken", 20 + i * 2);
					Fights.LIST.add(o);
				}
			});
			for (int pg : new int[]{3, 5, 4, 6}) { c.runOnClient(mc -> FightsView.test(pg, "", "", 0, 0)); c.waitTicks(10); c.takeScreenshot("pvp_page" + pg); }
			for (Object[] v : new Object[][]{{"AROUND", -1, 0.3f}, {"ABOVE", -1, 0.6f}, {"EYES", 0, 0.45f}, {"EYES", 1, 0.62f}, {"AROUND", 1, 0.97f}}) {
				c.runOnClient(mc -> { Fight f = Fights.get(Fights.lastId); var r = new dev.luca.deflink.ui.ReplayScreen(null, f, 0); r.test((String) v[0], (Integer) v[1], (Float) v[2] * f.len); mc.setScreen(r); });
				c.waitTicks(25);
				c.takeScreenshot("replay3d_" + v[0] + v[1]);
			}
			c.runOnClient(mc -> { mc.setScreen(null); say("3D scene kept", Fights.get(Fights.lastId).scene != null && Fights.get(Fights.lastId).scene.palette.size() > 5 && !Fights.get(Fights.lastId).scene.changes.isEmpty()); });
			c.getInput().resizeWindow(854, 480);
			for (int pg : new int[]{3, 5, 4, 6}) { c.runOnClient(mc -> FightsView.test(pg, "", "", 0, 0)); c.waitTicks(10); c.takeScreenshot("pvp_small" + pg); }
			c.runOnClient(mc -> { mc.options.getGuiScale().setValue(0); mc.onResolutionChanged(); mc.setScreen(null); });
			// chests: open two real ones, search, light up
			for (String q : new String[]{"tp @p 0.5 201 0.5 0 40", "setblock 0 201 2 chest", "setblock 4 201 6 barrel", "item replace block 0 201 2 container.3 with minecraft:diamond 40", "item replace block 0 201 2 container.5 with minecraft:oak_log 64", "item replace block 4 201 6 container.0 with minecraft:diamond 12"}) sp.getServer().runCommand(q);
			c.waitTicks(10);
			c.runOnClient(mc -> { mc.world.removeEntity(RIVAL, Entity.RemovalReason.DISCARDED); mc.world.removeEntity(KYRO, Entity.RemovalReason.DISCARDED); });
			for (int[] b : new int[][]{{0, 201, 2}, {4, 201, 6}}) {
				sp.getServer().runCommand("tp @p " + (b[0] + 0.5) + " 201 " + (b[2] - 1.5) + " 0 45");
				c.waitTicks(8);
				c.runOnClient(mc -> mc.interactionManager.interactBlock(mc.player, net.minecraft.util.Hand.MAIN_HAND, (net.minecraft.util.hit.BlockHitResult) mc.crosshairTarget));
				c.waitTicks(20);
				c.runOnClient(mc -> mc.player.closeHandledScreen());
				c.waitTicks(5);
			}
			sp.getServer().runCommand("tp @p 1.5 201 -4.5 -12 12");
			c.waitTicks(8);
			c.runOnClient(mc -> {
				var h = ChestFinder.search("diam", false);
				say("52 diamonds in 2 chests, without a team", h.size() == 1 && (Integer) h.get(0)[1] == 52 && (Integer) h.get(0)[2] == 2);
				mc.setScreen(new StashScreen(null));
			});
			c.waitTicks(10);
			c.takeScreenshot("chest_search");
			c.runOnClient(mc -> { ChestFinder.light("minecraft:diamond", ChestFinder.with("minecraft:diamond")); mc.setScreen(null); });
			c.waitTicks(10);
			c.takeScreenshot("chest_lit");
			c.runOnClient(mc -> {
				ChestFinder.off();
				TeamStore.get().toasts.clear();
				Ruler.preview(TeamStore.get().myUuid(), "me", new BlockPos(-6, 201, 4), new BlockPos(-2, 203, 10), 0);
				Ruler.preview("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "Mira", new BlockPos(8, 201, 8), new BlockPos(12, 201, 8), 2);
				Ruler.preview("cccccccccccccccccccccccccccccccc", "Bo", new BlockPos(0, 201, 12), new BlockPos(4, 205, 14), 1);
			});
			sp.getServer().runCommand("tp @p 1.5 206 -7.5 0 25");
			c.waitTicks(15);
			c.takeScreenshot("ruler");
		}
	}

	private static void JsonNotes() {
		var o = Enemies.open("Rival", Fights.get(Fights.lastId).who.get(1).uuid);
		o.addProperty("lvl", 4);
		if (!Enemies.tag(o, "Sword")) Enemies.flip(o, "Sword");
		if (!Enemies.tag(o, "Runs away")) Enemies.flip(o, "Runs away");
		Enemies.note(o, "Always pearls into the river when he is low. Block the water first.");
		Enemies.place(o, "Base");
		var k = Enemies.open("Kyro", "");
		k.addProperty("lvl", 2);
		Enemies.note(k, "Only has a bow");
	}
}
