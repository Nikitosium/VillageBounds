package hik1tka.vb.client.render;

import hik1tka.vb.registry.ModBlocks;
import hik1tka.vb.siege.workbench.SiegeWorkbenchBlock;
import hik1tka.vb.siege.workbench.SiegeWorkbenchPartBlock;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * Напівпрозора "голограма" облогового верстака, коли він у руці. Малює справжні стани блоків
 * (контролер + 8 частин), які будуть поставлені, та контури їхніх хітбоксів.
 * Зелена - можна поставити, червона - не можна.
 */
public final class SiegeGhostRenderer {

    private SiegeGhostRenderer() {
    }

    public static void register() {
        WorldRenderEvents.AFTER_ENTITIES.register(SiegeGhostRenderer::render);
    }

    private static SiegeWorkbenchBlock heldBlock(ItemStack stack) {
        return stack.getItem() instanceof BlockItem bi && bi.getBlock() instanceof SiegeWorkbenchBlock b ? b : null;
    }

    private static void render(WorldRenderContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) {
            return;
        }
        SiegeWorkbenchBlock block = heldBlock(mc.player.getMainHandStack());
        if (block == null) {
            block = heldBlock(mc.player.getOffHandStack());
        }
        if (block == null) {
            return;
        }
        if (!(mc.crosshairTarget instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }

        BlockPos target = hit.getBlockPos();
        if (!mc.world.getBlockState(target).isReplaceable()) {
            target = target.offset(hit.getSide());
        }
        Direction facing = mc.player.getHorizontalFacing().getOpposite();
        boolean valid = SiegeWorkbenchBlock.canPlaceAt(mc.world, target, facing);

        float r = valid ? 0.6f : 1.0f;
        float g = valid ? 1.0f : 0.35f;
        float b = valid ? 0.7f : 0.35f;

        Vec3d cam = ctx.camera().getPos();
        MatrixStack matrices = ctx.matrixStack();
        VertexConsumerProvider.Immediate immediate = mc.getBufferBuilders().getEntityVertexConsumers();
        RenderLayer layer = RenderLayer.getEntityTranslucent(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE);
        VertexConsumer ghost = new AlphaConsumer(immediate.getBuffer(layer), 0.55f);
        RenderLayer lineLayer = RenderLayer.getLines();
        VertexConsumer lines = immediate.getBuffer(lineLayer);

        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos p = SiegeWorkbenchBlock.cell(target, facing, dx, dz);
                BlockState st = (dx == 0 && dz == 0)
                        ? block.getDefaultState().with(SiegeWorkbenchBlock.FACING, facing)
                        : ModBlocks.SIEGE_WORKBENCH_PART.getDefaultState()
                                .with(SiegeWorkbenchPartBlock.FACING, facing)
                                .with(SiegeWorkbenchPartBlock.PART, SiegeWorkbenchPartBlock.indexOf(dx, dz));

                // модель цієї клітинки
                matrices.push();
                matrices.translate(p.getX() - cam.x, p.getY() - cam.y, p.getZ() - cam.z);
                mc.getBlockRenderManager().getModelRenderer().render(
                        matrices.peek(), ghost, st, mc.getBlockRenderManager().getModel(st), r, g, b,
                        LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV);
                matrices.pop();

                // контур реального хітбокса клітинки
                Box shape = st.getOutlineShape(mc.world, p).getBoundingBox().offset(p.getX(), p.getY(), p.getZ());
                matrices.push();
                matrices.translate(-cam.x, -cam.y, -cam.z);
                WorldRenderer.drawBox(matrices, lines, shape, r, g, b, 1.0f);
                matrices.pop();
            }
        }
        immediate.draw(layer);
        immediate.draw(lineLayer);
    }

    /** Обгортка, що множить альфу кожної вершини. */
    private record AlphaConsumer(VertexConsumer delegate, float alpha) implements VertexConsumer {
        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            delegate.vertex(x, y, z);
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            delegate.color(red, green, blue, (int) (alpha * this.alpha));
            return this;
        }

        @Override
        public VertexConsumer texture(float u, float v) {
            delegate.texture(u, v);
            return this;
        }

        @Override
        public VertexConsumer overlay(int u, int v) {
            delegate.overlay(u, v);
            return this;
        }

        @Override
        public VertexConsumer light(int u, int v) {
            delegate.light(u, v);
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            delegate.normal(x, y, z);
            return this;
        }

        @Override
        public void next() {
            delegate.next();
        }

        @Override
        public void fixedColor(int red, int green, int blue, int alpha) {
            delegate.fixedColor(red, green, blue, alpha);
        }

        @Override
        public void unfixColor() {
            delegate.unfixColor();
        }
    }
}
