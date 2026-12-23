package dev.luca.deflink.pvp.train;

import java.util.HashMap;
import java.util.Map;

/** What a bot learns about you during a match: which of its plans work on you, and your habits. Kept from round to round. */
final class Memory {
	private final Map<String, Float> worth = new HashMap<>();
	/** Your hits so far, and how many of them were crits, first strikes, or into its shield. */
	int hits, crits, blocks, seen;

	/** Something this bot likes from the start. */
	void first(String plan) { worth.merge(plan, 0.35f, (a, b) -> Math.min(1.3f, a + 0.1f)); }
	/** A plan ended: d = damage given minus damage taken. */
	void learn(String plan, float d, float speed) { worth.merge(plan, Math.max(-1.5f, Math.min(1.5f, d / 4)) * speed, (a, b) -> Math.max(-1.3f, Math.min(1.3f, a * 0.85f + b))); }
	/** How much more (or less) it should do this than it would by itself. */
	float likes(String plan) { return (float) Math.exp(worth.getOrDefault(plan, 0f)); }
	float critter() { return hits < 4 ? 0.3f : crits / (float) hits; }
	float blocker() { return seen < 40 ? 0.3f : blocks / (float) seen; }
}
