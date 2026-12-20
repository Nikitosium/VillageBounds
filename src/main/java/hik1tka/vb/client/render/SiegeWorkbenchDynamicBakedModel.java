package hik1tka.vb.client.render;

import hik1tka.vb.block.WoodMaterial;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachedBlockView;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.render.model.json.ModelOverrideList;
import net.minecraft.client.render.model.json.ModelTransformation;
import net.minecraft.client.texture.Sprite;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.BlockRenderView;

import java.util.List;
import java.util.function.Supplier;

/**
 * Як BallistaDynamicBakedModel, але перетекстуровує ЛИШЕ квади з текстурою oak_planks
 * (база + рукоять молотка). Колода, верстак, ковадло, шерсть, залізо лишаються як є.
 */
public class SiegeWorkbenchDynamicBakedModel implements FabricBakedModel, BakedModel {

    private static final RenderMaterial DEFAULT_MATERIAL =
            RendererAccess.INSTANCE.getRenderer().materialFinder().find();

    private static final Direction[] DIRS = {
            Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST, null
    };

    private final BakedModel wrapped;

    public SiegeWorkbenchDynamicBakedModel(BakedModel wrapped) {
        this.wrapped = wrapped;
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public void emitBlockQuads(BlockRenderView blockView, BlockState state, BlockPos pos,
                               Supplier<Random> randomSupplier, RenderContext context) {
        Identifier material = WoodMaterial.DEFAULT;
        if (blockView instanceof RenderAttachedBlockView attachedView
                && attachedView.getBlockEntityRenderAttachment(pos) instanceof Identifier attached) {
            material = attached;
        }
        emitAll(state, material, randomSupplier.get(), context.getEmitter());
    }

    @Override
    public void emitItemQuads(ItemStack stack, Supplier<Random> randomSupplier, RenderContext context) {
        emitAll(null, WoodMaterial.readFromStack(stack), randomSupplier.get(), context.getEmitter());
    }

    private void emitAll(BlockState state, Identifier material, Random random, QuadEmitter emitter) {
        Sprite sprite = resolvePlankSprite(material);
        Sprite template = resolvePlankSprite(WoodMaterial.DEFAULT);
        for (Direction direction : DIRS) {
            for (BakedQuad quad : wrapped.getQuads(state, direction, random)) {
                emitter.fromVanilla(quad, DEFAULT_MATERIAL, direction);
                if (quad.getSprite() == template && sprite != template) {
                    float u0 = template.getMinU(), u1 = template.getMaxU();
                    float v0 = template.getMinV(), v1 = template.getMaxV();
                    for (int i = 0; i < 4; i++) {
                        float lu = (emitter.spriteU(i, 0) - u0) / (u1 - u0) * 16f;
                        float lv = (emitter.spriteV(i, 0) - v0) / (v1 - v0) * 16f;
                        emitter.sprite(i, 0, lu, lv);
                    }
                    emitter.spriteBake(sprite, 0);
                }
                emitter.emit();
            }
        }
    }

    private static Sprite resolvePlankSprite(Identifier materialId) {
        Block block = Registries.BLOCK.get(materialId);
        if (block == Blocks.AIR) {
            block = Registries.BLOCK.get(WoodMaterial.DEFAULT);
        }
        return MinecraftClient.getInstance().getBlockRenderManager()
                .getModel(block.getDefaultState()).getParticleSprite();
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, Random random) {
        return wrapped.getQuads(state, face, random);
    }

    @Override
    public boolean useAmbientOcclusion() {
        return wrapped.useAmbientOcclusion();
    }

    @Override
    public boolean hasDepth() {
        return wrapped.hasDepth();
    }

    @Override
    public boolean isSideLit() {
        return wrapped.isSideLit();
    }

    @Override
    public boolean isBuiltin() {
        return wrapped.isBuiltin();
    }

    @Override
    public Sprite getParticleSprite() {
        return wrapped.getParticleSprite();
    }

    @Override
    public ModelTransformation getTransformation() {
        return wrapped.getTransformation();
    }

    @Override
    public ModelOverrideList getOverrides() {
        return wrapped.getOverrides();
    }
}
