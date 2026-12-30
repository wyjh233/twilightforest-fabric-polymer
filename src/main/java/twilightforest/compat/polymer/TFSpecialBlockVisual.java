package twilightforest.compat.polymer;

import com.google.gson.JsonObject;
import eu.pb4.polymer.virtualentity.api.ElementHolder;
import eu.pb4.polymer.virtualentity.api.attachment.BlockBoundAttachment;
import eu.pb4.polymer.virtualentity.api.attachment.HolderAttachment;
import eu.pb4.polymer.virtualentity.api.elements.ItemDisplayElement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Brightness;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import twilightforest.block.CritterBlock;
import twilightforest.block.TrophyBlock;
import twilightforest.block.TrophyWallBlock;
import twilightforest.block.entity.*;

/** 使用原始特殊渲染提交的矩阵和骨骼，保留安装朝向及服务端动画状态。 */
final class TFSpecialBlockVisual extends ElementHolder {
	private static final float PI = (float) Math.PI;
	private static final JsonObject BLOCKS = TFResourcePack.read("assets/twilightforest/polymer_entities/special.json").getAsJsonObject("blocks");
	private final ServerLevel world;
	private BlockPos pos;
	private final String name;
	private TFBossModels.Model model;
	private ItemDisplayElement[] displays;
	private Matrix4f[] matrices;
	private float lidOpen;
	private eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement fire;
	private BlockState state;

	static boolean supports(String name) {return BLOCKS.has(name);}
	static boolean animated(String name) {return name.equals("firefly") || name.equals("cicada") || name.equals("moonworm") || name.startsWith("ur_ghast_") || name.endsWith("_chest") || name.equals("keepsake_casket");}

	TFSpecialBlockVisual(ServerLevel world, BlockPos pos, BlockState state) {
		this.world = world; this.pos = pos.immutable(); this.state = state;
		this.name = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
		if (state.getBlock() instanceof twilightforest.block.BrazierBlock) {
			this.fire = new eu.pb4.polymer.virtualentity.api.elements.BlockDisplayElement();
			this.fire.setBrightness(new Brightness(15, 15)); this.addElement(this.fire);
		}
		this.configure(TFBossModels.get(this.sceneName()));
		this.update(null);
	}

	private String sceneName() {
		String key = this.name;
		if (this.state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) key += "#" + this.state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE).getSerializedName();
		if (this.state.getBlock() instanceof twilightforest.block.KeepsakeCasketBlock) key += "#" + this.state.getValue(twilightforest.block.KeepsakeCasketBlock.BREAKAGE);
		if (this.state.getBlock() instanceof twilightforest.block.BrazierBlock) key += "#" + this.state.getValue(twilightforest.block.BrazierBlock.LIGHT).getSerializedName();
		return BLOCKS.get(key).getAsString();
	}

	private void configure(TFBossModels.Model model) {
		if (this.displays != null) for (var display : this.displays) if (display != null) this.removeElement(display);
		this.model = model;
		this.displays = new ItemDisplayElement[this.model.bones().size()];
		this.matrices = new Matrix4f[this.displays.length];
		for (int i = 0; i < this.displays.length; i++) {
			this.matrices[i] = new Matrix4f();
			var bone = this.model.bones().get(i);
			if (bone.model() != null) {
				this.displays[i] = TFBossVisual.display(this);
				this.displays[i].setItem(TFBossVisual.stack(bone.model(), bone.color()));
				if (bone.fullBright()) this.displays[i].setBrightness(new Brightness(15, 15));
			}
		}
	}

	@Override protected void onAttachmentSet(HolderAttachment attachment, HolderAttachment oldAttachment) {
		if (attachment instanceof BlockBoundAttachment block) this.pos = block.getBlockPos();
	}

	@Override protected void onTick() {this.update();}
	@Override public void notifyUpdate(HolderAttachment.UpdateType type) {
		if (type == BlockBoundAttachment.BLOCK_STATE_UPDATE) {
			this.state = BlockBoundAttachment.get(this).getBlockState();
			this.update();
			for (var display : this.displays) if (display != null) display.tick();
			if (this.fire != null) this.fire.tick();
		}
	}

	private void update() {
		var attachment = BlockBoundAttachment.get(this);
		if (attachment != null) this.update(attachment.getChunk().getBlockEntity(this.pos, net.minecraft.world.level.chunk.LevelChunk.EntityCreationType.CHECK));
	}

	private void update(net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
		TFBossModels.Model next = TFBossModels.get(this.sceneName());
		if (this.model != next) this.configure(next);
		int openers = 0;
		if (blockEntity instanceof net.minecraft.world.level.block.entity.ChestBlockEntity) {
			openers = net.minecraft.world.level.block.entity.ChestBlockEntity.getOpenCount(this.world, this.pos);
			if (this.state.getValue(net.minecraft.world.level.block.ChestBlock.TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE)
				openers = Math.max(openers, net.minecraft.world.level.block.entity.ChestBlockEntity.getOpenCount(this.world, this.pos.relative(net.minecraft.world.level.block.ChestBlock.getConnectedDirection(this.state))));
		}
		if (blockEntity instanceof SkullChestBlockEntity chest) openers = chest.getOpenersCounter().getOpenerCount();
		this.lidOpen = Math.clamp(this.lidOpen + (openers > 0 ? .1f : -.1f), 0, 1);
		float closed = 1 - this.lidOpen;
		float lidRotation = -(1 - closed * closed * closed) * PI / 2;
		if (this.fire != null) {
			var light = this.state.getValue(twilightforest.block.BrazierBlock.LIGHT);
			this.fire.setBlockState(light.isLit() ? net.minecraft.world.level.block.Blocks.FIRE.defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
			this.fire.setTransformation(new Matrix4f().translation(-.24f, 1.1f, 0).scale(.35f, .35f * light.getFireSize(), .35f).rotateY(PI / 4));
		}
		Matrix4f base = this.base(blockEntity);
		for (int i = 0; i < this.displays.length; i++) {
			var bone = this.model.bones().get(i);
			Matrix4f matrix = this.matrices[i].set(bone.parent() < 0 ? base : this.matrices[bone.parent()]);
			if (bone.transform() != null) matrix.mul(new Matrix4f().set(bone.transform()));
			float[] position = bone.position().clone(), rotation = bone.rotation().clone(), scale = bone.scale();
			String part = bone.name().substring(bone.name().lastIndexOf('/') + 1);
			if (part.equals("lid") || part.equals("lock")) rotation[0] = lidRotation;
			if (blockEntity instanceof MoonwormBlockEntity worm && worm.yawDelay == 0) {
				int phase = switch (part) {case "head" -> 0; case "shape1" -> 1; case "shape2" -> 2; case "shape3" -> 3; default -> -1;};
				if (phase >= 0) position[1] += Math.min(0, (float) Math.sin((worm.desiredYaw - worm.currentYaw - 1) / 2f + phase));
			}
			if (blockEntity instanceof TrophyBlockEntity trophy && this.name.startsWith("ur_ghast_") && part.startsWith("tentacle_")) {
				int n = Character.digit(part.charAt(9), 10);
				float time = (trophy.getAnimationProgress(1) + n * 9) / 2;
				int depth = part.endsWith("_tip") ? 3 : part.endsWith("_2") ? 2 : part.endsWith("_extension") ? 1 : 0;
				rotation[0] = (depth == 0 ? .2f : .1f) + (float) Math.cos(time * (.3335f + depth * .111f)) * (.15f + depth * .05f);
				if (depth == 0) rotation[1] = .4f * (float) Math.sin(time * .3f);
			}
			matrix.translate(position[0] / 16, position[1] / 16, position[2] / 16).rotateZYX(rotation[2], rotation[1], rotation[0]).scale(scale[0], scale[1], scale[2]);
			if (this.displays[i] != null) {
				if (blockEntity instanceof FireflyBlockEntity firefly && bone.fullBright())
					this.displays[i].setItem(TFBossVisual.stack(bone.model(), Math.clamp((int) (firefly.glowIntensity * 255), 0, 255) << 24 | 0xFFFFFF));
				TFDisplay.transform(this.displays[i], new Matrix4f(matrix).scale(bone.geometryScale()).rotateY(PI));
			}
		}
	}

	private Matrix4f base(net.minecraft.world.level.block.entity.BlockEntity blockEntity) {
		if (this.state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) {
			Direction facing = this.state.getValue(net.minecraft.world.level.block.ChestBlock.FACING);
			return new Matrix4f().rotateY((float) Math.toRadians(-facing.toYRot())).translate(-.5f, -.5f, -.5f);
		}
		if (this.state.getBlock() instanceof twilightforest.block.SkullChestBlock) {
			return new Matrix4f().translation(0, -.5f, 0).rotate(this.state.getValue(twilightforest.block.SkullChestBlock.FACING).getRotation()).rotateX(PI / 2);
		}
		if (this.state.getBlock() instanceof TrophyWallBlock) {
			Direction facing = this.state.getValue(TrophyWallBlock.FACING);
			float offset = this.name.startsWith("alpha_yeti_") ? .275f : .25f;
			float x = -.5f + .5f - facing.getStepX() * offset, z = -.5f + .5f - facing.getStepZ() * offset;
			float y = -.25f;
			if (this.name.startsWith("ur_ghast_")) {x = z = 0; y = -.5f;}
			return new Matrix4f().translation(x, y, z).rotateY((float) Math.toRadians(-facing.getOpposite().toYRot())).scale(-1, -1, 1);
		}
		if (this.state.getBlock() instanceof TrophyBlock) {
			return new Matrix4f().translation(0, -.5f, 0).rotateY(-this.state.getValue(TrophyBlock.ROTATION) * PI / 8).scale(-1, -1, 1);
		}
		if (this.state.getBlock() instanceof twilightforest.block.BrazierBlock) return new Matrix4f().translation(-.5f, -.5f, -.5f);
		Direction facing = this.state.getValue(CritterBlock.FACING);
		float yaw = 0, randomRotation = 0;
		if (blockEntity instanceof FireflyBlockEntity bug) {yaw = bug.currentYaw; randomRotation = bug.randRot;}
		if (blockEntity instanceof CicadaBlockEntity bug) {yaw = bug.currentYaw; randomRotation = bug.randRot;}
		if (blockEntity instanceof MoonwormBlockEntity bug) {yaw = bug.currentYaw; randomRotation = bug.randRot;}
		Quaternionf original = Direction.NORTH.getRotation().rotateZ(PI).rotateY(PI);
		Quaternionf orientation = facing.getRotation().rotateZ(PI).rotateY(PI + (float) Math.toRadians(randomRotation - yaw));
		return new Matrix4f().rotate(orientation.mul(original.invert())).translate(-.5f, -.5f, -.5f);
	}
}
