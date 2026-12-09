package hik1tka.vb.geometry;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Булеві операції над областями в площині XZ. Без залежностей від Minecraft.
 *
 * <p>Область - це набір кілець, у яких внутрішність лежить ЗЛІВА від напрямку обходу:
 * зовнішні межі йдуть проти годинникової стрілки (площа &gt; 0), "дірки" - за годинниковою (площа &lt; 0).
 * Координати x, z - горизонтальні, y - висота (NaN = невідома, її потім підставляє {@link TerritoryClipper}).
 */
public final class PolygonOps {

    private PolygonOps() {
    }

    /** Точки ближче за це вважаються однією вершиною. */
    private static final double EPS = 1.0E-6;

    /** Кільця з меншою площею після віднімання вважаються сміттям. */
    private static final double MIN_RING_AREA = 1.0E-3;

    public record P(double x, double y, double z) {
    }

    public record Component(List<P> outer, List<List<P>> holes) {
        public double area() {
            double area = Math.abs(signedArea(outer));
            for (List<P> hole : holes) {
                area -= Math.abs(signedArea(hole));
            }
            return area;
        }
    }

    // ------------------------------------------------------------------
    // Прості утиліти
    // ------------------------------------------------------------------

    public static double signedArea(List<P> ring) {
        double sum = 0.0;
        int n = ring.size();
        for (int i = 0; i < n; i++) {
            P a = ring.get(i);
            P b = ring.get((i + 1) % n);
            sum += a.x() * b.z() - b.x() * a.z();
        }
        return sum / 2.0;
    }

    /** Кільце з потрібним напрямком обходу (ccw: площа &gt; 0). Повертає той самий список, якщо реверс не потрібен. */
    public static List<P> oriented(List<P> ring, boolean ccw) {
        boolean isCcw = signedArea(ring) > 0.0;
        if (isCcw == ccw) {
            return ring;
        }
        List<P> reversed = new ArrayList<>(ring);
        java.util.Collections.reverse(reversed);
        return reversed;
    }

    /** Парно-непарне правило по всіх кільцях області. */
    public static boolean pointInRings(double x, double z, List<List<P>> rings) {
        boolean inside = false;

        for (List<P> ring : rings) {
            int n = ring.size();
            for (int i = 0, j = n - 1; i < n; j = i++) {
                double xi = ring.get(i).x(), zi = ring.get(i).z();
                double xj = ring.get(j).x(), zj = ring.get(j).z();

                if ((zi > z) != (zj > z)) {
                    double ix = xi + (z - zi) * (xj - xi) / (zj - zi);
                    if (x < ix) {
                        inside = !inside;
                    }
                }
            }
        }

        return inside;
    }

    public static double[] bounds(List<List<P>> rings) {
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
        double maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;

        for (List<P> ring : rings) {
            for (P p : ring) {
                minX = Math.min(minX, p.x());
                maxX = Math.max(maxX, p.x());
                minZ = Math.min(minZ, p.z());
                maxZ = Math.max(maxZ, p.z());
            }
        }

        return new double[]{minX, minZ, maxX, maxZ};
    }

    public static boolean boundsOverlap(double[] a, double[] b, double margin) {
        return a[0] <= b[2] + margin && b[0] <= a[2] + margin
                && a[1] <= b[3] + margin && b[1] <= a[3] + margin;
    }

    // ------------------------------------------------------------------
    // Пул вершин: точки, що збігаються з точністю EPS, отримують один номер
    // ------------------------------------------------------------------

    private static final class Pool {
        final List<P> points = new ArrayList<>();
        private final Map<Long, List<Integer>> grid = new HashMap<>();

        private static long key(long cx, long cz) {
            return cx * 1_000_003L + cz;
        }

        int id(P p) {
            long cx = (long) Math.floor(p.x() * 100.0);
            long cz = (long) Math.floor(p.z() * 100.0);

            for (long dx = -1; dx <= 1; dx++) {
                for (long dz = -1; dz <= 1; dz++) {
                    List<Integer> bucket = grid.get(key(cx + dx, cz + dz));
                    if (bucket == null) {
                        continue;
                    }
                    for (int index : bucket) {
                        P q = points.get(index);
                        if (Math.abs(q.x() - p.x()) <= EPS && Math.abs(q.z() - p.z()) <= EPS) {
                            if (Double.isNaN(q.y()) && !Double.isNaN(p.y())) {
                                points.set(index, new P(q.x(), p.y(), q.z()));
                            }
                            return index;
                        }
                    }
                }
            }

            int index = points.size();
            points.add(p);
            grid.computeIfAbsent(key(cx, cz), k -> new ArrayList<>(2)).add(index);
            return index;
        }
    }

    // ------------------------------------------------------------------
    // Різниця областей: subject \ clip
    // ------------------------------------------------------------------

    /**
     * Віднімає область clip від області subject. Обидві задані орієнтованими кільцями (див. опис класу).
     * Результат - орієнтовані кільця: зовнішні межі (площа &gt; 0) і дірки (площа &lt; 0). Порожній список = нічого не лишилось.
     *
     * <p>Метод: усі ребра розрізаються в точках перетину, кожен відрізок класифікується
     * (всередині / зовні / збігається з ребром іншої області), лишаються ті, що є межею різниці,
     * і з них збираються кільця. Збіг ребер ловиться точно (по номерах вершин), тому
     * "територія впритик до сусідньої" не дає сміття.
     */
    public static List<List<P>> difference(List<List<P>> subject, List<List<P>> clip) {
        if (subject.isEmpty()) {
            return new ArrayList<>();
        }
        if (clip.isEmpty() || !boundsOverlap(bounds(subject), bounds(clip), EPS)) {
            return subject;
        }

        Pool pool = new Pool();
        List<int[]> sEdges = collectEdges(subject, pool);
        List<int[]> cEdges = collectEdges(clip, pool);

        @SuppressWarnings("unchecked")
        List<double[]>[] sSplits = new List[sEdges.size()];
        @SuppressWarnings("unchecked")
        List<double[]>[] cSplits = new List[cEdges.size()];

        findIntersections(pool, sEdges, cEdges, sSplits, cSplits);

        List<int[]> sSub = subdivide(sEdges, sSplits);
        List<int[]> cSub = subdivide(cEdges, cSplits);

        Map<Long, Integer> sDirected = directedMap(sSub);
        Map<Long, Integer> cDirected = directedMap(cSub);

        List<int[]> kept = new ArrayList<>();

        for (int[] edge : sSub) {
            Integer other = cDirected.get(undirectedKey(edge[0], edge[1]));

            if (other != null) {
                // Ребро збігається з ребром clip: лишається, лише якщо внутрішності по різні боки
                if (other != edge[0]) {
                    kept.add(edge);
                }
                continue;
            }

            if (!pointInRings(midX(pool, edge), midZ(pool, edge), clip)) {
                kept.add(edge);
            }
        }

        for (int[] edge : cSub) {
            if (sDirected.containsKey(undirectedKey(edge[0], edge[1]))) {
                continue;
            }

            if (pointInRings(midX(pool, edge), midZ(pool, edge), subject)) {
                kept.add(new int[]{edge[1], edge[0]});
            }
        }

        return assemble(pool, kept);
    }

    private static double midX(Pool pool, int[] edge) {
        return (pool.points.get(edge[0]).x() + pool.points.get(edge[1]).x()) / 2.0;
    }

    private static double midZ(Pool pool, int[] edge) {
        return (pool.points.get(edge[0]).z() + pool.points.get(edge[1]).z()) / 2.0;
    }

    private static long undirectedKey(int a, int b) {
        int lo = Math.min(a, b);
        int hi = Math.max(a, b);
        return ((long) lo << 32) | (hi & 0xFFFFFFFFL);
    }

    /** undirectedKey -> номер початкової вершини ребра. */
    private static Map<Long, Integer> directedMap(List<int[]> edges) {
        Map<Long, Integer> map = new HashMap<>();
        for (int[] edge : edges) {
            map.put(undirectedKey(edge[0], edge[1]), edge[0]);
        }
        return map;
    }

    private static List<int[]> collectEdges(List<List<P>> rings, Pool pool) {
        List<int[]> edges = new ArrayList<>();

        for (List<P> ring : rings) {
            int n = ring.size();
            if (n < 3) {
                continue;
            }

            int[] ids = new int[n];
            for (int i = 0; i < n; i++) {
                ids[i] = pool.id(ring.get(i));
            }

            for (int i = 0; i < n; i++) {
                int a = ids[i];
                int b = ids[(i + 1) % n];
                if (a != b) {
                    edges.add(new int[]{a, b});
                }
            }
        }

        return edges;
    }

    private static void addSplit(List<double[]>[] splits, int index, double t, int id) {
        if (splits[index] == null) {
            splits[index] = new ArrayList<>(2);
        }
        splits[index].add(new double[]{t, id});
    }

    private static void findIntersections(
            Pool pool,
            List<int[]> sEdges,
            List<int[]> cEdges,
            List<double[]>[] sSplits,
            List<double[]>[] cSplits
    ) {
        // Координати зафіксовані заздалегідь: пул може змінити лише y (NaN -> число)
        int ns = sEdges.size();
        int nc = cEdges.size();

        double[][] sc = new double[ns][];
        double[][] cc = new double[nc][];
        for (int i = 0; i < ns; i++) {
            sc[i] = coords(pool, sEdges.get(i));
        }
        for (int j = 0; j < nc; j++) {
            cc[j] = coords(pool, cEdges.get(j));
        }

        for (int i = 0; i < ns; i++) {
            double[] s = sc[i];
            double sMinX = Math.min(s[0], s[2]) - EPS, sMaxX = Math.max(s[0], s[2]) + EPS;
            double sMinZ = Math.min(s[1], s[3]) - EPS, sMaxZ = Math.max(s[1], s[3]) + EPS;

            double rx = s[2] - s[0];
            double rz = s[3] - s[1];
            double rLen = Math.hypot(rx, rz);
            if (rLen <= EPS) {
                continue;
            }

            for (int j = 0; j < nc; j++) {
                double[] c = cc[j];

                if (Math.max(c[0], c[2]) < sMinX || Math.min(c[0], c[2]) > sMaxX
                        || Math.max(c[1], c[3]) < sMinZ || Math.min(c[1], c[3]) > sMaxZ) {
                    continue;
                }

                double sx = c[2] - c[0];
                double sz = c[3] - c[1];
                double sLen = Math.hypot(sx, sz);
                if (sLen <= EPS) {
                    continue;
                }

                double denom = rx * sz - rz * sx;
                double qpx = c[0] - s[0];
                double qpz = c[1] - s[1];

                if (Math.abs(denom) > 1.0E-12 * rLen * sLen) {
                    double t = (qpx * sz - qpz * sx) / denom;
                    double u = (qpx * rz - qpz * rx) / denom;
                    double tEps = EPS / rLen;
                    double uEps = EPS / sLen;

                    if (t >= -tEps && t <= 1.0 + tEps && u >= -uEps && u <= 1.0 + uEps) {
                        double tc = Math.max(0.0, Math.min(1.0, t));
                        double uc = Math.max(0.0, Math.min(1.0, u));

                        double sy = lerpY(pool.points.get(sEdges.get(i)[0]).y(), pool.points.get(sEdges.get(i)[1]).y(), tc);
                        int id = pool.id(new P(s[0] + rx * tc, sy, s[1] + rz * tc));

                        addSplitIfInterior(sSplits, i, tc, id, sEdges.get(i));
                        addSplitIfInterior(cSplits, j, uc, id, cEdges.get(j));
                    }
                } else if (Math.abs(qpx * rz - qpz * rx) / rLen <= EPS) {
                    // Паралельні й лежать на одній прямій: ріжемо кожне ребро кінцями іншого
                    for (int end = 0; end < 2; end++) {
                        int cid = cEdges.get(j)[end];
                        double px = pool.points.get(cid).x();
                        double pz = pool.points.get(cid).z();
                        double t = ((px - s[0]) * rx + (pz - s[1]) * rz) / (rLen * rLen);
                        addSplitIfInterior(sSplits, i, t, cid, sEdges.get(i), EPS / rLen);
                    }
                    for (int end = 0; end < 2; end++) {
                        int sid = sEdges.get(i)[end];
                        double px = pool.points.get(sid).x();
                        double pz = pool.points.get(sid).z();
                        double u = ((px - c[0]) * sx + (pz - c[1]) * sz) / (sLen * sLen);
                        addSplitIfInterior(cSplits, j, u, sid, cEdges.get(j), EPS / sLen);
                    }
                }
            }
        }
    }

    private static void addSplitIfInterior(List<double[]>[] splits, int index, double t, int id, int[] edge) {
        addSplitIfInterior(splits, index, t, id, edge, 0.0);
    }

    private static void addSplitIfInterior(List<double[]>[] splits, int index, double t, int id, int[] edge, double tEps) {
        if (id == edge[0] || id == edge[1]) {
            return;
        }
        if (t <= tEps || t >= 1.0 - tEps) {
            return;
        }
        addSplit(splits, index, t, id);
    }

    private static double[] coords(Pool pool, int[] edge) {
        P a = pool.points.get(edge[0]);
        P b = pool.points.get(edge[1]);
        return new double[]{a.x(), a.z(), b.x(), b.z()};
    }

    private static double lerpY(double a, double b, double t) {
        if (Double.isNaN(a)) {
            return b;
        }
        if (Double.isNaN(b)) {
            return a;
        }
        return a + (b - a) * t;
    }

    private static List<int[]> subdivide(List<int[]> edges, List<double[]>[] splits) {
        List<int[]> result = new ArrayList<>(edges.size());

        for (int i = 0; i < edges.size(); i++) {
            int[] edge = edges.get(i);
            List<double[]> list = splits[i];

            if (list == null) {
                result.add(edge);
                continue;
            }

            list.sort(Comparator.comparingDouble(entry -> entry[0]));

            int prev = edge[0];
            for (double[] entry : list) {
                int id = (int) entry[1];
                if (id == prev || id == edge[1]) {
                    continue;
                }
                result.add(new int[]{prev, id});
                prev = id;
            }

            if (prev != edge[1]) {
                result.add(new int[]{prev, edge[1]});
            }
        }

        return result;
    }

    /** Збирає кілька відрізків у замкнені кільця; на дотиках кілець завжди повертає "найлівіше". */
    private static List<List<P>> assemble(Pool pool, List<int[]> kept) {
        // Пари протилежних ребер скасовують одна одну (нульова ширина)
        Set<Long> directed = new HashSet<>();
        for (int[] edge : kept) {
            directed.add(((long) edge[0] << 32) | (edge[1] & 0xFFFFFFFFL));
        }

        List<int[]> edges = new ArrayList<>(kept.size());
        for (int[] edge : kept) {
            long reverse = ((long) edge[1] << 32) | (edge[0] & 0xFFFFFFFFL);
            if (!directed.contains(reverse)) {
                edges.add(edge);
            }
        }

        Map<Integer, List<Integer>> outgoing = new HashMap<>();
        for (int i = 0; i < edges.size(); i++) {
            outgoing.computeIfAbsent(edges.get(i)[0], k -> new ArrayList<>(2)).add(i);
        }

        boolean[] used = new boolean[edges.size()];
        List<List<P>> rings = new ArrayList<>();

        for (int start = 0; start < edges.size(); start++) {
            if (used[start]) {
                continue;
            }

            int startVertex = edges.get(start)[0];
            List<Integer> chain = new ArrayList<>();
            int current = start;
            boolean closed = false;

            while (true) {
                used[current] = true;
                chain.add(edges.get(current)[0]);

                int vertex = edges.get(current)[1];
                if (vertex == startVertex) {
                    closed = true;
                    break;
                }

                int next = pickNext(pool, edges, outgoing.get(vertex), used, current);
                if (next < 0) {
                    break;
                }
                current = next;
            }

            if (!closed || chain.size() < 3) {
                continue;
            }

            List<P> ring = new ArrayList<>(chain.size());
            for (int id : chain) {
                ring.add(pool.points.get(id));
            }

            if (Math.abs(signedArea(ring)) >= MIN_RING_AREA) {
                rings.add(ring);
            }
        }

        return rings;
    }

    private static int pickNext(Pool pool, List<int[]> edges, List<Integer> candidates, boolean[] used, int current) {
        if (candidates == null) {
            return -1;
        }

        P from = pool.points.get(edges.get(current)[0]);
        P to = pool.points.get(edges.get(current)[1]);
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();

        int best = -1;
        double bestAngle = -Double.MAX_VALUE;

        for (int index : candidates) {
            if (used[index]) {
                continue;
            }

            P next = pool.points.get(edges.get(index)[1]);
            double ex = next.x() - to.x();
            double ez = next.z() - to.z();
            double angle = Math.atan2(dx * ez - dz * ex, dx * ex + dz * ez);

            if (angle > bestAngle) {
                bestAngle = angle;
                best = index;
            }
        }

        return best;
    }

    // ------------------------------------------------------------------
    // Зв'язні частини: зовнішня межа + її дірки
    // ------------------------------------------------------------------

    public static List<Component> components(List<List<P>> rings) {
        List<List<P>> outers = new ArrayList<>();
        List<List<P>> holes = new ArrayList<>();

        for (List<P> ring : rings) {
            if (signedArea(ring) > 0.0) {
                outers.add(ring);
            } else {
                holes.add(ring);
            }
        }

        List<List<List<P>>> holesOf = new ArrayList<>();
        for (int i = 0; i < outers.size(); i++) {
            holesOf.add(new ArrayList<>());
        }

        for (List<P> hole : holes) {
            int owner = -1;
            double ownerArea = Double.MAX_VALUE;

            for (int i = 0; i < outers.size(); i++) {
                double area = signedArea(outers.get(i));
                if (area < ownerArea && ringInside(hole, outers.get(i))) {
                    owner = i;
                    ownerArea = area;
                }
            }

            if (owner >= 0) {
                holesOf.get(owner).add(hole);
            }
        }

        List<Component> result = new ArrayList<>();
        for (int i = 0; i < outers.size(); i++) {
            result.add(new Component(outers.get(i), holesOf.get(i)));
        }
        return result;
    }

    /** Кільце лежить усередині outer: перевіряємо вершину, що не лежить на межі outer. */
    private static boolean ringInside(List<P> ring, List<P> outer) {
        List<List<P>> single = List.of(outer);

        for (P p : ring) {
            if (distanceToRing(p.x(), p.z(), outer) > 1.0E-4) {
                return pointInRings(p.x(), p.z(), single);
            }
        }

        return false;
    }

    public static double distanceToRing(double x, double z, List<P> ring) {
        double best = Double.MAX_VALUE;
        int n = ring.size();

        for (int i = 0; i < n; i++) {
            P a = ring.get(i);
            P b = ring.get((i + 1) % n);
            best = Math.min(best, distanceToSegment(x, z, a.x(), a.z(), b.x(), b.z()));
        }

        return best;
    }

    public static double distanceToSegment(double px, double pz, double ax, double az, double bx, double bz) {
        double abx = bx - ax;
        double abz = bz - az;
        double lenSq = abx * abx + abz * abz;

        double t = lenSq <= 1.0E-12 ? 0.0 : ((px - ax) * abx + (pz - az) * abz) / lenSq;
        t = Math.max(0.0, Math.min(1.0, t));

        return Math.hypot(px - (ax + abx * t), pz - (az + abz * t));
    }

    // ------------------------------------------------------------------
    // Зона виключення навколо чужої території: полігон + прямокутники вздовж ребер + віяла на кутах
    // ------------------------------------------------------------------

    /**
     * Розбиває "територію + r блоків навколо неї" на опуклі шматки, які можна віднімати по одному:
     * сам полігон, по прямокутнику на кожне ребро і по віялу на кожному опуклому куті.
     * Віяло замінює дугу ламаною, описаною навколо кола (кроком не більше arcStepDeg), тому відстань
     * до території ніде не менша за r (на кутах трохи більша, не більше ніж на r*(1/cos(arcStep/2)-1)).
     * Пласка стіна прямокутника й перша сторона віяла лежать на одній прямій, тож шва на межі немає.
     * Висота нових вершин - NaN.
     *
     * @param ring кільце проти годинникової стрілки (площа &gt; 0)
     */
    public static List<List<P>> exclusionPieces(List<P> ring, double r, double arcStepDeg) {
        List<List<P>> pieces = new ArrayList<>();
        int n = ring.size();
        pieces.add(new ArrayList<>(ring));

        double[][] dir = new double[n][];
        for (int i = 0; i < n; i++) {
            P a = ring.get(i);
            P b = ring.get((i + 1) % n);
            double dx = b.x() - a.x();
            double dz = b.z() - a.z();
            double len = Math.hypot(dx, dz);
            dir[i] = len <= EPS ? new double[]{0.0, 0.0} : new double[]{dx / len, dz / len};
        }

        for (int i = 0; i < n; i++) {
            if (dir[i][0] == 0.0 && dir[i][1] == 0.0) {
                continue;
            }

            P a = ring.get(i);
            P b = ring.get((i + 1) % n);
            double nx = dir[i][1];
            double nz = -dir[i][0];

            List<P> rect = new ArrayList<>(4);
            rect.add(a);
            rect.add(new P(a.x() + nx * r, Double.NaN, a.z() + nz * r));
            rect.add(new P(b.x() + nx * r, Double.NaN, b.z() + nz * r));
            rect.add(b);
            pieces.add(rect);
        }

        double step = Math.toRadians(arcStepDeg);

        for (int i = 0; i < n; i++) {
            int prev = (i - 1 + n) % n;
            double[] d0 = dir[prev];
            double[] d1 = dir[i];
            if ((d0[0] == 0.0 && d0[1] == 0.0) || (d1[0] == 0.0 && d1[1] == 0.0)) {
                continue;
            }

            double cross = d0[0] * d1[1] - d0[1] * d1[0];
            double dot = d0[0] * d1[0] + d0[1] * d1[1];
            double phi = Math.atan2(cross, dot);

            // Лише опуклі кути (поворот ліворуч); майже пряму лінію теж пропускаємо
            if (phi <= 1.0E-4) {
                continue;
            }

            P v = ring.get(i);
            double a0 = Math.atan2(-d0[0], d0[1]);
            int m = Math.max(1, (int) Math.ceil(phi / step - 1.0E-9));
            double half = phi / (2.0 * m);
            double reach = r / Math.cos(half);

            List<P> fan = new ArrayList<>(m + 3);
            fan.add(v);
            fan.add(new P(v.x() + d0[1] * r, Double.NaN, v.z() - d0[0] * r));

            for (int k = 1; k <= m; k++) {
                double angle = a0 + (2 * k - 1) * half;
                fan.add(new P(v.x() + Math.cos(angle) * reach, Double.NaN, v.z() + Math.sin(angle) * reach));
            }

            fan.add(new P(v.x() + d1[1] * r, Double.NaN, v.z() - d1[0] * r));
            pieces.add(fan);
        }

        return pieces;
    }

    // ------------------------------------------------------------------
    // Самоперетин кільця (лише справжні перетини, дотики не рахуємо)
    // ------------------------------------------------------------------

    public static boolean selfIntersects(List<P> ring) {
        int n = ring.size();

        for (int i = 0; i < n; i++) {
            P a1 = ring.get(i);
            P a2 = ring.get((i + 1) % n);

            for (int j = i + 1; j < n; j++) {
                // Сусідні ребра мають спільну вершину
                if (j == i + 1 || (i == 0 && j == n - 1)) {
                    continue;
                }

                P b1 = ring.get(j);
                P b2 = ring.get((j + 1) % n);

                if (properlyCross(a1, a2, b1, b2)) {
                    return true;
                }
            }
        }

        return false;
    }

    public static boolean ringsCross(List<P> a, List<P> b) {
        int n = a.size();
        int m = b.size();

        for (int i = 0; i < n; i++) {
            for (int j = 0; j < m; j++) {
                if (properlyCross(a.get(i), a.get((i + 1) % n), b.get(j), b.get((j + 1) % m))) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean properlyCross(P a1, P a2, P b1, P b2) {
        double d1 = cross(b1, b2, a1);
        double d2 = cross(b1, b2, a2);
        double d3 = cross(a1, a2, b1);
        double d4 = cross(a1, a2, b2);

        return ((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0))
                && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0));
    }

    private static double cross(P a, P b, P c) {
        return (b.x() - a.x()) * (c.z() - a.z()) - (b.z() - a.z()) * (c.x() - a.x());
    }
}
