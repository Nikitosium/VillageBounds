package hik1tka.vb.territory;

import hik1tka.vb.config.VBConfig;
import hik1tka.vb.geometry.VillageGeometryUtil;
import hik1tka.vb.village.VillageData;

import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Які чанки займає територія села (полігон + буфер).
 * Чанк «наш», якщо територія покриває хоча б minChunkCoverage його площі.
 * Рахується один раз на село і кешується; сам перерахується, коли зміняться межі або налаштування.
 */
public final class TerritoryChunks {
    private static final int SAMPLES_PER_AXIS = 8;
    private static final int SAMPLE_STEP = 16 / SAMPLES_PER_AXIS;

    private static final Map<String, Entry> CACHE = new HashMap<>();

    private record Entry(int fingerprint, long[] chunks) {
    }

    private TerritoryChunks() {
    }

    /** Упаковані позиції чанків ({@link ChunkPos#toLong()}) території села. */
    public static long[] get(VillageData village) {
        VBConfig config = VBConfig.get();
        List<BlockPos> polygon = village.getEffectivePoints();
        if (polygon == null || polygon.size() < 3) {
            return new long[0];
        }

        int fingerprint = Objects.hash(polygon, config.territoryBuffer, config.minChunkCoverage);
        Entry cached = CACHE.get(village.getVillageId());
        if (cached != null && cached.fingerprint() == fingerprint) {
            return cached.chunks();
        }

        long[] computed = compute(polygon, config);
        CACHE.put(village.getVillageId(), new Entry(fingerprint, computed));
        return computed;
    }

    public static void clear() {
        CACHE.clear();
    }

    private static long[] compute(List<BlockPos> polygon, VBConfig config) {
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (BlockPos point : polygon) {
            minX = Math.min(minX, point.getX());
            minZ = Math.min(minZ, point.getZ());
            maxX = Math.max(maxX, point.getX());
            maxZ = Math.max(maxZ, point.getZ());
        }

        double buffer = config.territoryBuffer;
        int minChunkX = Math.floorDiv((int) Math.floor(minX - buffer), 16);
        int maxChunkX = Math.floorDiv((int) Math.ceil(maxX + buffer), 16);
        int minChunkZ = Math.floorDiv((int) Math.floor(minZ - buffer), 16);
        int maxChunkZ = Math.floorDiv((int) Math.ceil(maxZ + buffer), 16);

        int width = maxChunkX - minChunkX + 1;
        int depth = maxChunkZ - minChunkZ + 1;
        boolean[][] covered = new boolean[width][depth];

        int needed = (int) Math.ceil(config.minChunkCoverage * SAMPLES_PER_AXIS * SAMPLES_PER_AXIS);
        BlockPos.Mutable cursor = new BlockPos.Mutable();

        for (int cx = 0; cx < width; cx++) {
            for (int cz = 0; cz < depth; cz++) {
                int baseX = (minChunkX + cx) * 16;
                int baseZ = (minChunkZ + cz) * 16;
                int hits = 0;

                sampling:
                for (int i = 0; i < SAMPLES_PER_AXIS; i++) {
                    for (int j = 0; j < SAMPLES_PER_AXIS; j++) {
                        cursor.set(baseX + i * SAMPLE_STEP + SAMPLE_STEP / 2, 0, baseZ + j * SAMPLE_STEP + SAMPLE_STEP / 2);
                        if (VillageGeometryUtil.isInsideOrNearPolygon(cursor, polygon, buffer)) {
                            hits++;
                            if (hits >= needed) {
                                break sampling;
                            }
                        }
                    }
                }

                covered[cx][cz] = hits >= needed;
            }
        }

        // Закриваємо «дірки»: чанк, оточений нашими з трьох боків, теж беремо, щоб у місті не було острівців-пауз
        long[] result = new long[width * depth];
        int count = 0;
        for (int cx = 0; cx < width; cx++) {
            for (int cz = 0; cz < depth; cz++) {
                boolean take = covered[cx][cz];
                if (!take) {
                    int neighbours = (isCovered(covered, cx - 1, cz) ? 1 : 0)
                            + (isCovered(covered, cx + 1, cz) ? 1 : 0)
                            + (isCovered(covered, cx, cz - 1) ? 1 : 0)
                            + (isCovered(covered, cx, cz + 1) ? 1 : 0);
                    take = neighbours >= 3;
                }
                if (take) {
                    result[count++] = new ChunkPos(minChunkX + cx, minChunkZ + cz).toLong();
                }
            }
        }

        long[] trimmed = new long[count];
        System.arraycopy(result, 0, trimmed, 0, count);
        return trimmed;
    }

    private static boolean isCovered(boolean[][] covered, int x, int z) {
        return x >= 0 && z >= 0 && x < covered.length && z < covered[0].length && covered[x][z];
    }
}
