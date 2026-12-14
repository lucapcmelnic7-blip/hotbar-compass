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
		for (String id : new String[]{"smoke_void", "smoke_flat", "smoke_water", "smoke_clone"}) check(Dims.delete(id) == null, "delete " + id);
		check(Dims.all().isEmpty(), "all test dimensions gone");
	}
}
