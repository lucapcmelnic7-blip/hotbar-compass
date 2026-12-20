package dev.defynex.purgatory;

import dev.defynex.purgatory.gen.Exits;
import dev.defynex.purgatory.gen.Noise;

/** One note from the Author hidden in each sector: a lectern somewhere off the obvious path. */
public final class Notes {
	private Notes() {}

	/** Where this sector's note stands: {x, z}. 140 to 300 blocks from where you arrive, in a direction you can't know. */
	public static int[] pos(Sector s, long seed) {
		double a = Noise.hash(seed ^ 0x5EEDL, s.ordinal(), 77) * Math.PI * 2;
		double r = 140 + Noise.hash(seed ^ 0x5EEDL, s.ordinal(), 78) * 160;
		return new int[]{(int) Math.floor(Exits.ARRIVE_X + Math.cos(a) * r), (int) Math.floor(Exits.ARRIVE_Z + Math.sin(a) * r)};
	}

	public static final String AUTHOR = "\u2014";

	/** The pages of each note. */
	public static String[] pages(Sector s) {
		return switch (s) {
			case LAKE -> new String[]{
					"Draft seven.\n\nI have started over six times. Every time, the water is the first thing I write, because it is the easiest thing to make look deep.",
					"If you are reading this, you were not supposed to be able to read. I will fix that in the next one."};
			case MOUNTAIN -> new String[]{
					"I made the wind to keep them moving. Things that stand still in my worlds start to look at me.",
					"The rope is a kindness. I keep meaning to cut it."};
			case FOREST -> new String[]{
					"The trees in draft three had leaves. Too many people stayed.\n\nNow nothing grows here but the song."};
			case HOLLOW -> new String[]{
					"I could not decide what lives down here, so I left something that only exists when you are loud.\n\nBe quiet and it is not there.",
					"I am not sure that is true."};
			case CAVES -> new String[]{
					"Under every draft there is rock. I never bothered to finish it, so it goes on.\n\nThe miners in draft two dug for something I forgot to put there.",
					"They left their lamps. Follow the light up. I always leave one way up."};
			case ASH -> new String[]{
					"These are the ones from the earlier drafts. I keep them because erasing a person leaves a shape.\n\nDon't look at their faces. I never finished the faces."};
			case SKY -> new String[]{
					"I wrote this one upside down to see if anyone would notice.\n\nThe clouds only hold what keeps going. So do I."};
			case LAVA -> new String[]{
					"Whoever reaches the end of this one gets a page of mine.\n\nUse it well. In a month I erase it, the same way I erase everything.",
					"Eight rooms in this draft. One of them will be the last. I have not decided which."};
		};
	}
}
