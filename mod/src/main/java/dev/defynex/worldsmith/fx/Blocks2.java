package dev.defynex.worldsmith.fx;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;

import java.util.Map;
import java.util.Optional;

/** Block states to and from text, e.g. "minecraft:oak_stairs[facing=east,half=top]". */
public final class Blocks2 {
	private Blocks2() {}

	public static String write(BlockState s) {
		StringBuilder sb = new StringBuilder(Registries.BLOCK.getId(s.getBlock()).toString());
		if (!s.getEntries().isEmpty()) {
			sb.append('[');
			boolean first = true;
			for (Map.Entry<Property<?>, Comparable<?>> e : s.getEntries().entrySet()) {
				if (!first) sb.append(',');
				first = false;
				sb.append(e.getKey().getName()).append('=').append(name(e.getKey(), e.getValue()));
			}
			sb.append(']');
		}
		return sb.toString();
	}

	@SuppressWarnings("unchecked")
	private static <T extends Comparable<T>> String name(Property<T> p, Comparable<?> v) {
		return p.name((T) v);
	}

	public static BlockState read(String text) {
		if (text == null || text.isBlank()) return Blocks.AIR.getDefaultState();
		String id = text, props = "";
		int b = text.indexOf('[');
		if (b > 0 && text.endsWith("]")) { id = text.substring(0, b); props = text.substring(b + 1, text.length() - 1); }
		Identifier ident = Identifier.tryParse(id.trim());
		if (ident == null || !Registries.BLOCK.containsId(ident)) return Blocks.AIR.getDefaultState();
		Block block = Registries.BLOCK.get(ident);
		BlockState s = block.getDefaultState();
		if (!props.isEmpty()) for (String kv : props.split(",")) {
			int eq = kv.indexOf('=');
			if (eq <= 0) continue;
			Property<?> p = block.getStateManager().getProperty(kv.substring(0, eq).trim());
			if (p != null) s = with(s, p, kv.substring(eq + 1).trim());
		}
		return s;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState s, Property<T> p, String v) {
		Optional<T> val = p.parse(v);
		return val.map(t -> s.with(p, t)).orElse(s);
	}
}
