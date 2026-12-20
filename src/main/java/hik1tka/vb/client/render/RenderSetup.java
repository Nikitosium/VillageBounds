package hik1tka.vb.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/** Підготовка й завершення малювання оверлею: матриця камери та налаштування OpenGL. */
public final class RenderSetup {

    private RenderSetup() {
    }

    // =========================================================
    // RENDER START / END
    // =========================================================

    public static Matrix4f beginRender(
            WorldRenderContext context,
            MinecraftClient client
    ) {
        if (client.player == null || client.world == null) {
            return null;
        }

        SpecialBlockRenderer.updateSpecialCacheIfNeeded(client);

        MatrixStack matrices = context.matrixStack();

        if (matrices == null) {
            return null;
        }

        Vec3d cameraPos = context.camera().getPos();

        matrices.push();
        matrices.translate(
                -cameraPos.x,
                -cameraPos.y,
                -cameraPos.z
        );

        Matrix4f matrix = matrices.peek().getPositionMatrix();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();

        // Залишаємо стару поведінку відображення:
        // бар'єр видно навіть за блоками.
        RenderSystem.disableDepthTest();

        RenderSystem.setShader(GameRenderer::getPositionColorProgram);

        return matrix;
    }

    public static void endRender(WorldRenderContext context) {
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();

        MatrixStack matrices = context.matrixStack();

        if (matrices != null) {
            matrices.pop();
        }
    }
}
