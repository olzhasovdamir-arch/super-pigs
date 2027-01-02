package ru.superpigs.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.phys.AABB;
import ru.superpigs.Helmet;

/**
 * Настоящий шлем на голове свиньи: та же форма и те же текстуры, что у брони игрока.
 * Голова свиньи и человека одного размера (8x8x8), поэтому шлем садится без растяжения.
 */
final class HelmetLayer extends RenderLayer<LivingEntityRenderState, EntityModel<LivingEntityRenderState>> {
    private final HelmetModel model = new HelmetModel(createRoot());

    HelmetLayer(RenderLayerParent<LivingEntityRenderState, EntityModel<LivingEntityRenderState>> parent) {
        super(parent);
    }

    private static final class HelmetModel extends EntityModel<LivingEntityRenderState> {
        HelmetModel(ModelPart root) {
            super(root);
        }
    }

    /** Куб в координатах головы свиньи: она выступает вперёд от точки поворота. */
    private static ModelPart createRoot() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.0F, -4.0F, -8.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(1.05F))
                .texOffs(32, 0).addBox(-4.0F, -4.0F, -8.0F, 8.0F, 8.0F, 8.0F, new CubeDeformation(1.5F)),
                PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32).bakeRoot();
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light,
                       LivingEntityRenderState state, float yRot, float xRot) {
        Pig pig = pigFor(state);
        if (pig == null || pig.isBaby()) return;
        ItemStack stack = pig.getItemBySlot(EquipmentSlot.HEAD);
        Helmet helmet = Helmet.of(stack);
        if (helmet == null) return;

        // Повторяем позу головы, чтобы шлем поворачивался вместе с ней.
        getParentModel().setupAnim(state);
        poseStack.pushPose();
        ModelPart body = getParentModel().root();
        body.translateAndRotate(poseStack);
        body.getChild("head").translateAndRotate(poseStack);

        int color = -1;
        if (helmet == Helmet.LEATHER) {
            DyedItemColor dyed = stack.get(DataComponents.DYED_COLOR);
            color = 0xFF000000 | (dyed == null ? 0xA06540 : dyed.rgb());
        }
        renderColoredCutoutModel(model, texture(helmet.texture), poseStack, collector, light, state, color, 1);
        if (helmet == Helmet.LEATHER) {
            renderColoredCutoutModel(model, texture("leather_overlay"), poseStack, collector, light, state, -1, 2);
        }
        poseStack.popPose();
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("minecraft", "textures/entity/equipment/humanoid/" + name + ".png");
    }

    /** Слой получает только «снимок» для отрисовки, поэтому ищем свинью, стоящую в этой точке. */
    private static Pig pigFor(LivingEntityRenderState state) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return null;
        float partial = state.ageInTicks - (float) Math.floor(state.ageInTicks);
        AABB area = new AABB(state.x - 2, state.y - 2, state.z - 2, state.x + 2, state.y + 2, state.z + 2);
        Pig best = null;
        double bestDistance = 1.0;
        for (Pig pig : client.level.getEntitiesOfClass(Pig.class, area, candidate -> true)) {
            double distance = pig.getPosition(partial).distanceToSqr(state.x, state.y, state.z);
            if (distance < bestDistance) {
                best = pig;
                bestDistance = distance;
            }
        }
        return best;
    }
}
