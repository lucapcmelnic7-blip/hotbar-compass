package com.terraformersmc.modmenu.api;

/** Compile-time copy of Mod Menu's interface (excluded from the jar; the real one comes from Mod Menu). */
public interface ModMenuApi {
	default ConfigScreenFactory<?> getModConfigScreenFactory() {
		return screen -> null;
	}
}
