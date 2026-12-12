package dev.luca.deflink.mixin;

import net.minecraft.client.Keyboard;
import net.minecraft.client.input.KeyInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Remote control: press keys on this game as if typed on its keyboard. */
@Mixin(Keyboard.class)
public interface KeyboardInvoker {
	@Invoker("onKey")
	void deflink$onKey(long window, int action, KeyInput input);
}
