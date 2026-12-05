
package hik1tka.vb;

import net.minecraft.util.math.BlockPos;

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
}
