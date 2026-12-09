package dev.luca.hotbarcompass.marks;

import dev.luca.hotbarcompass.HotbarCompassClient;
import net.minecraft.util.Identifier;

import java.util.Locale;

public enum MarkStyle {
	GEM, ARROW, CROWN, HEART, STAR, TARGET, SHIELD, ALERT;

	private final Identifier texture =
			Identifier.of(HotbarCompassClient.MOD_ID, "textures/mark/" + name().toLowerCase(Locale.ROOT) + ".png");

	public Identifier texture() {
		return texture;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public String displayName() {
		String n = name().toLowerCase(Locale.ROOT);
		return Character.toUpperCase(n.charAt(0)) + n.substring(1);
	}

	public static MarkStyle byId(String id) {
		for (MarkStyle s : values()) if (s.id().equalsIgnoreCase(id)) return s;
		return null;
	}
}
