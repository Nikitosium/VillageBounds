package hik1tka.vb.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.*;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.poi.PointOfInterestType;
import net.minecraft.world.poi.PointOfInterestTypes;
import org.joml.Matrix4f;

import java.util.*;

/** Підсвітка дзвонів, ліжок, робочих блоків і блоків-якорів (з кешем сканування навколо гравця). */
public final class SpecialBlockRenderer {

    // Сканування спеціальних блоків
    private static final int SPECIAL_SCAN_INTERVAL = 40;
    private static final int SPECIAL_SCAN_RADIUS = 32;
    private static final int SPECIAL_SCAN_VERTICAL = 8;

    private static final List<BlockPos> cachedSpecial = new ArrayList<>();
    private static final List<BlockPos> cachedJobSites = new ArrayList<>();

    /** POI-тип -> чи є він робочим місцем якоїсь професії. Рахується один раз на тип. */
    private static final Map<RegistryEntry<PointOfInterestType>, Boolean> JOB_SITE_TYPES = new HashMap<>();
    private static long lastSpecialScanTime = Long.MIN_VALUE;

    private SpecialBlockRenderer() {
    }

    // =========================================================
    // SPECIAL BLOCK CACHE
    // =========================================================

    static void updateSpecialCacheIfNeeded(
            MinecraftClient client
    ) {
        if (client.player == null || client.world == null) {
            return;
        }

        long currentTime = client.world.getTime();

        if (lastSpecialScanTime != Long.MIN_VALUE
                && currentTime >= lastSpecialScanTime
                && currentTime - lastSpecialScanTime < SPECIAL_SCAN_INTERVAL) {
            return;
        }

        lastSpecialScanTime = currentTime;
        updateSpecialCache(client);
    }

    public static void updateSpecialCache(MinecraftClient client) {

        if (client.player == null || client.world == null) {
            cachedSpecial.clear();
            cachedJobSites.clear();
            return;
        }

        cachedSpecial.clear();
        cachedJobSites.clear();

        BlockPos playerPos = client.player.getBlockPos();

        int radius = SPECIAL_SCAN_RADIUS;
        int vertical = SPECIAL_SCAN_VERTICAL;

        BlockPos min = playerPos.add(-radius, -vertical, -radius);
        BlockPos max = playerPos.add(radius, vertical, radius);

        for (BlockPos pos : BlockPos.iterate(min, max)) {

            var state = client.world.getBlockState(pos);

            if (state.isAir()) {
                continue;
            }

            if (state.isOf(Blocks.BELL)
                    || state.isIn(BlockTags.BEDS)) {

                cachedSpecial.add(pos.toImmutable());
            } else if (isJobSite(state)) {

                cachedJobSites.add(pos.toImmutable());
            }
        }
    }

    /** Блок є робочим місцем (верстак, бочка, кузня тощо) хоча б для однієї професії жителів. */
    private static boolean isJobSite(BlockState state) {
        Optional<RegistryEntry<PointOfInterestType>> poi = PointOfInterestTypes.getTypeForState(state);

        if (poi.isEmpty()) {
            return false;
        }

        return JOB_SITE_TYPES.computeIfAbsent(poi.get(), entry -> {
            for (VillagerProfession profession : Registries.VILLAGER_PROFESSION) {
                if (profession.heldWorkstation().test(entry)) {
                    return true;
                }
            }
            return false;
        });
    }

    public static void renderSpecialBlocks(
            Matrix4f matrix,
            MinecraftClient client
    ) {
        if ((cachedSpecial.isEmpty() && cachedJobSites.isEmpty()) || client.world == null) {
            return;
        }

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        for (BlockPos pos : cachedSpecial) {

            var state = client.world.getBlockState(pos);

            if (state.isOf(Blocks.BELL)) {

                drawBlockShape(
                        buffer, matrix, pos,
                        1.0f, 0.85f, 0.15f, 0.40f
                );

            } else if (state.isIn(BlockTags.BEDS)) {

                drawBlockShape(
                        buffer, matrix, pos,
                        1.0f, 0.15f, 0.15f, 0.30f
                );
            }
        }

        // Робочі місця професій: фіолетовим. До жителя, що за ним закріплений,
        // веде лінія з партіклів (її малює сервер, див. poi/JobSiteLinks).
        for (BlockPos pos : cachedJobSites) {

            if (isJobSite(client.world.getBlockState(pos))) {

                drawBlockShape(
                        buffer, matrix, pos,
                        0.70f, 0.35f, 1.0f, 0.38f
                );
            }
        }

        tessellator.draw();
    }

    /**
     * Підсвічує блок по його справжній формі (дзвін, ліжко, верстак тощо мають не повний куб),
     * тому підсвітка лягає рівно на модель. Якщо чанк не завантажено, малюється звичайний куб.
     */
    static void drawBlockShape(
            BufferBuilder buffer,
            Matrix4f matrix,
            BlockPos pos,
            float r,
            float g,
            float b,
            float a
    ) {
        ClientWorld world = MinecraftClient.getInstance().world;

        if (world != null) {
            VoxelShape shape = world.getBlockState(pos).getOutlineShape(world, pos);

            if (!shape.isEmpty()) {
                final float inflate = SHAPE_INFLATE;

                shape.forEachBox((x1, y1, z1, x2, y2, z2) -> drawFullBox(
                        buffer, matrix,
                        (float) (pos.getX() + x1) - inflate,
                        (float) (pos.getY() + y1) - inflate,
                        (float) (pos.getZ() + z1) - inflate,
                        (float) (pos.getX() + x2) + inflate,
                        (float) (pos.getY() + y2) + inflate,
                        (float) (pos.getZ() + z2) + inflate,
                        r, g, b, a
                ));
                return;
            }
        }

        drawFullBox(
                buffer, matrix,
                pos.getX(), pos.getY(), pos.getZ(),
                pos.getX() + 1.0f, pos.getY() + 1.0f, pos.getZ() + 1.0f,
                r, g, b, a
        );
    }

    /** Трохи роздуваємо коробки, щоб підсвітка не мерехтіла на гранях самої моделі. */
    private static final float SHAPE_INFLATE = 0.002f;

    // =========================================================
    // POINT PILLARS (замість кубиків)
    // =========================================================

    private static final float PILLAR_RADIUS = 0.30f;
    private static final int PILLAR_SEGMENTS = 16;

    /** Напівпрозорий циліндр у точці території від minY до maxY (висота стіни). */
    static void drawPillar(
            BufferBuilder buffer,
            Matrix4f matrix,
            BlockPos pos,
            float minY,
            float maxY,
            float r,
            float g,
            float b,
            float a
    ) {
        float cx = pos.getX() + 0.5f;
        float cz = pos.getZ() + 0.5f;

        for (int i = 0; i < PILLAR_SEGMENTS; i++) {

            double a1 = 2.0 * Math.PI * i / PILLAR_SEGMENTS;
            double a2 = 2.0 * Math.PI * (i + 1) / PILLAR_SEGMENTS;

            float x1 = cx + (float) Math.cos(a1) * PILLAR_RADIUS;
            float z1 = cz + (float) Math.sin(a1) * PILLAR_RADIUS;
            float x2 = cx + (float) Math.cos(a2) * PILLAR_RADIUS;
            float z2 = cz + (float) Math.sin(a2) * PILLAR_RADIUS;

            // бічна грань
            buffer.vertex(matrix, x1, minY, z1).color(r, g, b, a).next();
            buffer.vertex(matrix, x2, minY, z2).color(r, g, b, a).next();
            buffer.vertex(matrix, x2, maxY, z2).color(r, g, b, a).next();
            buffer.vertex(matrix, x1, maxY, z1).color(r, g, b, a).next();

            // верхня кришка (вироджений квад-віяло)
            buffer.vertex(matrix, cx, maxY, cz).color(r, g, b, a).next();
            buffer.vertex(matrix, x1, maxY, z1).color(r, g, b, a).next();
            buffer.vertex(matrix, x2, maxY, z2).color(r, g, b, a).next();
            buffer.vertex(matrix, x2, maxY, z2).color(r, g, b, a).next();
        }
    }

    // =========================================================
    // ANCHOR BLOCK HIGHLIGHT
    // =========================================================

    private static final float ANCHOR_R = 1.00f;
    private static final float ANCHOR_G = 0.10f;
    private static final float ANCHOR_B = 0.10f;
    private static final float ANCHOR_A = 0.55f;

    /** Трохи більше за блок, щоб грані не мерехтіли разом із гранями самого блока. */
    private static final float ANCHOR_INFLATE = 0.003f;

    /**
     * Червоний куб на блоці під кожним якорем. На відміну від решти геометрії,
     * тут depth test увімкнено: куб видно тільки там, де сам блок видно,
     * крізь стіни й землю він не просвічує. Глибину не пишемо, щоб не заважати стінам.
     */
    static void renderAnchorBlocks(Matrix4f matrix, List<BlockPos> anchors) {
        if (anchors.isEmpty()) {
            return;
        }

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(515); // GL_LEQUAL
        RenderSystem.depthMask(false);

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        for (BlockPos anchor : anchors) {
            BlockPos below = anchor.down();

            drawFullBox(
                    buffer, matrix,
                    below.getX() - ANCHOR_INFLATE,
                    below.getY() - ANCHOR_INFLATE,
                    below.getZ() - ANCHOR_INFLATE,
                    below.getX() + 1.0f + ANCHOR_INFLATE,
                    below.getY() + 1.0f + ANCHOR_INFLATE,
                    below.getZ() + 1.0f + ANCHOR_INFLATE,
                    ANCHOR_R, ANCHOR_G, ANCHOR_B, ANCHOR_A
            );
        }

        tessellator.draw();

        RenderSystem.depthMask(true);
        RenderSystem.disableDepthTest();
    }

    /** Куб з усіма шістьма гранями (drawSimpleBox верх і низ не малює). */
    private static void drawFullBox(
            BufferBuilder buffer,
            Matrix4f matrix,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float r, float g, float b, float a
    ) {
        // низ
        buffer.vertex(matrix, x1, y1, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y1, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y1, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y1, z2).color(r, g, b, a).next();

        // верх
        buffer.vertex(matrix, x1, y2, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z1).color(r, g, b, a).next();

        // північ і південь
        buffer.vertex(matrix, x1, y1, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y2, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y1, z1).color(r, g, b, a).next();

        buffer.vertex(matrix, x1, y1, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y1, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y2, z2).color(r, g, b, a).next();

        // захід і схід
        buffer.vertex(matrix, x1, y1, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y1, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x1, y2, z1).color(r, g, b, a).next();

        buffer.vertex(matrix, x2, y1, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z1).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y1, z2).color(r, g, b, a).next();
    }
}
