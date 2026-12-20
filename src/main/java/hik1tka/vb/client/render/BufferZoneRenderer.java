package hik1tka.vb.client.render;

import hik1tka.vb.client.ClientVillage;
import hik1tka.vb.client.ClientVillages;
import hik1tka.vb.geometry.VillageGeometryUtil;
import hik1tka.vb.village.VillageSpawnRules;

import net.minecraft.client.render.*;
import net.minecraft.util.math.BlockPos;
import org.joml.Matrix4f;

import java.util.*;

/** Буферні зони навколо сіл: побудова геометрії меж (з кешем) та малювання стін. */
public final class BufferZoneRenderer {

    private static final int CORNER_SEGMENTS = 16;

    // Кеш готової геометрії буферних зон. Межа кожного села залежить від усіх інших сіл
    // (де зони перетинаються, стіну ховаємо), тому кеш один на весь набір територій.
    private static List<List<BlockPos>> bufferCacheKey = List.of();
    private static List<BufferGeometry> bufferCacheValue = List.of();

    private static final double CONVEX_EPS = 1e-9;
    private static final double PARALLEL_EPS = 1e-9;

    private BufferZoneRenderer() {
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

            WallRenderer.WallYRange range = geometry.range();

            for (WallSegment segment : geometry.segments()) {

                WallRenderer.renderWallRaw(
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

        for (ClientVillage village
                : ClientVillages.all()) {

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
                WallRenderer.computeWallYRange(polygon)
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

    private record WallSegment(
            float x1,
            float z1,
            float x2,
            float z2
    ) {
    }

    private record BufferGeometry(
            List<WallSegment> segments,
            WallRenderer.WallYRange range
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
