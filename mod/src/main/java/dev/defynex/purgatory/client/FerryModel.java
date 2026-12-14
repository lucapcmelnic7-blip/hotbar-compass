package dev.defynex.purgatory.client;

import dev.defynex.purgatory.Purgatory;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/** A long, narrow black ferry with a hanging soul lantern at the bow. 128x128 texture. */
public class FerryModel extends EntityModel<LivingEntityRenderState> {
	public static final EntityModelLayer LAYER = new EntityModelLayer(Identifier.of(Purgatory.MOD_ID, "ferry"), "main");
	private final ModelPart lantern;

	public FerryModel(ModelPart root) {
		super(root);
		lantern = root.getChild("lantern");
	}

	public static TexturedModelData getTexturedModelData() {
		ModelData data = new ModelData();
		ModelPartData root = data.getRoot();
		root.addChild("hull", ModelPartBuilder.create()
				.uv(0, 0).cuboid(-8f, 22f, -24f, 16, 2, 48)
				.uv(0, 50).cuboid(-8f, 16f, -24f, 1, 6, 48)
				.uv(0, 50).cuboid(7f, 16f, -24f, 1, 6, 48)
				.uv(98, 50).cuboid(-7f, 16f, -24f, 14, 6, 1)
				.uv(98, 50).cuboid(-7f, 16f, 23f, 14, 6, 1)
				.uv(98, 58).cuboid(-6f, 18f, -6f, 12, 1, 3)
				.uv(98, 58).cuboid(-6f, 18f, 10f, 12, 1, 3)
				.uv(100, 64).cuboid(-1f, 2f, -26f, 2, 14, 2)
				.uv(110, 64).cuboid(-0.5f, 2f, -30f, 1, 1, 4), ModelTransform.origin(0, 0, 0));
		root.addChild("lantern", ModelPartBuilder.create().uv(100, 82).cuboid(-2f, 0f, -2f, 4, 5, 4), ModelTransform.origin(0, 3, -29));
		return TexturedModelData.of(data, 128, 128);
	}

	@Override
	public void setAngles(LivingEntityRenderState s) {
		super.setAngles(s);
		// the lantern swings on its hook
		lantern.pitch = MathHelper.sin(s.age * 0.07f) * 0.12f;
		lantern.roll = MathHelper.sin(s.age * 0.05f + 1f) * 0.1f;
	}
}
