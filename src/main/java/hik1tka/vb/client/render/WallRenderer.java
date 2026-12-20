package hik1tka.vb.client.render;

import net.minecraft.client.render.*;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;

import java.util.*;

/** Спільні примітиви стін: смуга-стіна, вибір висоти за рельєфом, проста коробка. */
public final class WallRenderer {

    private static final int WALL_CENTER_TOLERANCE = 5;
    private static final int WALL_HALF_HEIGHT = 5;

    private WallRenderer() {
    }

    // =========================================================
    // WALL RENDERING
    // =========================================================

    static void renderWallRaw(
            BufferBuilder buffer,
            Matrix4f matrix,
            float x1,
            float z1,
            float x2,
            float z2,
            float minY,
            float maxY,
            float r,
            float g,
            float b,
            float a
    ) {
        buffer.vertex(matrix, x1, minY, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, minY, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, maxY, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, maxY, z1).color(r, g, b, a).next();
    }

    static void renderWall(
            BufferBuilder buffer,
            Matrix4f matrix,
            BlockPos p1,
            BlockPos p2,
            float minY,
            float maxY,
            float r,
            float g,
            float b,
            float a
    ) {
        renderWallRaw(
                buffer,
                matrix,
                p1.getX() + 0.5f,
                p1.getZ() + 0.5f,
                p2.getX() + 0.5f,
                p2.getZ() + 0.5f,
                minY,
                maxY,
                r, g, b, a
        );
    }

    // =========================================================
    // WALL HEIGHT
    // =========================================================

    static WallYRange computeWallYRange(
            List<BlockPos> points
    ) {
        int rawMinY = Integer.MAX_VALUE;
        int rawMaxY = Integer.MIN_VALUE;

        for (BlockPos pos : points) {
            rawMinY = Math.min(rawMinY, pos.getY());
            rawMaxY = Math.max(rawMaxY, pos.getY());
        }

        if (points.isEmpty()) {
            return new WallYRange(0, 0);
        }

        float centerLineY = (rawMinY + rawMaxY) / 2.0f;

        boolean withinCentralBand = true;

        for (BlockPos pos : points) {

            if (Math.abs(pos.getY() - centerLineY)
                    > WALL_CENTER_TOLERANCE) {

                withinCentralBand = false;
                break;
            }
        }

        if (withinCentralBand) {

            return new WallYRange(
                    centerLineY - WALL_HALF_HEIGHT,
                    centerLineY + WALL_HALF_HEIGHT + 1.0f
            );
        }

        return new WallYRange(
                rawMinY,
                rawMaxY + 1.0f
        );
    }

    record WallYRange(float minY, float maxY) {
    }
}
