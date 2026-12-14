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
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;

/** Tall hooded figure in a torn cloak, holding a pole with a soul lantern on top. 128x64 texture. */
public class FerrymanModel extends EntityModel<FerrymanRenderer.State> {
	public static final EntityModelLayer LAYER = new EntityModelLayer(Identifier.of(Purgatory.MOD_ID, "ferryman"), "main");
	private final ModelPart head, body, skirt, rightArm, leftArm;

	public FerrymanModel(ModelPart root) {
		super(root);
		head = root.getChild("head");
		body = root.getChild("body");
		skirt = root.getChild("skirt");
		rightArm = root.getChild("right_arm");
		leftArm = root.getChild("left_arm");
	}

	public static TexturedModelData getTexturedModelData() {
		ModelData data = new ModelData();
		ModelPartData root = data.getRoot();
		root.addChild("head", ModelPartBuilder.create().uv(0, 0).cuboid(-4f, -10f, -5f, 8, 10, 9), ModelTransform.origin(0, -5, 0));
		root.addChild("body", ModelPartBuilder.create().uv(36, 0).cuboid(-5f, -5f, -3f, 10, 14, 6), ModelTransform.origin(0, 0, 0));
		ModelPartData skirt = root.addChild("skirt", ModelPartBuilder.create().uv(70, 0).cuboid(-6f, 0f, -4f, 12, 13, 8), ModelTransform.origin(0, 9, 0));
		skirt.addChild("hem", ModelPartBuilder.create().uv(0, 22).cuboid(-6.5f, 10f, -4.5f, 13, 5, 9), ModelTransform.origin(0, 0, 0));
		ModelPartData right = root.addChild("right_arm", ModelPartBuilder.create().uv(46, 22).cuboid(-2f, -1f, -2f, 4, 15, 4), ModelTransform.origin(-7, -4, 0));
		right.addChild("pole", ModelPartBuilder.create().uv(112, 0).cuboid(-0.5f, -26f, -3.5f, 1, 40, 1), ModelTransform.origin(0, 0, 0));
		right.addChild("lantern", ModelPartBuilder.create().uv(82, 22).cuboid(-2f, -31f, -5f, 4, 5, 4)
				.uv(100, 22).cuboid(-1f, -33f, -4f, 2, 2, 2), ModelTransform.origin(0, 0, 0));
		root.addChild("left_arm", ModelPartBuilder.create().uv(64, 22).cuboid(-2f, -1f, -2f, 4, 15, 4), ModelTransform.origin(7, -4, 0));
		return TexturedModelData.of(data, 128, 64);
	}

	@Override
	public void setAngles(FerrymanRenderer.State s) {
		super.setAngles(s);
		float t = s.age;
		// head bowed, turning slowly to look
		head.pitch = 0.22f + MathHelper.sin(t * 0.03f) * 0.04f;
		head.yaw = s.relativeHeadYaw * ((float) Math.PI / 180f) * 0.6f;
		// the cloak sways
		skirt.pitch = MathHelper.sin(t * 0.05f) * 0.03f;
		body.pitch = 0.04f;
		if (s.rowing) {
			// long strokes with the pole
			float stroke = MathHelper.sin(t * 0.12f);
			rightArm.pitch = -0.55f + stroke * 0.45f;
			leftArm.pitch = -0.75f + stroke * 0.45f;
			rightArm.roll = 0.08f;
			leftArm.roll = -0.25f;
			body.pitch = 0.1f + stroke * 0.06f;
		} else {
			rightArm.pitch = -0.32f + MathHelper.sin(t * 0.04f) * 0.03f;
			leftArm.pitch = 0.05f;
			rightArm.roll = 0.06f;
			leftArm.roll = -0.06f;
		}
	}
}
