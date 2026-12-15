package dev.defynex.worldsmith;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.block.Blocks;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

import java.util.ArrayList;
import java.util.List;

/**
 * CI test on a real server, in two boots. Boot 1 creates dimensions, edits them, clones one, tests a fake player.
 * Boot 2 checks everything came back after the restart, then deletes the test dimensions.
 */
final class Smoke {
	private Smoke() {}

	private static final List<String> fails = new ArrayList<>();

	private static void check(boolean ok, String what) {
		if (ok) Worldsmith.LOGGER.info("SMOKE ok   {}", what);
		else { Worldsmith.LOGGER.error("SMOKE FAIL {}", what); fails.add(what); }
	}

	static void run(MinecraftServer s, String phase) {
		try {
			if (phase.equals("1")) first(s);
			else second(s);
		} catch (Throwable t) {
			Worldsmith.LOGGER.error("SMOKE FAIL exception", t);
			fails.add("exception " + t);
		}
		Worldsmith.LOGGER.info(fails.isEmpty() ? "SMOKE ALL OK (phase " + phase + ")" : "SMOKE HAD " + fails.size() + " FAILURES (phase " + phase + "): " + fails);
		s.stop(false);
	}

	private static void first(MinecraftServer s) {
		for (String id : new String[]{"smoke_void", "smoke_flat", "smoke_water", "smoke_clone"}) if (Dims.get(id) != null) Dims.delete(id);
		check(Dims.create("smoke_void", DimSettings.Template.VOID) == null, "create void");
		check(Dims.create("smoke_flat", DimSettings.Template.FLAT) == null, "create flat");
		check(Dims.create("smoke_water", DimSettings.Template.WATER) == null, "create water");
		check(Dims.create("smoke_flat", DimSettings.Template.FLAT) != null, "duplicate name refused");
		check(Dims.create("!!!", DimSettings.Template.FLAT) != null, "bad name refused");
		check(Dims.world("smoke_void") != null && Dims.world("smoke_flat") != null, "worlds open");

		DimSettings flat = Dims.get("smoke_flat");
		ServerWorld fw = Dims.world("smoke_flat");
		Worldsmith.LOGGER.info("SMOKE info flat: bottomY={} topY={} type={} layers='{}' spawnY={}", fw.getBottomY(), fw.getTopYInclusive(),
				fw.getDimensionEntry().getKey().map(k -> k.getValue().toString()).orElse("?"), flat.layers, flat.spawnY);
		Dims.prepare("smoke_flat", flat.spawnX, flat.spawnZ, 1);
		for (int y = fw.getBottomY(); y < fw.getBottomY() + 70; y += 8)
			Worldsmith.LOGGER.info("SMOKE info flat y={} -> {}", y, fw.getBlockState(new BlockPos(0, y, 0)).getBlock());
		BlockPos below = BlockPos.ofFloored(flat.spawnX, flat.spawnY - 1, flat.spawnZ);
		check(fw.getBlockState(below).isOf(Blocks.GRASS_BLOCK), "flat layers: grass under spawn (found " + fw.getBlockState(below).getBlock() + " at y " + below.getY() + ")");
		check(fw.getBlockState(below.down(4)).isOf(Blocks.STONE), "flat layers: stone below dirt");
		check(fw.getBlockState(BlockPos.ofFloored(flat.spawnX, flat.spawnY + 1, flat.spawnZ)).isAir(), "flat: air above spawn");

		DimSettings water = Dims.get("smoke_water");
		Dims.prepare("smoke_water", water.spawnX, water.spawnZ, 0);
		check(Dims.world("smoke_water").getBlockState(BlockPos.ofFloored(water.spawnX, water.spawnY - 2, water.spawnZ)).isOf(Blocks.WATER), "water layers");

		ServerWorld vw = Dims.world("smoke_void");
		vw.getChunk(0, 0);
		vw.setBlockState(new BlockPos(0, 100, 0), Blocks.DIAMOND_BLOCK.getDefaultState());
		check(vw.getBlockState(new BlockPos(0, 64, 0)).isAir(), "void stays empty");

		DimSettings n = flat.copy();
		n.gravity = 0.5f;
		n.time = 18000;
		n.skyColor = 0x123456;
		n.mode = DimSettings.Mode.ADVENTURE;
		n.separateInventory = true;
		check(Dims.update("smoke_flat", n) == null, "update settings");
		check(Math.floorMod(fw.getTimeOfDay(), 24000L) == 18000, "fixed time applied (" + fw.getTimeOfDay() + ")");

		DimSettings bad = n.copy();
		bad.gravity = 999;
		bad.fogEnd = -5;
		bad.name = null;
		bad.sanitize();
		check(bad.gravity <= 4 && bad.fogEnd > bad.fogStart && bad.name != null, "sanitize clamps bad values");

		// fake player: rules, physics, inventory swap and back
		FakePlayer fp = FakePlayer.get(fw);
		fp.changeGameMode(GameMode.SURVIVAL);
		fp.getInventory().setStack(0, new ItemStack(Items.DIAMOND_SWORD));
		Players.refresh(fp);
		check(fp.getGameMode() == GameMode.ADVENTURE, "rules: game mode set for players (" + fp.getGameMode() + ")");
		var g = fp.getAttributeInstance(EntityAttributes.GRAVITY);
		check(g != null && Math.abs(g.getValue() - 0.04) < 0.001, "physics: gravity halved (" + (g == null ? "none" : g.getValue()) + ")");
		check(fp.getInventory().getStack(0).isEmpty(), "separate inventory: dimension inventory starts empty");
		fp.getInventory().setStack(1, new ItemStack(Items.TORCH, 5));
		DimSettings off = n.copy();
		off.separateInventory = false;
		off.gravity = 1;
		off.mode = DimSettings.Mode.KEEP;
		Dims.update("smoke_flat", off);
		Players.refresh(fp);
		check(fp.getGameMode() == GameMode.SURVIVAL, "rules undone: game mode restored (" + fp.getGameMode() + ")");
		check(fp.getInventory().getStack(0).isOf(Items.DIAMOND_SWORD), "inventory restored after leaving");
		check(g != null && Math.abs(g.getValue() - 0.08) < 0.001, "physics undone");
		check(!Players.isBuilder(fp), "a normal player is not a builder");
		s.getPlayerManager().addToOperators(new net.minecraft.server.PlayerConfigEntry(fp.getGameProfile()));
		check(Players.isBuilder(fp), "an operator is a builder");
		check(Worldsmith.builder(fp.getCommandSource()), "an operator can use /ws");
		s.getPlayerManager().removeFromOperators(new net.minecraft.server.PlayerConfigEntry(fp.getGameProfile()));
		Dims.update("smoke_flat", n);

		// stage 2 world settings
		DimSettings w2 = Dims.get("smoke_flat").copy();
		w2.borderSize = 200;
		w2.borderX = 10;
		DimSettings.Effect eff = new DimSettings.Effect();
		eff.id = "minecraft:night_vision";
		w2.effects.add(eff);
		DimSettings.ParticleLayer pl = new DimSettings.ParticleLayer();
		pl.type = "minecraft:end_rod";
		pl.pattern = DimSettings.Pattern.SWIRL;
		w2.particleLayers.add(pl);
		w2.fogType = DimSettings.FogType.HEIGHT;
		check(Dims.update("smoke_flat", w2) == null, "update stage 2 settings");
		check(Math.abs(fw.getWorldBorder().getSize() - 200) < 0.01 && Math.abs(fw.getWorldBorder().getCenterX() - 10) < 0.01, "world border applied (" + fw.getWorldBorder().getSize() + ")");
		check(Math.abs(s.getOverworld().getWorldBorder().getSize() - 200) > 1, "overworld border untouched");
		Players.refresh(fp);
		Players.effects(fp, Dims.get("smoke_flat"));
		check(fp.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.NIGHT_VISION), "always-on effect given");
		DimSettings w3 = Dims.get("smoke_flat").copy();
		w3.effects.clear();
		Dims.update("smoke_flat", w3);
		Players.effects(fp, Dims.get("smoke_flat"));
		check(!fp.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.NIGHT_VISION), "effect removed when taken out of settings");
		DimSettings old = DimSettings.fromJson("{\"id\":\"legacy\",\"particles\":\"SNOW\",\"particleDensity\":0.3}");
		check(old.particleLayers.size() == 1 && old.particleLayers.get(0).type.equals("minecraft:snowflake"), "old particle setting migrates to a layer");
		check(Dims.get("smoke_flat").particleLayers.size() == 1 && Dims.get("smoke_flat").fogType == DimSettings.FogType.HEIGHT, "layers and fog type saved");
		// ---- effect engine
		String D = "smoke_flat";
		dev.defynex.worldsmith.fx.Node trig = new dev.defynex.worldsmith.fx.Node();
		trig.kind = dev.defynex.worldsmith.fx.Kind.ZONE_ENTER; trig.channel = "go";
		trig.x = 10; trig.y = 1; trig.z = 10; trig.x2 = 12; trig.y2 = 3; trig.z2 = 12;
		dev.defynex.worldsmith.fx.Nodes.put(D, trig);
		check(trig.contains(11.5, 1.1, 11.5) && !trig.contains(13.5, 1.1, 11.5), "zone contains test");
		dev.defynex.worldsmith.fx.Node ctr = new dev.defynex.worldsmith.fx.Node();
		ctr.kind = dev.defynex.worldsmith.fx.Kind.COUNTER; ctr.channel = "go"; ctr.output = "two"; ctr.p.put("count", "2");
		dev.defynex.worldsmith.fx.Nodes.put(D, ctr);
		dev.defynex.worldsmith.fx.Node tp = new dev.defynex.worldsmith.fx.Node();
		tp.kind = dev.defynex.worldsmith.fx.Kind.TELEPORT; tp.channel = "two";
		tp.p.put("x", "100"); tp.p.put("y", "5"); tp.p.put("z", "100"); tp.p.put("fade", "false");
		dev.defynex.worldsmith.fx.Nodes.put(D, tp);
		check(trig.id != ctr.id && ctr.id != tp.id && trig.id > 0, "nodes get ids");
		fp.refreshPositionAndAngles(0.5, 1, 0.5, 0, 0);
		dev.defynex.worldsmith.fx.Nodes.tick(s);
		dev.defynex.worldsmith.fx.Nodes.signal(D, "go", fp, 0);
		check(fp.getX() < 50, "counter holds back the first signal");
		dev.defynex.worldsmith.fx.Nodes.tick(s);
		dev.defynex.worldsmith.fx.Nodes.signal(D, "go", fp, 0);
		check(Math.abs(fp.getX() - 100) < 1 && Math.abs(fp.getZ() - 100) < 1, "second signal teleports (" + fp.getBlockPos().toShortString() + ")");
		// once
		dev.defynex.worldsmith.fx.Node once = new dev.defynex.worldsmith.fx.Node();
		once.kind = dev.defynex.worldsmith.fx.Kind.ONCE; once.channel = "o"; once.output = "o2";
		dev.defynex.worldsmith.fx.Nodes.put(D, once);
		dev.defynex.worldsmith.fx.Node ctr2 = new dev.defynex.worldsmith.fx.Node();
		ctr2.kind = dev.defynex.worldsmith.fx.Kind.COUNTER; ctr2.channel = "o2"; ctr2.p.put("count", "99");
		dev.defynex.worldsmith.fx.Nodes.put(D, ctr2);
		dev.defynex.worldsmith.fx.Nodes.signal(D, "o", fp, 0);
		dev.defynex.worldsmith.fx.Nodes.signal(D, "o", fp, 0);
		check(dev.defynex.worldsmith.fx.Nodes.find(D, ctr2.id).counter == 1, "'only the first time' passes once");
		// loops are cut off safely
		dev.defynex.worldsmith.fx.Node loop = new dev.defynex.worldsmith.fx.Node();
		loop.kind = dev.defynex.worldsmith.fx.Kind.RELAY; loop.channel = "loop"; loop.output = "loop";
		dev.defynex.worldsmith.fx.Nodes.put(D, loop);
		dev.defynex.worldsmith.fx.Nodes.tick(s);
		dev.defynex.worldsmith.fx.Nodes.signal(D, "loop", fp, 0);
		check(true, "a channel that feeds itself does not hang the server");
		// hide and show blocks
		for (int x = 20; x <= 22; x++) fw.setBlockState(new BlockPos(x, 1, 20), Blocks.STONE.getDefaultState());
		fw.setBlockState(new BlockPos(21, 2, 20), Blocks.OAK_STAIRS.getDefaultState());
		dev.defynex.worldsmith.fx.Node hide = new dev.defynex.worldsmith.fx.Node();
		hide.kind = dev.defynex.worldsmith.fx.Kind.TOGGLE_BLOCKS; hide.channel = "bridge"; hide.p.put("style", "INSTANT");
		hide.x = 20; hide.y = 1; hide.z = 20; hide.x2 = 22; hide.y2 = 2; hide.z2 = 20;
		dev.defynex.worldsmith.fx.Nodes.put(D, hide);
		check(dev.defynex.worldsmith.fx.Nodes.capture(D, hide) == 4, "capture remembers 4 blocks");
		dev.defynex.worldsmith.fx.Nodes.signal(D, "bridge", fp, 0);
		dev.defynex.worldsmith.fx.Nodes.tick(s);
		check(fw.getBlockState(new BlockPos(21, 1, 20)).isAir() && fw.getBlockState(new BlockPos(21, 2, 20)).isAir(), "toggle hides the bridge");
		dev.defynex.worldsmith.fx.Nodes.signal(D, "bridge", fp, 0);
		dev.defynex.worldsmith.fx.Nodes.tick(s);
		check(fw.getBlockState(new BlockPos(21, 1, 20)).isOf(Blocks.STONE) && fw.getBlockState(new BlockPos(21, 2, 20)).isOf(Blocks.OAK_STAIRS), "toggle brings it back");
		// command
		dev.defynex.worldsmith.fx.Node cmd = new dev.defynex.worldsmith.fx.Node();
		cmd.kind = dev.defynex.worldsmith.fx.Kind.COMMAND; cmd.channel = "cmd"; cmd.x = 30; cmd.y = 1; cmd.z = 30;
		cmd.p.put("command", "/setblock {x} {y} {z} minecraft:gold_block");
		dev.defynex.worldsmith.fx.Nodes.put(D, cmd);
		dev.defynex.worldsmith.fx.Nodes.signal(D, "cmd", null, 0);
		check(fw.getBlockState(new BlockPos(30, 1, 30)).isOf(Blocks.GOLD_BLOCK), "command action runs");
		String st = dev.defynex.worldsmith.fx.Blocks2.write(Blocks.OAK_STAIRS.getDefaultState().with(net.minecraft.block.StairsBlock.FACING, net.minecraft.util.math.Direction.EAST));
		check(dev.defynex.worldsmith.fx.Blocks2.read(st).get(net.minecraft.block.StairsBlock.FACING) == net.minecraft.util.math.Direction.EAST, "block states round-trip (" + st + ")");
		// ---- build tools
		{
			var ts = dev.defynex.worldsmith.build.Tools.settings(fp.getUuid());
			ts.pattern = new java.util.ArrayList<>(java.util.List.of(new dev.defynex.worldsmith.build.ToolSettings.Entry("minecraft:stone", 1)));
			ts.mask = dev.defynex.worldsmith.build.ToolSettings.MaskMode.ANY;
			fp.refreshPositionAndAngles(205.5, 1, 195.5, 0, 0);
			dev.defynex.worldsmith.fx.Wand.select(fp, new BlockPos(200, 1, 200), new BlockPos(209, 4, 209));
			check(tool(fp, "fill") == null, "fill runs");
			check(count(fw, 200, 1, 200, 209, 4, 209, Blocks.STONE) == 400, "fill places 400 stone (" + count(fw, 200, 1, 200, 209, 4, 209, Blocks.STONE) + ")");
			check(tool(fp, "undo") == null && count(fw, 200, 1, 200, 209, 4, 209, Blocks.STONE) == 0, "undo removes it");
			check(tool(fp, "redo") == null && count(fw, 200, 1, 200, 209, 4, 209, Blocks.STONE) == 400, "redo puts it back");
			ts.pattern = new java.util.ArrayList<>(dev.defynex.worldsmith.build.ToolSettings.parsePattern("stone*1,andesite*1"));
			tool(fp, "fill");
			int nStone = count(fw, 200, 1, 200, 209, 4, 209, Blocks.STONE), nAnd = count(fw, 200, 1, 200, 209, 4, 209, Blocks.ANDESITE);
			check(nStone > 120 && nAnd > 120 && nStone + nAnd == 400, "mixed pattern (" + nStone + " stone, " + nAnd + " andesite)");
			ts.mask = dev.defynex.worldsmith.build.ToolSettings.MaskMode.ONLY;
			ts.maskBlocks = new java.util.ArrayList<>(java.util.List.of("minecraft:stone"));
			ts.pattern = new java.util.ArrayList<>(dev.defynex.worldsmith.build.ToolSettings.parsePattern("gold_block"));
			tool(fp, "replace");
			check(count(fw, 200, 1, 200, 209, 4, 209, Blocks.STONE) == 0 && count(fw, 200, 1, 200, 209, 4, 209, Blocks.ANDESITE) == nAnd
					&& count(fw, 200, 1, 200, 209, 4, 209, Blocks.GOLD_BLOCK) == nStone, "replace touches only the masked block");
			ts.mask = dev.defynex.worldsmith.build.ToolSettings.MaskMode.ANY;
			tool(fp, "clear");
			check(count(fw, 200, 1, 200, 209, 4, 209, Blocks.AIR) == 400, "clear empties the zone");
			tool(fp, "walls");
			check(count(fw, 200, 1, 200, 209, 4, 209, Blocks.GOLD_BLOCK) == 144, "walls (" + count(fw, 200, 1, 200, 209, 4, 209, Blocks.GOLD_BLOCK) + ")");
			tool(fp, "clear");
			tool(fp, "outline");
			check(count(fw, 200, 1, 200, 209, 4, 209, Blocks.GOLD_BLOCK) == 272, "outline (" + count(fw, 200, 1, 200, 209, 4, 209, Blocks.GOLD_BLOCK) + ")");
			tool(fp, "clear");
			// overlay on the grass at y 0
			dev.defynex.worldsmith.fx.Wand.select(fp, new BlockPos(200, 0, 200), new BlockPos(204, 3, 204));
			ts.pattern = new java.util.ArrayList<>(dev.defynex.worldsmith.build.ToolSettings.parsePattern("snow_block"));
			tool(fp, "overlay");
			check(count(fw, 200, 1, 200, 204, 1, 204, Blocks.SNOW_BLOCK) == 25, "overlay puts one layer on the ground");
			// shapes
			ts.shape = dev.defynex.worldsmith.build.ToolSettings.Shape.SPHERE;
			ts.radius = 4; ts.hollow = false;
			ts.pattern = new java.util.ArrayList<>(dev.defynex.worldsmith.build.ToolSettings.parsePattern("glass"));
			check(dev.defynex.worldsmith.build.Tools.placeShape(fp, ts, new BlockPos(230, 20, 230)) == null, "sphere queued");
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			int expect = 0;
			for (int x = -4; x <= 4; x++) for (int y = -4; y <= 4; y++) for (int z = -4; z <= 4; z++)
				if (dev.defynex.worldsmith.build.Tools.inShape(ts.shape, x, y, z, 4, 8, 1, false)) expect++;
			int got = count(fw, 226, 16, 226, 234, 24, 234, Blocks.GLASS);
			check(got == expect && got > 200, "sphere has the right blocks (" + got + "/" + expect + ")");
			ts.hollow = true;
			dev.defynex.worldsmith.build.Tools.placeShape(fp, ts, new BlockPos(250, 20, 250));
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			int hollow = count(fw, 246, 16, 246, 254, 24, 254, Blocks.GLASS);
			check(hollow < got && hollow > 50 && fw.getBlockState(new BlockPos(250, 20, 250)).isAir(), "hollow sphere (" + hollow + ")");
			for (var sh : dev.defynex.worldsmith.build.ToolSettings.Shape.values()) {
				ts.shape = sh; ts.hollow = false; ts.radius = 3; ts.height = 5;
				dev.defynex.worldsmith.build.Tools.placeShape(fp, ts, new BlockPos(270 + sh.ordinal() * 10, 20, 270));
			}
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			check(count(fw, 265, 15, 265, 345, 30, 275, Blocks.GLASS) > 300, "every shape places blocks");
			// copy and paste with a turn
			fw.setBlockState(new BlockPos(300, 1, 300), Blocks.STONE.getDefaultState());
			fw.setBlockState(new BlockPos(301, 1, 300), Blocks.DIRT.getDefaultState());
			dev.defynex.worldsmith.fx.Wand.select(fp, new BlockPos(300, 1, 300), new BlockPos(301, 1, 300));
			fp.refreshPositionAndAngles(300.5, 1, 298.5, 0, 0);
			check(tool(fp, "copy") == null, "copy");
			fp.refreshPositionAndAngles(320.5, 1, 298.5, 0, 0);
			ts.rotation = 90;
			check(tool(fp, "paste") == null, "paste");
			int near = count(fw, 314, 1, 292, 326, 1, 304, Blocks.STONE) + count(fw, 314, 1, 292, 326, 1, 304, Blocks.DIRT);
			boolean same = fw.getBlockState(new BlockPos(320, 1, 300)).isOf(Blocks.STONE) && fw.getBlockState(new BlockPos(321, 1, 300)).isOf(Blocks.DIRT);
			check(near == 2 && !same, "paste turned 90 degrees (" + near + " blocks)");
			check(fw.getBlockState(new BlockPos(318, 1, 298)).isOf(Blocks.STONE) && fw.getBlockState(new BlockPos(318, 1, 299)).isOf(Blocks.DIRT), "paste lands where expected");
			check(tool(fp, "undo") == null && count(fw, 314, 1, 292, 326, 1, 304, Blocks.STONE) == 0, "undo paste");
			ts.rotation = 0;
			// schematic
			check(dev.defynex.worldsmith.build.Tools.run(fp, "save_schematic", "smoke_build") == null, "save schematic");
			check(dev.defynex.worldsmith.build.Tools.schematics().contains("smoke_build"), "schematic listed");
			check(dev.defynex.worldsmith.build.Tools.run(fp, "load_schematic", "smoke_build") == null, "load schematic");
			check(dev.defynex.worldsmith.build.Tools.clipSize(fp.getUuid()).getX() == 2, "loaded schematic size");
			check(dev.defynex.worldsmith.build.Tools.run(fp, "delete_schematic", "smoke_build") == null && !dev.defynex.worldsmith.build.Tools.schematics().contains("smoke_build"), "delete schematic");
			// move and stack (facing south = +Z)
			fw.setBlockState(new BlockPos(340, 1, 340), Blocks.EMERALD_BLOCK.getDefaultState());
			dev.defynex.worldsmith.fx.Wand.select(fp, new BlockPos(340, 1, 340), new BlockPos(340, 1, 340));
			fp.refreshPositionAndAngles(340.5, 1, 336.5, 0, 0);
			ts.moveBy = 3;
			tool(fp, "move");
			check(fw.getBlockState(new BlockPos(340, 1, 343)).isOf(Blocks.EMERALD_BLOCK) && fw.getBlockState(new BlockPos(340, 1, 340)).isAir(), "move");
			var nb = dev.defynex.worldsmith.fx.Wand.box(fp);
			check(nb != null && nb.getMinZ() == 343, "selection follows the move");
			ts.stackCount = 3;
			tool(fp, "stack");
			check(count(fw, 340, 1, 343, 340, 1, 346, Blocks.EMERALD_BLOCK) == 4, "stack 3 copies");
			// sculpting: a tower gets smoothed down
			for (int y = 1; y <= 6; y++) fw.setBlockState(new BlockPos(360, y, 360), Blocks.STONE.getDefaultState());
			dev.defynex.worldsmith.fx.Wand.select(fp, new BlockPos(354, -4, 354), new BlockPos(366, 12, 366));
			tool(fp, "smooth");
			int towerTop = 0;
			for (int y = 12; y >= -4; y--) if (!fw.getBlockState(new BlockPos(360, y, 360)).isAir()) { towerTop = y; break; }
			check(towerTop < 6, "smooth lowers a spike (top now " + towerTop + ")");
			ts.brushMode = dev.defynex.worldsmith.build.ToolSettings.BrushMode.RAISE;
			ts.brushSize = 4;
			check(dev.defynex.worldsmith.build.Tools.brush(fp, new BlockPos(380, 0, 380)) == null, "raise brush");
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			check(fw.getBlockState(new BlockPos(380, 1, 380)).isOf(Blocks.GRASS_BLOCK) && fw.getBlockState(new BlockPos(380, 0, 380)).isOf(Blocks.DIRT), "raise keeps grass on top");
			ts.brushMode = dev.defynex.worldsmith.build.ToolSettings.BrushMode.LOWER;
			dev.defynex.worldsmith.build.Tools.brush(fp, new BlockPos(390, 0, 390));
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			check(fw.getBlockState(new BlockPos(390, 0, 390)).isAir() && fw.getBlockState(new BlockPos(390, -1, 390)).isOf(Blocks.GRASS_BLOCK), "lower digs and keeps grass");
			ts.brushMode = dev.defynex.worldsmith.build.ToolSettings.BrushMode.PAINT;
			ts.pattern = new java.util.ArrayList<>(dev.defynex.worldsmith.build.ToolSettings.parsePattern("moss_block"));
			dev.defynex.worldsmith.build.Tools.brush(fp, new BlockPos(400, 0, 400));
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			check(fw.getBlockState(new BlockPos(400, 0, 400)).isOf(Blocks.MOSS_BLOCK) && fw.getBlockState(new BlockPos(400, -1, 400)).isOf(Blocks.DIRT), "paint changes only the surface");
			ts.brushMode = dev.defynex.worldsmith.build.ToolSettings.BrushMode.SCATTER;
			ts.density = 100;
			ts.pattern = new java.util.ArrayList<>(dev.defynex.worldsmith.build.ToolSettings.parsePattern("poppy"));
			dev.defynex.worldsmith.build.Tools.brush(fp, new BlockPos(410, 0, 410));
			dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
			check(count(fw, 405, 1, 405, 415, 1, 415, Blocks.POPPY) > 20, "scatter plants flowers on the ground");
			check(dev.defynex.worldsmith.build.Tools.undoCount(fp.getUuid()) > 0, "history kept");
			check(dev.defynex.worldsmith.build.ToolSettings.fromJson("{\"radius\":999,\"pattern\":[]}").radius == 64, "tool settings are clamped");
			ts.brushMode = dev.defynex.worldsmith.build.ToolSettings.BrushMode.PLACE;
		}
		dev.defynex.worldsmith.fx.Nodes.saveAll();
		check(Dims.cloneDim("smoke_flat", "smoke_clone") == null, "clone");
		ServerWorld cw = Dims.world("smoke_clone");
		check(cw != null && cw.getBlockState(below).isOf(Blocks.GRASS_BLOCK), "clone has the built terrain");
		check(Dims.get("smoke_clone") != null && Dims.get("smoke_clone").skyColor == 0x123456, "clone copied settings");
		Dims.saveAll();
	}

	private static void second(MinecraftServer s) {
		check(Dims.world("smoke_void") != null && Dims.world("smoke_flat") != null && Dims.world("smoke_clone") != null, "dimensions reopened after restart");
		ServerWorld vw = Dims.world("smoke_void");
		if (vw != null) {
			vw.getChunk(0, 0);
			check(vw.getBlockState(new BlockPos(0, 100, 0)).isOf(Blocks.DIAMOND_BLOCK), "blocks saved across restart");
		}
		DimSettings f = Dims.get("smoke_flat");
		check(f != null && Math.abs(f.gravity - 0.5f) < 0.001 && f.time == 18000 && f.skyColor == 0x123456, "settings saved across restart");
		ServerWorld fw = Dims.world("smoke_flat");
		check(fw != null && Math.floorMod(fw.getTimeOfDay(), 24000L) == 18000, "fixed time after restart");
		check(fw != null && Math.abs(fw.getWorldBorder().getSize() - 200) < 0.01, "border after restart (" + (fw == null ? -1 : fw.getWorldBorder().getSize()) + ")");
		check(f != null && f.particleLayers.size() == 1 && f.particleLayers.get(0).pattern == DimSettings.Pattern.SWIRL, "particle layers after restart");
		var nodes = dev.defynex.worldsmith.fx.Nodes.list("smoke_flat");
		check(nodes.size() == 8, "effects reloaded after restart (" + nodes.size() + ")");
		check(nodes.stream().anyMatch(n -> n.kind == dev.defynex.worldsmith.fx.Kind.ONCE && n.done), "'once' remembers it already fired");
		check(dev.defynex.worldsmith.fx.Nodes.list("smoke_clone").size() == 8, "clone copied the effects");
		for (String id : new String[]{"smoke_void", "smoke_flat", "smoke_water", "smoke_clone"}) check(Dims.delete(id) == null, "delete " + id);
		check(dev.defynex.worldsmith.fx.Nodes.list("smoke_flat").isEmpty(), "effects deleted with the dimension");
		check(Dims.all().isEmpty(), "all test dimensions gone");
	}

	private static String tool(net.minecraft.server.network.ServerPlayerEntity p, String op) {
		String e = dev.defynex.worldsmith.build.Tools.run(p, op, "");
		dev.defynex.worldsmith.build.Tools.runJobs(Integer.MAX_VALUE);
		if (e != null) Worldsmith.LOGGER.info("SMOKE info tool {} said: {}", op, e);
		return e;
	}

	private static int count(ServerWorld w, int x0, int y0, int z0, int x1, int y1, int z1, net.minecraft.block.Block b) {
		int n = 0;
		for (BlockPos bp : BlockPos.iterate(x0, y0, z0, x1, y1, z1)) if (w.getBlockState(bp).isOf(b)) n++;
		return n;
	}
}
