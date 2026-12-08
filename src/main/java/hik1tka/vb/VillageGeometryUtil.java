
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
}
