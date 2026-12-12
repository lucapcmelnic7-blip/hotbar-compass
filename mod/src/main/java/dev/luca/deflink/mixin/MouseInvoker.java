package dev.luca.deflink.mixin;

import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Remote control: click, move the pointer and scroll on this game as if with its mouse. */
@Mixin(Mouse.class)
public interface MouseInvoker {
	@Invoker("onMouseButton")
	void deflink$onMouseButton(long window, MouseInput input, int action);

	@Invoker("onCursorPos")
	void deflink$onCursorPos(long window, double x, double y);

	@Invoker("onMouseScroll")
	void deflink$onMouseScroll(long window, double horizontal, double vertical);
}
