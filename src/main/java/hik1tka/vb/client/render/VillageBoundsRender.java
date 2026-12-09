package hik1tka.vb.client.render;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import com.mojang.blaze3d.systems.RenderSystem;
import hik1tka.vb.VillageGeometryUtil;
import hik1tka.vb.VillageSpawnRules;
import hik1tka.vb.client.VillageBoundsClient;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.registry.Registries;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.village.VillagerProfession;
import net.minecraft.world.poi.PointOfInterestType;
import net.minecraft.world.poi.PointOfInterestTypes;
import net.minecraft.client.render.*;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import net.minecraft.block.Blocks;
import net.minecraft.registry.tag.BlockTags;

import java.util.*;

public class VillageBoundsRender {

    private static final int WALL_CENTER_TOLERANCE = 5;
    private static final int WALL_HALF_HEIGHT = 5;

    private static final int CORNER_SEGMENTS = 16;

    // Сканування спеціальних блоків
    private static final int SPECIAL_SCAN_INTERVAL = 40;
    private static final int SPECIAL_SCAN_RADIUS = 32;
    private static final int SPECIAL_SCAN_VERTICAL = 8;

    private static final List<BlockPos> cachedSpecial = new ArrayList<>();
    private static final List<BlockPos> cachedJobSites = new ArrayList<>();

    /** POI-тип -> чи є він робочим місцем якоїсь професії. Рахується один раз на тип. */
    private static final Map<RegistryEntry<PointOfInterestType>, Boolean> JOB_SITE_TYPES = new HashMap<>();
    private static long lastSpecialScanTime = Long.MIN_VALUE;

    // Кеш готової геометрії буферних зон. Межа кожного села залежить від усіх інших сіл
    // (де зони перетинаються, стіну ховаємо), тому кеш один на весь набір територій.
    private static List<List<BlockPos>> bufferCacheKey = List.of();
    private static List<BufferGeometry> bufferCacheValue = List.of();

    private static final int MAX_BUFFER_CACHE_SIZE = 128;

    private static final double CONVEX_EPS = 1e-9;
    private static final double PARALLEL_EPS = 1e-9;

    private VillageBoundsRender() {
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

        updateSpecialCacheIfNeeded(client);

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

    // =========================================================
    // SPECIAL BLOCK CACHE
    // =========================================================

    private static void updateSpecialCacheIfNeeded(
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
    private static void drawBlockShape(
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

    private static final float PILLAR_R = 0.60f;
    private static final float PILLAR_G = 1.00f;
    private static final float PILLAR_B = 0.45f;
    private static final float PILLAR_A = 0.35f;
    private static final float PILLAR_RADIUS = 0.30f;
    private static final int PILLAR_SEGMENTS = 16;

    /** Напівпрозорий циліндр у точці території від minY до maxY (висота стіни). */
    private static void drawPillar(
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
    private static void renderAnchorBlocks(Matrix4f matrix, List<BlockPos> anchors) {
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

        WallYRange pillarRange = computeWallYRange(points);

        for (BlockPos pos : points) {
            drawPillar(
                    buffer, matrix, pos,
                    pillarRange.minY(), pillarRange.maxY(),
                    PILLAR_R, PILLAR_G, PILLAR_B, PILLAR_A
            );
        }

        tessellator.draw();

        renderAnchorBlocks(matrix, points);

        if (points.size() >= 2) {

            WallYRange range = computeWallYRange(points);

            buffer.begin(
                    VertexFormat.DrawMode.QUADS,
                    VertexFormats.POSITION_COLOR
            );

            for (int i = 0; i < points.size(); i++) {

                BlockPos p1 = points.get(i);
                BlockPos p2 = points.get(
                        (i + 1) % points.size()
                );

                renderWall(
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

            drawBlockShape(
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
            VillageBoundsClient.ClientVillage village
    ) {
        List<BlockPos> points = village.points();

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        drawBlockShape(
                buffer, matrix, village.center(),
                0.20f, 0.60f, 1.00f, 0.35f
        );

        // Стовпи ставимо тільки на вершинах спрощеного полігона (без піків)
        List<BlockPos> pillarPoints = getEffectivePoints(points);

        if (!pillarPoints.isEmpty()) {
            WallYRange pillarRange = computeWallYRange(pillarPoints);

            for (BlockPos pos : pillarPoints) {
                drawPillar(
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

            WallYRange holeRange = computeWallYRange(hole);
            for (BlockPos pos : hole) {
                drawPillar(
                        buffer, matrix, pos,
                        holeRange.minY(), holeRange.maxY(),
                        PILLAR_R, PILLAR_G, PILLAR_B, PILLAR_A
                );
            }
            anchorPoints.addAll(hole);
        }

        tessellator.draw();

        renderAnchorBlocks(matrix, anchorPoints);

        // Стіни малюємо по полігону без піків: це та сама територія,
        // що рахується в логіці й від якої будується жовтий буфер.
        List<BlockPos> wallPoints = getEffectivePoints(points);

        if (wallPoints.size() < 2) {
            return;
        }

        WallYRange range = computeWallYRange(wallPoints);

        buffer.begin(
                VertexFormat.DrawMode.QUADS,
                VertexFormats.POSITION_COLOR
        );

        for (int i = 0; i < wallPoints.size(); i++) {

            renderWall(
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

            WallYRange holeRange = computeWallYRange(hole);

            for (int i = 0; i < hole.size(); i++) {
                renderWall(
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

    // =========================================================
    // BUFFER ZONES
    // =========================================================

    public static void renderBufferZones(Matrix4f matrix) {

        List<BufferGeometry> geometries = getBufferGeometries();

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buffer = tessellator.getBuffer();

        boolean started = false;

        for (BufferGeometry geometry : geometries) {

            if (geometry.segments().isEmpty()) {
                continue;
            }

            if (!started) {

                buffer.begin(
                        VertexFormat.DrawMode.QUADS,
                        VertexFormats.POSITION_COLOR
                );

                started = true;
            }

            WallYRange range = geometry.range();

            for (WallSegment segment : geometry.segments()) {

                renderWallRaw(
                        buffer,
                        matrix,
                        segment.x1(),
                        segment.z1(),
                        segment.x2(),
                        segment.z2(),
                        range.minY(),
                        range.maxY(),
                        1.0f, 0.9f, 0.2f, 0.25f
                );
            }
        }

        if (started) {
            tessellator.draw();
        }
    }

    /**
     * Геометрія буферів усіх сіл. Перераховується лише коли змінився набір територій:
     * для кожного села береться зовнішня межа його зони, з якої вирізано все,
     * що лежить усередині зони будь-якого іншого села.
     */
    private static List<BufferGeometry> getBufferGeometries() {

        List<List<BlockPos>> key = new ArrayList<>();

        for (VillageBoundsClient.ClientVillage village
                : VillageBoundsClient.CLIENT_VILLAGES) {

            if (village.points().size() >= 3) {
                key.add(List.copyOf(village.points()));
            }
        }

        if (key.equals(bufferCacheKey)) {
            return bufferCacheValue;
        }

        List<List<BlockPos>> polygons = new ArrayList<>(key.size());

        for (List<BlockPos> rawPoints : key) {
            polygons.add(VillageGeometryUtil.removeSpikes(rawPoints));
        }

        List<BufferGeometry> result = new ArrayList<>(key.size());

        for (int i = 0; i < key.size(); i++) {

            List<List<BlockPos>> others = new ArrayList<>(polygons);
            others.remove(i);

            result.add(buildBufferGeometry(key.get(i), others));
        }

        bufferCacheKey = key;
        bufferCacheValue = result;

        return result;
    }

    // =========================================================
    // BUFFER GEOMETRY CACHE GENERATION
    // =========================================================

    /**
     * Будує межу буферної зони так само, як на схемі:
     * 1) прибираємо піки;
     * 2) зсуваємо кожне ребро назовні на N, на опуклих вершинах додаємо дугу;
     * 3) відсікаємо зайве: лишаємо тільки ті шматки, що лежать поза полігоном
     *    і не ближче N до жодного ребра;
     * 4) лишаємо тільки зовнішню межу: без «внутрішніх» кілець усередині
     *    замкнутих петель і без ділянок, що потрапили в зону іншого села.
     * Крок 3 використовує ту саму відстань, що й серверна логіка спавну,
     * тому видима стіна збігається з реальною зоною навіть на вузьких вирізах.
     */
    private static BufferGeometry buildBufferGeometry(
            List<BlockPos> rawPoints,
            List<List<BlockPos>> otherPolygons
    ) {
        List<BlockPos> polygon = VillageGeometryUtil.removeSpikes(rawPoints);

        List<Point2D> points = new ArrayList<>(polygon.size());

        for (BlockPos pos : polygon) {
            points.add(Point2D.of(pos));
        }

        if (GeometryUtil.signedArea(points) > 0) {
            Collections.reverse(points);
            polygon = new ArrayList<>(polygon);
            Collections.reverse(polygon);
        }

        BufferFilter filter = new BufferFilter(
                polygon,
                otherPolygons,
                new ExteriorMask(polygon)
        );

        int n = points.size();
        double bufferSize = VillageSpawnRules.RAIDER_OUTER_BUFFER;

        Point2D[] direction = new Point2D[n];
        Point2D[] offsetStart = new Point2D[n];
        Point2D[] offsetEnd = new Point2D[n];

        for (int i = 0; i < n; i++) {

            Point2D a = points.get(i);
            Point2D b = points.get((i + 1) % n);

            Point2D dir = b.sub(a).normalize();
            Point2D offset = new Point2D(-dir.z(), dir.x()).scale(bufferSize);

            direction[i] = dir;
            offsetStart[i] = a.add(offset);
            offsetEnd[i] = b.add(offset);
        }

        List<WallSegment> segments = new ArrayList<>();

        // Зсунуті ребра: повністю, зайве відріже фільтр
        for (int i = 0; i < n; i++) {
            addFilteredSegment(
                    segments, filter,
                    offsetStart[i].x(), offsetStart[i].z(),
                    offsetEnd[i].x(), offsetEnd[i].z()
            );
        }

        // Round join тільки на опуклих вершинах
        for (int i = 0; i < n; i++) {

            int prev = (i - 1 + n) % n;

            if (GeometryUtil.cross(direction[prev], direction[i]) >= -CONVEX_EPS) {
                continue;
            }

            Point2D center = points.get(i);
            Point2D arcStart = offsetEnd[prev];
            Point2D arcEnd = offsetStart[i];

            double angleStart = Math.atan2(
                    arcStart.z() - center.z(),
                    arcStart.x() - center.x()
            );

            double angleEnd = Math.atan2(
                    arcEnd.z() - center.z(),
                    arcEnd.x() - center.x()
            );

            List<WallSegment> arc = new ArrayList<>();
            addArc(arc, center, bufferSize, angleStart, angleEnd);

            for (WallSegment piece : arc) {
                addFilteredSegment(
                        segments, filter,
                        piece.x1(), piece.z1(),
                        piece.x2(), piece.z2()
                );
            }
        }

        return new BufferGeometry(
                List.copyOf(segments),
                computeWallYRange(polygon)
        );
    }

    private static final double FILTER_STEP = 0.5D;
    private static final double BOUNDARY_EPS = 0.05D;

    /** Усе, що потрібно, щоб вирішити, чи малювати точку межі буфера цього села. */
    private record BufferFilter(
            List<BlockPos> polygon,
            List<List<BlockPos>> others,
            ExteriorMask mask
    ) {
    }

    /**
     * Точка лежить на справжній зовнішній межі зони: поза полігоном, на відстані >= N від ребер,
     * не всередині зони іншого села і з боку «назовні» (а не в замкненій порожнині).
     */
    private static boolean isOnBufferBoundary(double x, double z, BufferFilter filter) {
        List<BlockPos> polygon = filter.polygon();

        if (VillageGeometryUtil.isPointInsidePolygonXZ(x, z, polygon)) {
            return false;
        }

        if (VillageGeometryUtil.minDistanceToPolygonEdgesXZ(x, z, polygon)
                < VillageSpawnRules.RAIDER_OUTER_BUFFER - BOUNDARY_EPS) {
            return false;
        }

        for (List<BlockPos> other : filter.others()) {
            if (isStrictlyInsideZone(x, z, other)) {
                return false;
            }
        }

        return filter.mask().isNearExterior(x, z);
    }

    /** Точка всередині чужого села або його буфера (суворо: збіг меж не рахується). */
    private static boolean isStrictlyInsideZone(double x, double z, List<BlockPos> polygon) {
        if (polygon.size() < 3) {
            return false;
        }

        double buffer = VillageSpawnRules.RAIDER_OUTER_BUFFER;

        if (!VillageGeometryUtil.isInsideExpandedBoundsXZ(x, z, polygon, buffer)) {
            return false;
        }

        if (VillageGeometryUtil.isPointInsidePolygonXZ(x, z, polygon)) {
            return true;
        }

        return VillageGeometryUtil.minDistanceToPolygonEdgesXZ(x, z, polygon)
                < buffer - BOUNDARY_EPS;
    }

    /**
     * Растр зони одного села (полігон + буфер) з заливкою «зовні».
     * Те, що не належить зоні і не досяжне ззовні, це порожнина всередині петлі
     * (наприклад, у полігона-«вісімки»): її межу не малюємо.
     */
    private static final class ExteriorMask {
        private final int minX;
        private final int minZ;
        private final int width;
        private final int depth;
        private final boolean[] exterior;

        ExteriorMask(List<BlockPos> polygon) {
            double buffer = VillageSpawnRules.RAIDER_OUTER_BUFFER;

            double lowX = Double.MAX_VALUE;
            double lowZ = Double.MAX_VALUE;
            double highX = -Double.MAX_VALUE;
            double highZ = -Double.MAX_VALUE;

            for (BlockPos p : polygon) {
                lowX = Math.min(lowX, p.getX() + 0.5);
                lowZ = Math.min(lowZ, p.getZ() + 0.5);
                highX = Math.max(highX, p.getX() + 0.5);
                highZ = Math.max(highZ, p.getZ() + 0.5);
            }

            this.minX = (int) Math.floor(lowX - buffer) - 3;
            this.minZ = (int) Math.floor(lowZ - buffer) - 3;
            this.width = (int) Math.ceil(highX + buffer) + 3 - minX + 1;
            this.depth = (int) Math.ceil(highZ + buffer) + 3 - minZ + 1;

            boolean[] inZone = new boolean[width * depth];

            for (int ix = 0; ix < width; ix++) {
                for (int iz = 0; iz < depth; iz++) {

                    double x = minX + ix + 0.5;
                    double z = minZ + iz + 0.5;

                    inZone[ix * depth + iz] =
                            VillageGeometryUtil.isPointInsidePolygonXZ(x, z, polygon)
                                    || VillageGeometryUtil.minDistanceToPolygonEdgesXZ(x, z, polygon) <= buffer;
                }
            }

            this.exterior = new boolean[width * depth];

            // Заливка з усіх клітинок рамки (вони гарантовано поза зоною: запас 3 блоки)
            ArrayDeque<Integer> queue = new ArrayDeque<>();

            for (int ix = 0; ix < width; ix++) {
                for (int iz = 0; iz < depth; iz++) {
                    boolean onEdge = ix == 0 || iz == 0 || ix == width - 1 || iz == depth - 1;
                    int index = ix * depth + iz;

                    if (onEdge && !inZone[index]) {
                        exterior[index] = true;
                        queue.add(index);
                    }
                }
            }

            int[] dx = {1, -1, 0, 0};
            int[] dz = {0, 0, 1, -1};

            while (!queue.isEmpty()) {
                int index = queue.poll();
                int ix = index / depth;
                int iz = index % depth;

                for (int k = 0; k < 4; k++) {
                    int nx = ix + dx[k];
                    int nz = iz + dz[k];

                    if (nx < 0 || nz < 0 || nx >= width || nz >= depth) {
                        continue;
                    }

                    int next = nx * depth + nz;

                    if (!inZone[next] && !exterior[next]) {
                        exterior[next] = true;
                        queue.add(next);
                    }
                }
            }
        }

        /** Межа зони завжди між клітинкою зони і сусідньою: шукаємо «зовнішню» клітинку поруч. */
        boolean isNearExterior(double x, double z) {
            int cx = (int) Math.floor(x) - minX;
            int cz = (int) Math.floor(z) - minZ;

            for (int ix = cx - 1; ix <= cx + 1; ix++) {
                for (int iz = cz - 1; iz <= cz + 1; iz++) {

                    if (ix < 0 || iz < 0 || ix >= width || iz >= depth) {
                        return true;
                    }

                    if (exterior[ix * depth + iz]) {
                        return true;
                    }
                }
            }

            return false;
        }
    }

    /** Додає лише ті частини відрізка, що лежать на справжній межі; краї уточнюються бісекцією. */
    private static void addFilteredSegment(
            List<WallSegment> out,
            BufferFilter filter,
            double x1, double z1,
            double x2, double z2
    ) {
        double length = Math.hypot(x2 - x1, z2 - z1);

        if (length < 1.0E-6) {
            return;
        }

        int steps = Math.max(1, (int) Math.ceil(length / FILTER_STEP));

        double runStart = 0.0;
        boolean prevOk = false;
        double prevT = 0.0;

        for (int i = 0; i <= steps; i++) {

            double t = (double) i / steps;
            boolean ok = isOnBufferBoundary(
                    x1 + (x2 - x1) * t,
                    z1 + (z2 - z1) * t,
                    filter
            );

            if (i == 0) {
                runStart = 0.0;
            } else if (ok != prevOk) {

                double lo = prevT;
                double hi = t;

                for (int k = 0; k < 10; k++) {
                    double mid = (lo + hi) * 0.5;
                    boolean midOk = isOnBufferBoundary(
                            x1 + (x2 - x1) * mid,
                            z1 + (z2 - z1) * mid,
                            filter
                    );

                    if (midOk == prevOk) {
                        lo = mid;
                    } else {
                        hi = mid;
                    }
                }

                double edge = (lo + hi) * 0.5;

                if (ok) {
                    runStart = edge;
                } else {
                    addSegmentRange(out, x1, z1, x2, z2, runStart, edge);
                }
            }

            prevOk = ok;
            prevT = t;
        }

        if (prevOk) {
            addSegmentRange(out, x1, z1, x2, z2, runStart, 1.0);
        }
    }

    private static void addSegmentRange(
            List<WallSegment> out,
            double x1, double z1,
            double x2, double z2,
            double t0, double t1
    ) {
        if (t1 - t0 < 1.0E-4) {
            return;
        }

        addSegment(
                out,
                x1 + (x2 - x1) * t0, z1 + (z2 - z1) * t0,
                x1 + (x2 - x1) * t1, z1 + (z2 - z1) * t1
        );
    }

    private static void addSegment(
            List<WallSegment> segments,
            double x1,
            double z1,
            double x2,
            double z2
    ) {
        segments.add(new WallSegment(
                (float) x1,
                (float) z1,
                (float) x2,
                (float) z2
        ));
    }

    private static void addArc(
            List<WallSegment> segments,
            Point2D center,
            double radius,
            double angleStart,
            double angleEnd
    ) {
        double sweepAngle = angleEnd - angleStart;

        while (sweepAngle > 0) {
            sweepAngle -= 2 * Math.PI;
        }

        while (sweepAngle <= -2 * Math.PI) {
            sweepAngle += 2 * Math.PI;
        }

        double angleStep = sweepAngle / CORNER_SEGMENTS;

        for (int j = 0; j < CORNER_SEGMENTS; j++) {

            double a1 = angleStart + j * angleStep;
            double a2 = angleStart + (j + 1) * angleStep;

            double x1 = center.x() + Math.cos(a1) * radius;
            double z1 = center.z() + Math.sin(a1) * radius;

            double x2 = center.x() + Math.cos(a2) * radius;
            double z2 = center.z() + Math.sin(a2) * radius;

            addSegment(segments, x1, z1, x2, z2);
        }
    }

    // =========================================================
    // WALL RENDERING
    // =========================================================

    private static void renderWallRaw(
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

    private static void renderWall(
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

    private static WallYRange computeWallYRange(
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

    // =========================================================
    // BOX RENDERING
    // =========================================================

    private static void drawSimpleBox(
            BufferBuilder buffer,
            Matrix4f matrix,
            BlockPos pos,
            float r,
            float g,
            float b,
            float a
    ) {
        float x = pos.getX();
        float y = pos.getY();
        float z = pos.getZ();

        float x2 = x + 1.0f;
        float y2 = y + 1.0f;
        float z2 = z + 1.0f;

        buffer.vertex(matrix, x, y, z).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y, z).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z).color(r, g, b, a).next();
        buffer.vertex(matrix, x, y2, z).color(r, g, b, a).next();

        buffer.vertex(matrix, x, y, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y, z2).color(r, g, b, a).next();

        buffer.vertex(matrix, x, y, z).color(r, g, b, a).next();
        buffer.vertex(matrix, x, y2, z).color(r, g, b, a).next();
        buffer.vertex(matrix, x, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x, y, z2).color(r, g, b, a).next();

        buffer.vertex(matrix, x2, y, z).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z2).color(r, g, b, a).next();
        buffer.vertex(matrix, x2, y2, z).color(r, g, b, a).next();
    }

    // =========================================================
    // DATA STRUCTURES
    // =========================================================

    private record WallYRange(float minY, float maxY) {
    }

    private record WallSegment(
            float x1,
            float z1,
            float x2,
            float z2
    ) {
    }

    private record BufferGeometry(
            List<WallSegment> segments,
            WallYRange range
    ) {
    }

    private record Point2D(double x, double z) {

        static Point2D of(BlockPos pos) {
            return new Point2D(
                    pos.getX() + 0.5,
                    pos.getZ() + 0.5
            );
        }

        Point2D add(Point2D other) {
            return new Point2D(
                    x + other.x,
                    z + other.z
            );
        }

        Point2D sub(Point2D other) {
            return new Point2D(
                    x - other.x,
                    z - other.z
            );
        }

        Point2D scale(double s) {
            return new Point2D(x * s, z * s);
        }

        double length() {
            return Math.sqrt(x * x + z * z);
        }

        Point2D normalize() {
            double len = length();

            if (len < 1e-9) {
                return new Point2D(0, 0);
            }

            return new Point2D(
                    x / len,
                    z / len
            );
        }
    }

    private record OffsetEdge(
            Point2D start,
            Point2D end,
            Point2D direction
    ) {
    }

    private static final class GeometryUtil {

        private GeometryUtil() {
        }

        static double signedArea(List<Point2D> pts) {

            double sum = 0;
            int n = pts.size();

            for (int i = 0; i < n; i++) {

                Point2D a = pts.get(i);
                Point2D b = pts.get((i + 1) % n);

                sum += a.x() * b.z() - b.x() * a.z();
            }

            return sum * 0.5;
        }

        static double cross(Point2D a, Point2D b) {
            return a.x() * b.z() - a.z() * b.x();
        }

        static Point2D lineIntersection(
                Point2D p1,
                Point2D d1,
                Point2D p2,
                Point2D d2
        ) {
            double denom = cross(d1, d2);

            if (Math.abs(denom) < PARALLEL_EPS) {
                return null;
            }

            Point2D diff = p2.sub(p1);

            double t = cross(diff, d2) / denom;

            return p1.add(d1.scale(t));
        }
    }
}