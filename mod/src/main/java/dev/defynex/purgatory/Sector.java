package dev.defynex.purgatory;

import dev.defynex.purgatory.gen.Noise;
import dev.defynex.purgatory.gen.RidgeGen;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

/** The sectors of Purgatory, in the order a run goes through them. */
public enum Sector {
	STILL_WATER("still_water", "I", "Still Water", "", 1000, 2000),
	RIDGE("ridge", "II", "The Ridge", "", 1000, 2000),
	HOLLOW_WOOD("hollow_wood", "III", "The Hollow Wood", "dread", 1000, 2000),
	SPREAD("spread", "X", "The Spread", "spread", 200, 300);

	public final String id, numeral, title, music;
	public final int minDist, maxDist;
	public final RegistryKey<World> key;

	Sector(String id, String numeral, String title, String music, int minDist, int maxDist) {
		this.id = id;
		this.numeral = numeral;
		this.title = title;
		this.music = music;
		this.minDist = minDist;
		this.maxDist = maxDist;
		this.key = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(Purgatory.MOD_ID, id));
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

	/** Where this sector's exit is for a given world seed: {x, z}. Fixed, far, random direction. */
	public double[] exit(long seed) {
		long s = seed ^ (0x51ED2701L * (ordinal() + 1));
		double dist = minDist + Noise.hash(s, 1) * (maxDist - minDist);
		if (this == RIDGE) return new double[]{dist, RidgeGen.centerZ(seed, dist)};
		double ang = Noise.hash(s, 2) * Math.PI * 2;
		return new double[]{Math.cos(ang) * dist, Math.sin(ang) * dist};
	}
}
