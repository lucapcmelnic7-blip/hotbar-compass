package dev.defynex.purgatory;

import dev.defynex.purgatory.gen.Terrain;
import dev.defynex.purgatory.gen.terrain.AshTerrain;
import dev.defynex.purgatory.gen.terrain.CaveTerrain;
import dev.defynex.purgatory.gen.terrain.ForestTerrain;
import dev.defynex.purgatory.gen.terrain.HollowTerrain;
import dev.defynex.purgatory.gen.terrain.LakeTerrain;
import dev.defynex.purgatory.gen.terrain.LavaTerrain;
import dev.defynex.purgatory.gen.terrain.MountainTerrain;
import dev.defynex.purgatory.gen.terrain.SkyTerrain;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.util.function.Supplier;

/** The sectors of Purgatory, in the order a run goes through them. */
public enum Sector {
	LAKE("lake", "I", "The Black Lake", "", false, LakeTerrain::new),
	MOUNTAIN("mountain", "II", "The Ridge", "", true, MountainTerrain::new),
	FOREST("forest", "III", "The Frozen Wood", "dread", false, ForestTerrain::new),
	HOLLOW("hollow", "IV", "The Hollow", "", false, HollowTerrain::new),
	CAVES("caves", "V", "The Deep Stone", "", false, CaveTerrain::new),
	ASH("ash", "VI", "The Ash", "", false, AshTerrain::new),
	SKY("sky", "VII", "The Inverted Sky", "", false, SkyTerrain::new),
	LAVA("lava", "VIII", "The Spread", "spread", false, LavaTerrain::new);

	public final String id, numeral, title, music;
	/** Cold here: the frost bar fills. */
	public final boolean cold;
	public final RegistryKey<World> key;
	private final Supplier<Terrain> make;
	private Terrain terrain;

	Sector(String id, String numeral, String title, String music, boolean cold, Supplier<Terrain> make) {
		this.id = id;
		this.numeral = numeral;
		this.title = title;
		this.music = music;
		this.cold = cold;
		this.make = make;
		this.key = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(Purgatory.MOD_ID, id));
	}

	public synchronized Terrain terrain() {
		if (terrain == null) terrain = make.get();
		return terrain;
	}

	public Sector next() {
		int i = ordinal() + 1;
		return i < values().length ? values()[i] : null;
	}

	public static Sector of(RegistryKey<World> key) {
		for (Sector s : values()) if (s.key.equals(key)) return s;
		return null;
	}

	public static Sector byId(String id) {
		for (Sector s : values()) if (s.id.equalsIgnoreCase(id)) return s;
		return null;
	}
}
