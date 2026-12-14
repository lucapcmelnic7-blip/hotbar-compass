package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.entity.FerrymanEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.util.Identifier;

public class FerrymanRenderer extends LivingEntityRenderer<FerrymanEntity, FerrymanRenderer.State, FerrymanModel> {
	private static final Identifier TEXTURE = Identifier.of(Purgatory.MOD_ID, "textures/entity/ferryman.png");

	public static class State extends LivingEntityRenderState {
		public boolean rowing;
	}

	public FerrymanRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new FerrymanModel(ctx.getPart(FerrymanModel.LAYER)), 0f);
	}

	@Override
	public State createRenderState() { return new State(); }

	@Override
	public void updateRenderState(FerrymanEntity e, State s, float tickDelta) {
		super.updateRenderState(e, s, tickDelta);
		s.rowing = e.isRowing();
	}

	@Override
	public Identifier getTexture(State s) { return TEXTURE; }

	@Override
	protected boolean hasLabel(FerrymanEntity e, double distance) { return false; }
}
