package hik1tka.vb.client.render;

import hik1tka.vb.client.ClientVillage;
import hik1tka.vb.geometry.VillageGeometryUtil;

import net.minecraft.client.render.*;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;

import java.util.*;

/** Малювання території: активного проєкту в руці та збережених сіл. */
public final class TerritoryRenderer {

    private TerritoryRenderer() {
    }

    // Колір стовпів на вершинах полігона. Один спільний для проєкту (зелені стіни)
    // і збережених сіл (блакитні стіни), тому нейтральний світлий - щоб не зливався
    // з жодною зі стін і було видно, де саме вершина.
    private static final float PILLAR_R = 0.90f;
    private static final float PILLAR_G = 0.95f;
    private static final float PILLAR_B = 1.00f;
    private static final float PILLAR_A = 0.55f;

    // Ліміт кешу спрощених полігонів (EFFECTIVE_CACHE). Ключ - список точок, тож
    // без обмеження кеш розростався б при кожній зміні меж села. Коли ліміт
    // досягнуто - чистимо повністю: простіше за LRU, а перерахунок removeSpikes
    // дешевий і відбувається один раз на полігон.
    private static final int MAX_BUFFER_CACHE_SIZE = 64;

    // =========================================================
    // CURRENT PROJECT
    // =========================================================

    public static void renderCurrentProject(
            Matrix4f matrix,
            ItemStack stack
    ) {
        NbtCompound nbt = stack.getOrCreateNbt();

        NbtList pointsNbt = nbt.getList(
                "Points",
                NbtElement.COMPOUND_TYPE
        );

        if (pointsNbt.isEmpty()) {
            return;
        }

        List<BlockPos> points = new ArrayList<>();

        for (int i = 0; i < pointsNbt.size(); i++) {
            points.add(
                    NbtHelper.toBlockPos(
                            pointsNbt.getCompound(i)
                    )
            );
        }

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        WallRenderer.WallYRange pillarRange = WallRenderer.computeWallYRange(points);

        for (BlockPos pos : points) {
            SpecialBlockRenderer.drawPillar(
                    buffer, matrix, pos,
                    pillarRange.minY(), pillarRange.maxY(),
                    PILLAR_R, PILLAR_G, PILLAR_B, PILLAR_A
            );
        }

        tessellator.draw();

        SpecialBlockRenderer.renderAnchorBlocks(matrix, points);

        if (points.size() >= 2) {

            WallRenderer.WallYRange range = WallRenderer.computeWallYRange(points);

            buffer.begin(
                    VertexFormat.DrawMode.QUADS,
                    VertexFormats.POSITION_COLOR
            );

            for (int i = 0; i < points.size(); i++) {

                BlockPos p1 = points.get(i);
                BlockPos p2 = points.get(
                        (i + 1) % points.size()
                );

                WallRenderer.renderWall(
                        buffer, matrix,
                        p1, p2,
                        range.minY(),
                        range.maxY(),
                        0.20f, 1.00f, 0.20f, 0.30f
                );
            }

            tessellator.draw();
        }

        if (nbt.contains("VillageCenter")) {

            BlockPos center = NbtHelper.toBlockPos(
                    nbt.getCompound("VillageCenter")
            );

            buffer.begin(
                    VertexFormat.DrawMode.QUADS,
                    VertexFormats.POSITION_COLOR
            );

            SpecialBlockRenderer.drawBlockShape(
                    buffer, matrix, center,
                    0.20f, 0.60f, 1.00f, 0.45f
            );

            tessellator.draw();
        }
    }

    // =========================================================
    // SAVED VILLAGES
    // =========================================================

    private static final Map<List<BlockPos>, List<BlockPos>> EFFECTIVE_CACHE =
            new HashMap<>();

    /** Полігон без піків з кешем, щоб не рахувати щокадру. */
    private static List<BlockPos> getEffectivePoints(List<BlockPos> points) {
        if (points.size() < 4) {
            return points;
        }

        List<BlockPos> cached = EFFECTIVE_CACHE.get(points);

        if (cached == null) {
            if (EFFECTIVE_CACHE.size() >= MAX_BUFFER_CACHE_SIZE) {
                EFFECTIVE_CACHE.clear();
            }

            cached = VillageGeometryUtil.removeSpikes(points);
            EFFECTIVE_CACHE.put(List.copyOf(points), cached);
        }

        return cached;
    }

    public static void renderSingleVillage(
            Matrix4f matrix,
            ClientVillage village
    ) {
        List<BlockPos> points = village.points();

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        SpecialBlockRenderer.drawBlockShape(
                buffer, matrix, village.center(),
                0.20f, 0.60f, 1.00f, 0.35f
        );

        // Стовпи ставимо тільки на вершинах спрощеного полігона (без піків)
        List<BlockPos> pillarPoints = getEffectivePoints(points);

        if (!pillarPoints.isEmpty()) {
            WallRenderer.WallYRange pillarRange = WallRenderer.computeWallYRange(pillarPoints);

            for (BlockPos pos : pillarPoints) {
                SpecialBlockRenderer.drawPillar(
                        buffer, matrix, pos,
                        pillarRange.minY(), pillarRange.maxY(),
                        PILLAR_R, PILLAR_G, PILLAR_B, PILLAR_A
                );
            }
        }

        // Дірки (анклави та зони відступу) мають такі самі стовпи й стіни, як і зовнішня межа
        List<BlockPos> anchorPoints = new ArrayList<>(pillarPoints);
        for (List<BlockPos> hole : village.holes()) {
            if (hole.size() < 3) {
                continue;
            }

            WallRenderer.WallYRange holeRange = WallRenderer.computeWallYRange(hole);
            for (BlockPos pos : hole) {
                SpecialBlockRenderer.drawPillar(
                        buffer, matrix, pos,
                        holeRange.minY(), holeRange.maxY(),
                        PILLAR_R, PILLAR_G, PILLAR_B, PILLAR_A
                );
            }
            anchorPoints.addAll(hole);
        }

        tessellator.draw();

        SpecialBlockRenderer.renderAnchorBlocks(matrix, anchorPoints);

        // Стіни малюємо по полігону без піків: це та сама територія,
        // що рахується в логіці й від якої будується жовтий буфер.
        List<BlockPos> wallPoints = getEffectivePoints(points);

        if (wallPoints.size() < 2) {
            return;
        }

        WallRenderer.WallYRange range = WallRenderer.computeWallYRange(wallPoints);

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        for (int i = 0; i < wallPoints.size(); i++) {

            WallRenderer.renderWall(
                    buffer,
                    matrix,
                    wallPoints.get(i),
                    wallPoints.get((i + 1) % wallPoints.size()),
                    range.minY(),
                    range.maxY(),
                    0.10f, 0.75f, 1.00f, 0.18f
            );
        }

        for (List<BlockPos> hole : village.holes()) {
            if (hole.size() < 3) {
                continue;
            }

            WallRenderer.WallYRange holeRange = WallRenderer.computeWallYRange(hole);

            for (int i = 0; i < hole.size(); i++) {
                WallRenderer.renderWall(
                        buffer,
                        matrix,
                        hole.get(i),
                        hole.get((i + 1) % hole.size()),
                        holeRange.minY(),
                        holeRange.maxY(),
                        0.10f, 0.75f, 1.00f, 0.18f
                );
            }
        }

        tessellator.draw();
    }
}
