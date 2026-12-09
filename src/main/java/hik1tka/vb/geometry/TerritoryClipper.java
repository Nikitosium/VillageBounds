package hik1tka.vb.geometry;

import hik1tka.vb.geometry.PolygonOps.Component;
import hik1tka.vb.geometry.PolygonOps.P;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Підбір межі нової (або зміненої) території відносно вже існуючих. Без залежностей від Minecraft.
 *
 * <ul>
 *   <li>Території того самого власника: нова вирізається з усіх старих, тож вона лягає впритик по їхніх межах
 *       (кути старих територій стають її вершинами), скільки б їх не було поруч. Повністю всередині старої =
 *       не створюється. Якщо стара лежить усередині нової, у новій утворюється дірка за формою старої.</li>
 *   <li>Території інших власників: від них відступаємо на {@code exclusionRadius} блоків. Стіна, що заходить у цю
 *       зону, замінюється новими вершинами на межі зони (вони повторюють її контур), доки територія не опиниться
 *       далі за радіус.</li>
 * </ul>
 */
public final class TerritoryClipper {

    private TerritoryClipper() {
    }

    public enum Status {
        OK,
        /** Нова територія повністю накрита територіями цього ж власника. */
        INSIDE_OWN,
        /** Від нової території нічого не лишилось після відступу від чужих. */
        TOO_CLOSE_TO_FOREIGN,
        /** Межі самі себе перетинають, або геометрію не вдалося підібрати. */
        INVALID,
        /** Вийшла б дірка (анклав), а анклави поки вимкнені (ALLOW_HOLES). */
        HOLE
    }

    /** Анклави (дірки всередині території) поки вимкнені: true повертає старіша-територія-всередині-нової = дірка. */
    public static final boolean ALLOW_HOLES = false;

    public record Outcome(Status status, List<P> outer, List<List<P>> holes) {
        public boolean ok() {
            return status == Status.OK;
        }

        static Outcome fail(Status status) {
            return new Outcome(status, List.of(), List.of());
        }
    }

    /** Запас на округлення вершин до цілих блоків, щоб відстань до чужого не вийшла меншою за радіус. */
    private static final double ROUNDING_MARGIN = 1.0;

    /** Максимальний кут однієї сторони ламаної замість дуги навколо кута чужої території. */
    private static final double ARC_STEP_DEG = 30.0;

    /** Менші за цю площу (блоків^2) частини після округлення вважаємо сміттям. */
    private static final double MIN_AREA = 4.0;

    /**
     * @param subject         вершини нової території в порядку обходу (цілі координати)
     * @param own             території цього ж власника; кожна - кільця: перше зовнішнє, далі дірки (напрям довільний)
     * @param foreign         зовнішні межі територій інших власників (напрям довільний)
     * @param exclusionRadius відступ від чужих у блоках; 0 або менше = вимкнено
     * @param centerX         центр села (дзвін): з кількох шматків лишається той, що його містить
     * @param centerZ         центр села (дзвін)
     */
    public static Outcome clip(
            List<P> subject,
            List<List<List<P>>> own,
            List<List<P>> foreign,
            double exclusionRadius,
            double centerX,
            double centerZ
    ) {
        if (subject.size() < 3) {
            return Outcome.fail(Status.INVALID);
        }

        boolean subjectIsCcw = PolygonOps.signedArea(subject) > 0.0;
        List<P> ccw = PolygonOps.oriented(subject, true);

        double[] subjectBounds = PolygonOps.bounds(List.of(ccw));
        double radius = exclusionRadius > 0.0 ? exclusionRadius + ROUNDING_MARGIN : 0.0;

        // Чи є взагалі з чим порівнювати
        List<List<List<P>>> nearOwn = new ArrayList<>();
        for (List<List<P>> region : own) {
            if (!region.isEmpty() && PolygonOps.boundsOverlap(subjectBounds, PolygonOps.bounds(List.of(region.get(0))), 1.0)) {
                nearOwn.add(region);
            }
        }

        List<List<P>> nearForeign = new ArrayList<>();
        if (radius > 0.0) {
            for (List<P> ring : foreign) {
                if (ring.size() >= 3
                        && PolygonOps.boundsOverlap(subjectBounds, PolygonOps.bounds(List.of(ring)), radius + 1.0)) {
                    nearForeign.add(ring);
                }
            }
        }

        if (nearOwn.isEmpty() && nearForeign.isEmpty()) {
            return new Outcome(Status.OK, subject, List.of());
        }

        if (PolygonOps.selfIntersects(ccw)) {
            return Outcome.fail(Status.INVALID);
        }

        List<List<P>> region = new ArrayList<>();
        region.add(ccw);

        // 1) Території цього ж власника
        for (List<List<P>> neighbour : nearOwn) {
            region = PolygonOps.difference(region, orientRegion(neighbour));
            if (region.isEmpty()) {
                return Outcome.fail(Status.INSIDE_OWN);
            }
        }

        // 2) Відступ від територій інших власників
        for (List<P> ring : nearForeign) {
            if (!PolygonOps.boundsOverlap(PolygonOps.bounds(region), PolygonOps.bounds(List.of(ring)), radius + 1.0)) {
                continue;
            }

            List<P> foreignCcw = PolygonOps.oriented(ring, true);
            for (List<P> piece : PolygonOps.exclusionPieces(foreignCcw, radius, ARC_STEP_DEG)) {
                if (!PolygonOps.boundsOverlap(PolygonOps.bounds(region), PolygonOps.bounds(List.of(piece)), 0.0)) {
                    continue;
                }

                region = PolygonOps.difference(region, List.of(piece));
                if (region.isEmpty()) {
                    return Outcome.fail(Status.TOO_CLOSE_TO_FOREIGN);
                }
            }
        }

        // Нічого не змінилось: лишаємо те, що поставив гравець (з його порядком і всіма якорями)
        if (region.size() == 1 && sameVertices(region.get(0), ccw)) {
            return new Outcome(Status.OK, subject, List.of());
        }

        // Якорі, які вже стоять у світі (гравця і старих територій), не прибираємо, навіть якщо вони на прямій
        Set<Long> keep = new HashSet<>();
        for (P p : ccw) {
            keep.add(columnKey(p));
        }
        for (List<List<P>> neighbour : nearOwn) {
            for (List<P> ring : neighbour) {
                for (P p : ring) {
                    keep.add(columnKey(p));
                }
            }
        }

        // 3) Один шматок: той, що містить центр, інакше найбільший
        List<Component> components = PolygonOps.components(region);
        if (components.isEmpty()) {
            return Outcome.fail(Status.INVALID);
        }

        Component chosen = null;
        for (Component component : components) {
            List<List<P>> rings = new ArrayList<>();
            rings.add(component.outer());
            rings.addAll(component.holes());

            if (PolygonOps.pointInRings(centerX, centerZ, rings)) {
                chosen = component;
                break;
            }
        }
        if (chosen == null) {
            for (Component component : components) {
                if (chosen == null || component.area() > chosen.area()) {
                    chosen = component;
                }
            }
        }

        if (!ALLOW_HOLES && !chosen.holes().isEmpty()) {
            return Outcome.fail(Status.HOLE);
        }

        // 4) Висота нових вершин, спрощення, округлення до блоків
        List<P> outer = finish(withHeights(simplify(chosen.outer(), keep), ccw), keep);
        if (outer == null) {
            return Outcome.fail(Status.INVALID);
        }

        List<List<P>> holes = new ArrayList<>();
        for (List<P> hole : chosen.holes()) {
            List<P> rounded = finish(withHeights(simplify(hole, keep), ccw), keep);
            if (rounded == null) {
                continue; // дірка зникла після округлення
            }
            if (PolygonOps.ringsCross(rounded, outer)) {
                return Outcome.fail(Status.INVALID);
            }
            holes.add(rounded);
        }

        // Напрямок зовнішньої межі такий самий, як ставив гравець
        if (PolygonOps.signedArea(outer) > 0.0 != subjectIsCcw) {
            outer = PolygonOps.oriented(outer, subjectIsCcw);
        }

        return new Outcome(Status.OK, outer, holes);
    }

    private static List<List<P>> orientRegion(List<List<P>> region) {
        List<List<P>> result = new ArrayList<>(region.size());
        for (int i = 0; i < region.size(); i++) {
            // Перше кільце зовнішнє (ccw), решта - дірки (cw)
            result.add(PolygonOps.oriented(region.get(i), i == 0));
        }
        return result;
    }

    /** Прибирає вершини, що лежать рівно на відрізку між сусідами (шви між шматками зони виключення). */
    private static List<P> simplify(List<P> ring, Set<Long> keep) {
        List<P> result = new ArrayList<>(ring);
        boolean changed = true;

        while (changed && result.size() > 3) {
            changed = false;

            for (int i = 0; i < result.size(); i++) {
                P prev = result.get((i - 1 + result.size()) % result.size());
                P curr = result.get(i);
                P next = result.get((i + 1) % result.size());

                double dx = next.x() - prev.x();
                double dz = next.z() - prev.z();
                double len = Math.hypot(dx, dz);

                boolean collinear = len > 1.0E-9
                        && !keep.contains(columnKey(curr))
                        && Math.abs(dx * (curr.z() - prev.z()) - dz * (curr.x() - prev.x())) / len < 1.0E-6
                        && (prev.x() - curr.x()) * (next.x() - curr.x()) + (prev.z() - curr.z()) * (next.z() - curr.z()) < 0.0;

                if (collinear) {
                    result.remove(i);
                    changed = true;
                    break;
                }
            }
        }

        return result;
    }

    /** Вершинам без висоти (нові, на межі зони виключення) дає висоту найближчої точки на кільці гравця. */
    private static List<P> withHeights(List<P> ring, List<P> reference) {
        List<P> result = new ArrayList<>(ring.size());

        for (P p : ring) {
            if (!Double.isNaN(p.y())) {
                result.add(p);
                continue;
            }

            double bestDistance = Double.MAX_VALUE;
            double bestY = 0.0;

            for (int i = 0; i < reference.size(); i++) {
                P a = reference.get(i);
                P b = reference.get((i + 1) % reference.size());

                double abx = b.x() - a.x();
                double abz = b.z() - a.z();
                double lenSq = abx * abx + abz * abz;
                double t = lenSq <= 1.0E-12 ? 0.0
                        : Math.max(0.0, Math.min(1.0, ((p.x() - a.x()) * abx + (p.z() - a.z()) * abz) / lenSq));

                double distance = Math.hypot(p.x() - (a.x() + abx * t), p.z() - (a.z() + abz * t));
                if (distance < bestDistance) {
                    bestDistance = distance;
                    bestY = a.y() + (b.y() - a.y()) * t;
                }
            }

            result.add(new P(p.x(), bestY, p.z()));
        }

        return result;
    }

    /** Округлює до блоків, прибирає дублі, пряму лінію і "вусики"; null, якщо кільце виродилось або само себе перетинає. */
    private static List<P> finish(List<P> ring, Set<Long> keep) {
        List<P> result = new ArrayList<>(ring.size());
        for (P p : ring) {
            result.add(new P(Math.round(p.x()), Math.round(p.y()), Math.round(p.z())));
        }

        boolean changed = true;
        while (changed && result.size() >= 3) {
            changed = false;

            for (int i = 0; i < result.size(); i++) {
                int n = result.size();
                P prev = result.get((i - 1 + n) % n);
                P curr = result.get(i);
                P next = result.get((i + 1) % n);

                boolean duplicate = sameColumn(prev, curr);
                boolean antenna = sameColumn(prev, next);
                boolean straight = !keep.contains(columnKey(curr))
                        && (curr.x() - prev.x()) * (next.z() - curr.z())
                        == (curr.z() - prev.z()) * (next.x() - curr.x())
                        && (prev.x() - curr.x()) * (next.x() - curr.x()) + (prev.z() - curr.z()) * (next.z() - curr.z()) < 0.0;

                if (duplicate || antenna || straight) {
                    result.remove(i);
                    changed = true;
                    break;
                }
            }
        }

        if (result.size() < 3 || Math.abs(PolygonOps.signedArea(result)) < MIN_AREA || PolygonOps.selfIntersects(result)) {
            return null;
        }

        return result;
    }

    private static long columnKey(P p) {
        return ((long) Math.round(p.x()) << 32) ^ (Math.round(p.z()) & 0xFFFFFFFFL);
    }

    /** Ті самі вершини (x, z) незалежно від того, з якої починається обхід. */
    private static boolean sameVertices(List<P> a, List<P> b) {
        if (a.size() != b.size()) {
            return false;
        }

        Set<Long> keys = new HashSet<>();
        for (P p : b) {
            if (p.x() != Math.rint(p.x()) || p.z() != Math.rint(p.z())) {
                return false;
            }
            keys.add(columnKey(p));
        }
        for (P p : a) {
            if (p.x() != Math.rint(p.x()) || p.z() != Math.rint(p.z()) || !keys.contains(columnKey(p))) {
                return false;
            }
        }
        return true;
    }

    private static boolean sameColumn(P a, P b) {
        return a.x() == b.x() && a.z() == b.z();
    }
}
