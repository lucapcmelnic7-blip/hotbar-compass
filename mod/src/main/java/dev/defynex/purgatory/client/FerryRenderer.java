package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import dev.defynex.purgatory.entity.FerryEntity;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.util.Identifier;

public class FerryRenderer extends LivingEntityRenderer<FerryEntity, LivingEntityRenderState, FerryModel> {
	private static final Identifier TEXTURE = Identifier.of(Purgatory.MOD_ID, "textures/entity/ferry.png");

	public FerryRenderer(EntityRendererFactory.Context ctx) {
		super(ctx, new FerryModel(ctx.getPart(FerryModel.LAYER)), 0f);
	}

	@Override
	public LivingEntityRenderState createRenderState() { return new LivingEntityRenderState(); }

	@Override
	public Identifier getTexture(LivingEntityRenderState s) { return TEXTURE; }

	@Override
	protected boolean hasLabel(FerryEntity e, double distance) { return false; }
}
