package dev.luca.deflink.pvp.train;

/** What hands and eyes of this level can do. 0 = first day, 4 = hardly human. */
final class Skill {
	final float v;
	/** Ticks until something seen leads to something done. */
	final int react;
	/** How many ticks behind the eyes follow a moving target. */
	final int lag;
	/** Aim: how far the hand drifts (degrees), how much of an error it corrects per tick, and the fastest turn per tick. */
	final float err, gain, turn;
	/** From how far away it dares to swing. */
	final float reach;
	/** Swings although the crosshair isn't on you (chance per tick when close). */
	final float sloppy;
	/** Longest wait between "now" and the click. */
	final int click;
	/** Chance that a trick is tried, and works, when the moment comes. */
	final float tech;
	/** Ticks between two things done with the hands (switch and click). */
	final int hands;
	/** Ticks until a used totem is replaced. */
	final int totem;

	Skill(float level) {
		v = Math.max(0, Math.min(4, level));
		react = Math.round(at(15, 11, 7, 5, 3));
		lag = Math.round(at(7, 5, 3, 2, 1));
		err = at(10, 7.5f, 5.2f, 3.4f, 1.8f);
		gain = at(0.22f, 0.32f, 0.45f, 0.62f, 0.85f);
		turn = at(14, 20, 30, 44, 70);
		reach = at(2.4f, 2.6f, 2.8f, 2.95f, 3);
		sloppy = at(0.05f, 0.04f, 0.035f, 0.03f, 0.01f);
		click = Math.round(at(7, 5, 3, 1, 0));
		tech = at(0.05f, 0.25f, 0.5f, 0.78f, 0.95f);
		hands = Math.round(at(12, 8, 5, 3, 2));
		totem = Math.round(at(42, 26, 15, 8, 4));
	}

	/** One number per level, in between for levels in between. */
	float at(float... a) {
		int i = Math.min(3, (int) v);
		return a[i] + (a[i + 1] - a[i]) * (v - i);
	}
}
