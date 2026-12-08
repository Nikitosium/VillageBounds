
package hik1tka.vb;

import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class VillageGeometryUtil {

    private VillageGeometryUtil() {
    }

    public static boolean isInsideOrNearPolygon(
            BlockPos pos,
            List<BlockPos> polygon,
            double outerBuffer
    ) {
        if (polygon == null || polygon.size() < 3) {
            return false;
        }

        double x = pos.getX() + 0.5;
        double z = pos.getZ() + 0.5;

        if (!isInsideExpandedBoundsXZ(x, z, polygon, outerBuffer)) {
            return false;
        }

        if (isPointInsidePolygonXZ(x, z, polygon)) {
            return true;
        }

        double bufferSquared = outerBuffer * outerBuffer;

        return minDistanceSquaredToPolygonEdgesXZ(x, z, polygon)
                <= bufferSquared;
    }

    public static boolean isPointInsidePolygonXZ(
            double x,
            double z,
            List<BlockPos> polygon
    ) {
        boolean inside = false;
        int size = polygon.size();

        if (size < 3) {
            return false;
        }

        for (int i = 0, j = size - 1; i < size; j = i++) {

            double xi = polygon.get(i).getX() + 0.5;
            double zi = polygon.get(i).getZ() + 0.5;

            double xj = polygon.get(j).getX() + 0.5;
            double zj = polygon.get(j).getZ() + 0.5;

            if ((zi > z) != (zj > z)) {
                double intersectionX =
                        xi + (z - zi) * (xj - xi) / (zj - zi);

                if (x < intersectionX) {
                    inside = !inside;
                }
            }
        }

        return inside;
    }

    public static double minDistanceToPolygonEdgesXZ(
            double x,
            double z,
            List<BlockPos> polygon
    ) {
        return Math.sqrt(
                minDistanceSquaredToPolygonEdgesXZ(x, z, polygon)
        );
    }

    private static double minDistanceSquaredToPolygonEdgesXZ(
            double x,
            double z,
            List<BlockPos> polygon
    ) {
        double min = Double.MAX_VALUE;

        for (int i = 0; i < polygon.size(); i++) {

            BlockPos a = polygon.get(i);
            BlockPos b = polygon.get((i + 1) % polygon.size());

            double distance = distancePointToSegmentSquaredXZ(
                    x,
                    z,
                    a.getX() + 0.5,
                    a.getZ() + 0.5,
                    b.getX() + 0.5,
                    b.getZ() + 0.5
            );

            if (distance < min) {
                min = distance;
            }
        }

        return min;
    }

    public static double distancePointToSegmentXZ(
            double px,
            double pz,
            double ax,
            double az,
            double bx,
            double bz
    ) {
        return Math.sqrt(
                distancePointToSegmentSquaredXZ(
                        px, pz, ax, az, bx, bz
                )
        );
    }

    private static double distancePointToSegmentSquaredXZ(
            double px,
            double pz,
            double ax,
            double az,
            double bx,
            double bz
    ) {
        double abx = bx - ax;
        double abz = bz - az;

        double apx = px - ax;
        double apz = pz - az;

        double abLenSq = abx * abx + abz * abz;

        if (abLenSq <= 1.0E-9) {
            return apx * apx + apz * apz;
        }

        double t = (apx * abx + apz * abz) / abLenSq;
        t = Math.max(0.0, Math.min(1.0, t));

        double dx = px - (ax + abx * t);
        double dz = pz - (az + abz * t);

        return dx * dx + dz * dz;
    }

    public static double[] normalizeXZ(double x, double z) {
        double len = Math.sqrt(x * x + z * z);

        if (len <= 1.0E-9) {
            return new double[]{1.0, 0.0};
        }

        return new double[]{x / len, z / len};
    }

    public static double centroidX(List<BlockPos> polygon) {
        double sum = 0.0;

        for (BlockPos p : polygon) {
            sum += p.getX() + 0.5;
        }

        return sum / polygon.size();
    }

    public static double centroidZ(List<BlockPos> polygon) {
        double sum = 0.0;

        for (BlockPos p : polygon) {
            sum += p.getZ() + 0.5;
        }

        return sum / polygon.size();
    }

    /** Мінімальний кут при вершині (градуси), нижче якого вершина вважається піком. */
    public static final double SPIKE_MIN_ANGLE_DEG = 25.0;

    /** Якщо після зрізання піка два сусідні кути ближчі за цю відстань, вони зливаються в один. */
    public static final double CORNER_MERGE_DISTANCE = 5.0;

    /**
     * Прибирає гострі піки: вершину, у якої кут між двома сусідніми ребрами
     * менший за SPIKE_MIN_ANGLE_DEG, викидаємо, а сусідів з'єднуємо напряму.
     * Працює і для виступів, і для вузьких вирізів. Лишається мінімум 3 вершини.
     * Результат детермінований, тому сервер (логіка) і клієнт (рендер) бачать однаковий полігон.
     */
    public static List<BlockPos> removeSpikes(List<BlockPos> polygon) {
        List<BlockPos> result = new java.util.ArrayList<>(polygon);
        double cosLimit = Math.cos(Math.toRadians(SPIKE_MIN_ANGLE_DEG));

        boolean changed = true;
        while (changed && result.size() > 3) {
            changed = false;

            int worst = -1;
            double worstCos = cosLimit; // шукаємо найгостріший (найбільший cos)

            for (int i = 0; i < result.size(); i++) {
                BlockPos prev = result.get((i - 1 + result.size()) % result.size());
                BlockPos curr = result.get(i);
                BlockPos next = result.get((i + 1) % result.size());

                double ax = prev.getX() - curr.getX();
                double az = prev.getZ() - curr.getZ();
                double bx = next.getX() - curr.getX();
                double bz = next.getZ() - curr.getZ();

                double la = Math.sqrt(ax * ax + az * az);
                double lb = Math.sqrt(bx * bx + bz * bz);
                if (la < 1.0E-9 || lb < 1.0E-9) {
                    worst = i;
                    worstCos = 2.0;
                    break;
                }

                double cos = (ax * bx + az * bz) / (la * lb);
                if (cos > worstCos) {
                    worstCos = cos;
                    worst = i;
                }
            }

            if (worst >= 0) {
                result.remove(worst);
                changed = true;

                mergeCloseNeighbours(result, worst);
            }
        }

        return result;
    }

    /**
     * Після видалення піка на його місці стоять два сусідні кути (prev і next).
     * Якщо вони дуже близько, замість двох робимо один кут посередині між ними,
     * тобто точно на новій стіні, що їх з'єднує.
     */
    private static void mergeCloseNeighbours(List<BlockPos> polygon, int removedIndex) {
        int size = polygon.size();

        if (size < 4) {
            return;
        }

        int prevIndex = (removedIndex - 1 + size) % size;
        int nextIndex = removedIndex % size;

        if (prevIndex == nextIndex) {
            return;
        }

        BlockPos a = polygon.get(prevIndex);
        BlockPos b = polygon.get(nextIndex);

        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();

        if (Math.sqrt(dx * dx + dz * dz) > CORNER_MERGE_DISTANCE) {
            return;
        }

        BlockPos middle = new BlockPos(
                Math.floorDiv(a.getX() + b.getX(), 2),
                Math.floorDiv(a.getY() + b.getY(), 2),
                Math.floorDiv(a.getZ() + b.getZ(), 2)
        );

        polygon.set(prevIndex, middle);
        polygon.remove(nextIndex);
    }

    /** Дешевий префільтр: чи точка в прямокутнику полігона, розширеному на buffer. */
    public static boolean isInsideExpandedBoundsXZ(double x, double z, List<BlockPos> polygon, double buffer) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        double minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (BlockPos p : polygon) {
            minX = Math.min(minX, p.getX() + 0.5);
            maxX = Math.max(maxX, p.getX() + 0.5);
            minZ = Math.min(minZ, p.getZ() + 0.5);
            maxZ = Math.max(maxZ, p.getZ() + 0.5);
        }
        return x >= minX - buffer && x <= maxX + buffer
                && z >= minZ - buffer && z <= maxZ + buffer;
    }

    /** Найближча до (x, z) точка на межі полігона: {px, pz, відстань}. */
    public static double[] nearestPointOnPolygonXZ(double x, double z, List<BlockPos> polygon) {
        double bestDistSq = Double.MAX_VALUE;
        double bestX = x;
        double bestZ = z;

        for (int i = 0; i < polygon.size(); i++) {
            BlockPos a = polygon.get(i);
            BlockPos b = polygon.get((i + 1) % polygon.size());

            double ax = a.getX() + 0.5, az = a.getZ() + 0.5;
            double bx = b.getX() + 0.5, bz = b.getZ() + 0.5;
            double abx = bx - ax, abz = bz - az;
            double lenSq = abx * abx + abz * abz;

            double t = lenSq <= 1.0E-9 ? 0.0
                    : Math.max(0.0, Math.min(1.0, ((x - ax) * abx + (z - az) * abz) / lenSq));

            double qx = ax + abx * t;
            double qz = az + abz * t;
            double dSq = (x - qx) * (x - qx) + (z - qz) * (z - qz);

            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestX = qx;
                bestZ = qz;
            }
        }

        return new double[]{bestX, bestZ, Math.sqrt(bestDistSq)};
    }

    // ------------------------------------------------------------------
    // Прилягання нової території до сусідніх
    // ------------------------------------------------------------------

    /**
     * Робить межу нової території щільною до меж сусідніх: кожна вершина, що лежить від межі сусіда
     * не далі за snapDistance (усередині чи зовні), переноситься на цю межу, а між двома такими
     * сусідніми вершинами нова стіна повторює контур сусіда (додаються його вершини).
     * Вершини далі за snapDistance лишаються на місці, тож вільна частина території не змінюється.
     * Працює в площині XZ. Перенесені вершини зберігають висоту нової території, додані вершини сусіда - свою.
     *
     * @param points       вершини нової території в порядку обходу
     * @param neighbours   ефективні полігони інших територій
     * @param snapDistance на скільки блоків від межі сусіда вершина притягується до неї; 0 = вимкнено
     */
    public static List<BlockPos> snapToNeighbours(
            List<BlockPos> points,
            List<List<BlockPos>> neighbours,
            double snapDistance
    ) {
        List<BlockPos> result = new ArrayList<>(points);

        if (snapDistance <= 0.0 || result.size() < 3 || neighbours == null) {
            return result;
        }

        for (List<BlockPos> neighbour : neighbours) {
            if (neighbour == null || neighbour.size() < 3) {
                continue;
            }
            result = snapToOneNeighbour(result, neighbour, snapDistance);
        }

        List<BlockPos> cleaned = removeConsecutiveDuplicates(result);
        return cleaned.size() >= 3 ? cleaned : new ArrayList<>(points);
    }

    private static List<BlockPos> snapToOneNeighbour(List<BlockPos> poly, List<BlockPos> ring, double snap) {
        int size = poly.size();
        int m = ring.size();

        // cum[k] = довжина межі сусіда від його вершини 0 до вершини k; cum[m] = периметр
        double[] cum = new double[m + 1];
        for (int k = 0; k < m; k++) {
            BlockPos a = ring.get(k);
            BlockPos b = ring.get((k + 1) % m);
            cum[k + 1] = cum[k] + Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ());
        }
        double perimeter = cum[m];
        if (perimeter <= 1.0E-9) {
            return poly;
        }

        boolean[] near = new boolean[size];
        double[] arc = new double[size];
        BlockPos[] snapped = new BlockPos[size];
        boolean any = false;

        for (int i = 0; i < size; i++) {
            BlockPos p = poly.get(i);
            double[] hit = nearestOnRing(p.getX() + 0.5, p.getZ() + 0.5, ring, cum);

            if (hit[2] <= snap) {
                near[i] = true;
                arc[i] = hit[3];
                snapped[i] = new BlockPos((int) Math.floor(hit[0]), p.getY(), (int) Math.floor(hit[1]));
                any = true;
            }
        }

        if (!any) {
            return poly;
        }

        List<BlockPos> out = new ArrayList<>();

        for (int i = 0; i < size; i++) {
            int j = (i + 1) % size;
            out.add(near[i] ? snapped[i] : poly.get(i));

            if (near[i] && near[j]) {
                addRingVerticesBetween(out, ring, cum, perimeter, arc[i], arc[j], snapped[i], snapped[j], snap);
            }
        }

        return out;
    }

    /**
     * Додає вершини сусіда, що лежать на межі між двома точками, у напрямку, який коротший.
     * Якщо шлях межею набагато довший за пряму лінію між точками (точки на різних боках
     * сусіда), стіну не чіпаємо.
     */
    private static void addRingVerticesBetween(
            List<BlockPos> out,
            List<BlockPos> ring,
            double[] cum,
            double perimeter,
            double fromArc,
            double toArc,
            BlockPos from,
            BlockPos to,
            double snap
    ) {
        double forward = ((toArc - fromArc) % perimeter + perimeter) % perimeter;
        double backward = perimeter - forward;
        boolean goForward = forward <= backward;
        double pathLength = goForward ? forward : backward;

        double chord = Math.hypot(to.getX() - from.getX(), to.getZ() - from.getZ());
        if (pathLength <= 1.0E-6 || pathLength > chord * 2.0 + snap * 2.0) {
            return;
        }

        List<double[]> between = new ArrayList<>();
        for (int k = 0; k < ring.size(); k++) {
            double rel = goForward
                    ? ((cum[k] - fromArc) % perimeter + perimeter) % perimeter
                    : ((fromArc - cum[k]) % perimeter + perimeter) % perimeter;

            if (rel > 1.0E-6 && rel < pathLength - 1.0E-6) {
                between.add(new double[]{rel, k});
            }
        }

        between.sort(Comparator.comparingDouble(entry -> entry[0]));

        for (double[] entry : between) {
            BlockPos vertex = ring.get((int) entry[1]);
            // Висота сусіда: на його вершині вже стоїть якір, і новий полігон ділить його з сусідом
            out.add(vertex);
        }
    }

    /** Найближча точка на межі полігона: {x, z, відстань, довжина дуги від вершини 0}. */
    private static double[] nearestOnRing(double x, double z, List<BlockPos> ring, double[] cum) {
        int m = ring.size();
        double bestDistSq = Double.MAX_VALUE;
        double bestX = x;
        double bestZ = z;
        double bestArc = 0.0;

        for (int k = 0; k < m; k++) {
            BlockPos a = ring.get(k);
            BlockPos b = ring.get((k + 1) % m);

            double ax = a.getX() + 0.5, az = a.getZ() + 0.5;
            double bx = b.getX() + 0.5, bz = b.getZ() + 0.5;
            double abx = bx - ax, abz = bz - az;
            double lenSq = abx * abx + abz * abz;

            double t = lenSq <= 1.0E-9 ? 0.0
                    : Math.max(0.0, Math.min(1.0, ((x - ax) * abx + (z - az) * abz) / lenSq));

            double qx = ax + abx * t;
            double qz = az + abz * t;
            double dSq = (x - qx) * (x - qx) + (z - qz) * (z - qz);

            if (dSq < bestDistSq) {
                bestDistSq = dSq;
                bestX = qx;
                bestZ = qz;
                bestArc = cum[k] + t * Math.sqrt(lenSq);
            }
        }

        return new double[]{bestX, bestZ, Math.sqrt(bestDistSq), bestArc};
    }

    private static List<BlockPos> removeConsecutiveDuplicates(List<BlockPos> polygon) {
        List<BlockPos> result = new ArrayList<>();

        for (BlockPos p : polygon) {
            if (result.isEmpty() || !sameColumn(result.get(result.size() - 1), p)) {
                result.add(p);
            }
        }

        while (result.size() > 1 && sameColumn(result.get(0), result.get(result.size() - 1))) {
            result.remove(result.size() - 1);
        }

        return result;
    }

    private static boolean sameColumn(BlockPos a, BlockPos b) {
        return a.getX() == b.getX() && a.getZ() == b.getZ();
    }

    // ------------------------------------------------------------------
    // Перевірка перетину територій і вирівнювання стіни, що трохи наїхала на сусіда
    // ------------------------------------------------------------------

    /** Наскільки (блоків) стіна може заходити на сусіда, і це ще вважається дотиком, а не перетином. */
    public static final double TOUCH_TOLERANCE = 2.0;

    /**
     * Повний підбір межі нової території відносно сусідніх:
     * 1) вершини поблизу меж сусідів притягуються до них (snapToNeighbours);
     * 2) стіна, що трохи наїхала на сусіда (до maxDepth блоків), обходить його кутами по його межі;
     * 3) перевірка: території не повинні перетинатися.
     *
     * @return готові вершини або null, якщо територія лягає на територію сусіда і виправити це не можна
     */
    public static List<BlockPos> fitToNeighbours(List<BlockPos> points, List<List<BlockPos>> neighbours, double maxDepth) {
        List<BlockPos> result = snapToNeighbours(points, neighbours, maxDepth);

        if (neighbours == null) {
            return result;
        }

        for (List<BlockPos> ring : neighbours) {
            if (ring == null || ring.size() < 3) {
                continue;
            }

            result = levelEncroachment(result, ring, maxDepth);
            if (result == null) {
                return null;
            }
        }

        for (List<BlockPos> ring : neighbours) {
            if (ring != null && ring.size() >= 3 && overlapDepthXZ(result, ring) > TOUCH_TOLERANCE) {
                return null;
            }
        }

        return result;
    }

    /**
     * Ділянки стін, що заходять у сусіда на глибину від TOUCH_TOLERANCE до maxDepth, замінюються
     * шляхом по межі сусіда (додаються його кути). Глибше за maxDepth, або коли вершина сама
     * всередині сусіда, повертає null (виправити автоматично не можна).
     */
    private static List<BlockPos> levelEncroachment(List<BlockPos> poly, List<BlockPos> ring, double maxDepth) {
        int m = ring.size();
        double[] cum = cumulativeLengths(ring);
        double perimeter = cum[m];

        if (perimeter <= 1.0E-9) {
            return poly;
        }

        int size = poly.size();
        List<BlockPos> out = new ArrayList<>();

        for (int i = 0; i < size; i++) {
            BlockPos a = poly.get(i);
            BlockPos b = poly.get((i + 1) % size);
            out.add(a);

            double ax = a.getX() + 0.5, az = a.getZ() + 0.5;
            double bx = b.getX() + 0.5, bz = b.getZ() + 0.5;
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(bx - ax, bz - az)));

            int runStart = -1;
            double runMax = 0.0;

            for (int k = 0; k <= steps; k++) {
                double t = (double) k / steps;
                double depth = depthInside(ax + (bx - ax) * t, az + (bz - az) * t, ring);
                boolean inside = depth > TOUCH_TOLERANCE;

                if (inside) {
                    if (runStart < 0) {
                        runStart = k;
                    }
                    runMax = Math.max(runMax, depth);
                }

                if (runStart >= 0 && (!inside || k == steps)) {
                    int runEnd = inside ? k : k - 1;

                    if (runMax > maxDepth || runStart == 0 || runEnd == steps) {
                        return null;
                    }

                    double te = (double) (runStart - 1) / steps;
                    double tx = (double) (runEnd + 1) / steps;
                    double[] entryHit = nearestOnRing(ax + (bx - ax) * te, az + (bz - az) * te, ring, cum);
                    double[] exitHit = nearestOnRing(ax + (bx - ax) * tx, az + (bz - az) * tx, ring, cum);

                    BlockPos entry = new BlockPos((int) Math.floor(entryHit[0]), a.getY(), (int) Math.floor(entryHit[1]));
                    BlockPos exit = new BlockPos((int) Math.floor(exitHit[0]), a.getY(), (int) Math.floor(exitHit[1]));

                    out.add(entry);
                    addRingVerticesBetween(out, ring, cum, perimeter, entryHit[3], exitHit[3], entry, exit, maxDepth);
                    out.add(exit);

                    runStart = -1;
                    runMax = 0.0;
                }
            }
        }

        List<BlockPos> cleaned = removeConsecutiveDuplicates(out);
        return cleaned.size() >= 3 ? cleaned : null;
    }

    /**
     * Наскільки глибоко (блоків) один полігон заходить у другий. 0 = лише торкаються або не перетинаються.
     * Перевіряються межі обох полігонів і по одній внутрішній точці (для збігу або повного вкладення).
     */
    public static double overlapDepthXZ(List<BlockPos> a, List<BlockPos> b) {
        if (!boundingBoxesOverlap(a, b)) {
            return 0.0;
        }

        double depth = Math.max(boundaryDepthInside(a, b), boundaryDepthInside(b, a));

        double[] insideA = interiorPoint(a);
        if (insideA != null) {
            depth = Math.max(depth, depthInside(insideA[0], insideA[1], b));
        }

        double[] insideB = interiorPoint(b);
        if (insideB != null) {
            depth = Math.max(depth, depthInside(insideB[0], insideB[1], a));
        }

        return depth;
    }

    /** Найкоротша відстань між двома полігонами в блоках; 0, якщо вони перетинаються або один у другому. */
    public static double minDistanceBetweenPolygonsXZ(List<BlockPos> a, List<BlockPos> b) {
        int n = a.size();
        int m = b.size();

        for (int i = 0; i < n; i++) {
            BlockPos a1 = a.get(i);
            BlockPos a2 = a.get((i + 1) % n);

            for (int j = 0; j < m; j++) {
                BlockPos b1 = b.get(j);
                BlockPos b2 = b.get((j + 1) % m);

                if (segmentsIntersect(a1, a2, b1, b2)) {
                    return 0.0;
                }
            }
        }

        if (isPointInsidePolygonXZ(a.get(0).getX() + 0.5, a.get(0).getZ() + 0.5, b)
                || isPointInsidePolygonXZ(b.get(0).getX() + 0.5, b.get(0).getZ() + 0.5, a)) {
            return 0.0;
        }

        double min = Double.MAX_VALUE;

        for (BlockPos p : a) {
            min = Math.min(min, minDistanceToPolygonEdgesXZ(p.getX() + 0.5, p.getZ() + 0.5, b));
        }
        for (BlockPos p : b) {
            min = Math.min(min, minDistanceToPolygonEdgesXZ(p.getX() + 0.5, p.getZ() + 0.5, a));
        }

        return min;
    }

    private static double[] cumulativeLengths(List<BlockPos> ring) {
        int m = ring.size();
        double[] cum = new double[m + 1];

        for (int k = 0; k < m; k++) {
            BlockPos a = ring.get(k);
            BlockPos b = ring.get((k + 1) % m);
            cum[k + 1] = cum[k] + Math.hypot(b.getX() - a.getX(), b.getZ() - a.getZ());
        }

        return cum;
    }

    /** Глибина точки всередині полігона (відстань до межі); 0, якщо точка зовні. */
    private static double depthInside(double x, double z, List<BlockPos> polygon) {
        return isPointInsidePolygonXZ(x, z, polygon)
                ? minDistanceToPolygonEdgesXZ(x, z, polygon)
                : 0.0;
    }

    /** Найбільша глибина, на яку межа полігона a заходить у полігон b (крок вибірки 1 блок). */
    private static double boundaryDepthInside(List<BlockPos> a, List<BlockPos> b) {
        double max = 0.0;
        int n = a.size();

        for (int i = 0; i < n; i++) {
            BlockPos p = a.get(i);
            BlockPos q = a.get((i + 1) % n);

            double px = p.getX() + 0.5, pz = p.getZ() + 0.5;
            double qx = q.getX() + 0.5, qz = q.getZ() + 0.5;
            int steps = Math.max(1, (int) Math.ceil(Math.hypot(qx - px, qz - pz)));

            for (int k = 0; k <= steps; k++) {
                double t = (double) k / steps;
                max = Math.max(max, depthInside(px + (qx - px) * t, pz + (qz - pz) * t, b));
            }
        }

        return max;
    }

    /** Точка всередині полігона (середина найширшого проміжку на горизонталі через його центр) або null. */
    private static double[] interiorPoint(List<BlockPos> polygon) {
        double minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;

        for (BlockPos p : polygon) {
            minZ = Math.min(minZ, p.getZ() + 0.5);
            maxZ = Math.max(maxZ, p.getZ() + 0.5);
        }

        double z = (minZ + maxZ) / 2.0 + 0.137;
        List<Double> xs = new ArrayList<>();
        int size = polygon.size();

        for (int i = 0, j = size - 1; i < size; j = i++) {
            double zi = polygon.get(i).getZ() + 0.5;
            double zj = polygon.get(j).getZ() + 0.5;

            if ((zi > z) != (zj > z)) {
                double xi = polygon.get(i).getX() + 0.5;
                double xj = polygon.get(j).getX() + 0.5;
                xs.add(xi + (z - zi) * (xj - xi) / (zj - zi));
            }
        }

        xs.sort(Double::compare);

        double bestWidth = 0.0;
        double bestX = Double.NaN;

        for (int i = 0; i + 1 < xs.size(); i += 2) {
            double width = xs.get(i + 1) - xs.get(i);
            if (width > bestWidth) {
                bestWidth = width;
                bestX = (xs.get(i) + xs.get(i + 1)) / 2.0;
            }
        }

        return Double.isNaN(bestX) ? null : new double[]{bestX, z};
    }

    private static boolean boundingBoxesOverlap(List<BlockPos> a, List<BlockPos> b) {
        int aMinX = Integer.MAX_VALUE, aMaxX = Integer.MIN_VALUE, aMinZ = Integer.MAX_VALUE, aMaxZ = Integer.MIN_VALUE;
        int bMinX = Integer.MAX_VALUE, bMaxX = Integer.MIN_VALUE, bMinZ = Integer.MAX_VALUE, bMaxZ = Integer.MIN_VALUE;

        for (BlockPos p : a) {
            aMinX = Math.min(aMinX, p.getX());
            aMaxX = Math.max(aMaxX, p.getX());
            aMinZ = Math.min(aMinZ, p.getZ());
            aMaxZ = Math.max(aMaxZ, p.getZ());
        }
        for (BlockPos p : b) {
            bMinX = Math.min(bMinX, p.getX());
            bMaxX = Math.max(bMaxX, p.getX());
            bMinZ = Math.min(bMinZ, p.getZ());
            bMaxZ = Math.max(bMaxZ, p.getZ());
        }

        return aMinX <= bMaxX && bMinX <= aMaxX && aMinZ <= bMaxZ && bMinZ <= aMaxZ;
    }

    /** Відрізки a1-a2 і b1-b2 перетинаються або торкаються (площина XZ). */
    private static boolean segmentsIntersect(BlockPos a1, BlockPos a2, BlockPos b1, BlockPos b2) {
        long d1 = cross(b1, b2, a1);
        long d2 = cross(b1, b2, a2);
        long d3 = cross(a1, a2, b1);
        long d4 = cross(a1, a2, b2);

        if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) {
            return true;
        }

        return (d1 == 0 && onSegment(b1, b2, a1))
                || (d2 == 0 && onSegment(b1, b2, a2))
                || (d3 == 0 && onSegment(a1, a2, b1))
                || (d4 == 0 && onSegment(a1, a2, b2));
    }

    private static long cross(BlockPos a, BlockPos b, BlockPos c) {
        return (long) (b.getX() - a.getX()) * (c.getZ() - a.getZ())
                - (long) (b.getZ() - a.getZ()) * (c.getX() - a.getX());
    }

    private static boolean onSegment(BlockPos a, BlockPos b, BlockPos p) {
        return Math.min(a.getX(), b.getX()) <= p.getX() && p.getX() <= Math.max(a.getX(), b.getX())
                && Math.min(a.getZ(), b.getZ()) <= p.getZ() && p.getZ() <= Math.max(a.getZ(), b.getZ());
    }
}
