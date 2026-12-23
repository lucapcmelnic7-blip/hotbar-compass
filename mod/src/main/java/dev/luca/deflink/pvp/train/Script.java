package dev.luca.deflink.pvp.train;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** A trick with several steps, one after the other. A step that takes too long ends the whole thing. */
final class Script {
	private record Step(BooleanSupplier f, int max) {}
	private final List<Step> steps = new ArrayList<>();
	private int i, t;
	final Tech tech;
	Script(Tech t) { tech = t; }

	/** f is asked every tick until it says true; after max ticks the trick is given up. */
	Script then(int max, BooleanSupplier f) { steps.add(new Step(f, max)); return this; }
	/** f is asked every tick until it says true, but going on anyway after max ticks. */
	Script upTo(int max, BooleanSupplier f) { int[] n = {0}; steps.add(new Step(() -> f.getAsBoolean() || ++n[0] >= max, max + 1)); return this; }
	Script pause(int ticks) { if (ticks > 0) { int[] n = {ticks}; steps.add(new Step(() -> --n[0] <= 0, ticks + 1)); } return this; }

	/** True while it goes on. */
	boolean run() {
		if (i >= steps.size()) return false;
		Step s = steps.get(i);
		if (s.f.getAsBoolean()) { i++; t = 0; return i < steps.size(); }
		return ++t <= s.max;
	}
	boolean finished() { return i >= steps.size(); }
}
