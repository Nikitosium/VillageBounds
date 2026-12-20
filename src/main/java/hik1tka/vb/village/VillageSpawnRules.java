package hik1tka.vb.village;

import hik1tka.vb.geometry.VillageGeometryUtil;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.raid.RaiderEntity;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public final class VillageSpawnRules {
    public static final double RAIDER_OUTER_BUFFER = 16.0D;

    private static final int MAX_PUSH_ITERATIONS = 6;
    private static final int LOCAL_SEARCH_RADIUS = 12;
    private static final int GROUND_SCAN_VERTICAL = 20;
    private static final int MAX_VERTICAL_LIFT = 12;

    /** Скільки разів пробуємо нове місце, якщо попереднє не підійшло. */
    private static final int MAX_RELOCATION_ATTEMPTS = 12;
    /** Відстань повторної спроби від першої бази: MIN + спроба * STEP, але не більше MAX. */
    private static final int RETRY_MIN_DISTANCE = 8;
    private static final int RETRY_STEP = 4;
    private static final int RETRY_MAX_DISTANCE = 48;

    private VillageSpawnRules() {
    }

    public static boolean shouldRelocateRaiderSpawn(ServerWorld world, BlockPos pos) {
        VillageState state = VillageState.getServerState(world);
        return state.isPositionProtected(pos, RAIDER_OUTER_BUFFER);
    }

    public static BlockPos findRelocatedRaiderSpawn(ServerWorld world, BlockPos originalPos) {
        VillageState state = VillageState.getServerState(world);

        VillageData targetVillage = null;
        for (VillageData data : state.getAllVillages()) {
            if (data.getEffectivePoints() == null || data.getEffectivePoints().size() < 3) {
                continue;
            }

            if (VillageGeometryUtil.isInsideOrNearPolygon(originalPos, data.getEffectivePoints(), RAIDER_OUTER_BUFFER)) {
                targetVillage = data;
                break;
            }
        }

        if (targetVillage == null) {
            return originalPos;
        }

        BlockPos firstBase = moveOutsideProtectedZone(state, targetVillage, originalPos);
        BlockPos anchor = firstBase != null ? firstBase : originalPos;
        Random random = world.getRandom();

        for (int attempt = 0; attempt < MAX_RELOCATION_ATTEMPTS; attempt++) {
            BlockPos base;

            if (attempt == 0) {
                base = firstBase;
            } else {
                // Не знайшли місце: беремо нову точку в випадковому напрямку, з кожною спробою трохи далі
                double angle = random.nextDouble() * Math.PI * 2.0;
                int distance = Math.min(RETRY_MAX_DISTANCE, RETRY_MIN_DISTANCE + attempt * RETRY_STEP);
                base = new BlockPos(
                        anchor.getX() + (int) Math.round(Math.cos(angle) * distance),
                        originalPos.getY(),
                        anchor.getZ() + (int) Math.round(Math.sin(angle) * distance)
                );
            }

            if (base == null || state.isPositionProtected(base, RAIDER_OUTER_BUFFER)) {
                continue;
            }

            BlockPos valid = findNearbyValidGround(world, base, LOCAL_SEARCH_RADIUS);
            if (valid != null && !state.isPositionProtected(valid, RAIDER_OUTER_BUFFER)) {
                return valid;
            }
        }

        return null;
    }

    /**
     * Виштовхує точку з буферної зони найкоротшим шляхом: від найближчої точки межі.
     * Для точки всередині села рух іде до найближчого ребра і далі на N+1 блоків.
     * Працює і для увігнутих полігонів (на відміну від променя від центру).
     * Якщо після кроку точка опинилась в іншій частині зони (або іншому селі) - повторюємо.
     */
    private static BlockPos moveOutsideProtectedZone(VillageState state, VillageData village, BlockPos originalPos) {
        final double margin = 1.5D;
        double x = originalPos.getX() + 0.5;
        double z = originalPos.getZ() + 0.5;

        for (int iteration = 0; iteration < MAX_PUSH_ITERATIONS; iteration++) {
            BlockPos candidate = new BlockPos((int) Math.floor(x), originalPos.getY(), (int) Math.floor(z));

            if (!state.isPositionProtected(candidate, RAIDER_OUTER_BUFFER)) {
                return candidate;
            }

            VillageData current = village;
            for (VillageData data : state.getAllVillages()) {
                List<BlockPos> pts = data.getEffectivePoints();
                if (pts != null && pts.size() >= 3
                        && VillageGeometryUtil.isInsideOrNearPolygon(candidate, pts, RAIDER_OUTER_BUFFER)) {
                    current = data;
                    break;
                }
            }

            List<BlockPos> polygon = current.getEffectivePoints();
            double[] nearest = VillageGeometryUtil.nearestPointOnPolygonXZ(x, z, polygon);
            boolean inside = VillageGeometryUtil.isPointInsidePolygonXZ(x, z, polygon);

            double dirX = nearest[0] - x;
            double dirZ = nearest[1] - z;
            double distance = nearest[2];

            if (!inside) {
                dirX = -dirX;
                dirZ = -dirZ;
            }

            if (distance < 1.0E-6) {
                dirX = x - (current.getCenter().getX() + 0.5);
                dirZ = z - (current.getCenter().getZ() + 0.5);
            }

            double[] dir = VillageGeometryUtil.normalizeXZ(dirX, dirZ);
            double travel = inside
                    ? distance + RAIDER_OUTER_BUFFER + margin
                    : Math.max(0.0, RAIDER_OUTER_BUFFER - distance) + margin;

            x += dir[0] * travel;
            z += dir[1] * travel;
        }

        return null;
    }

    private static BlockPos findNearbyValidGround(ServerWorld world, BlockPos base, int radius) {
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (r != 0 && Math.abs(dx) != r && Math.abs(dz) != r) {
                        continue;
                    }

                    BlockPos around = base.add(dx, 0, dz);
                    if (!world.isChunkLoaded(around)) {
                        continue; // не вантажимо чанки під час спавну
                    }
                    BlockPos groundBase = findGround(world, around, GROUND_SCAN_VERTICAL);
                    if (groundBase == null) {
                        continue;
                    }

                    BlockPos liftedSpawn = liftSpawnAboveObstacles(world, groundBase, MAX_VERTICAL_LIFT);
                    if (liftedSpawn == null) {
                        continue;
                    }

                    if (isSpawnSpaceValid(world, liftedSpawn)) {
                        return liftedSpawn;
                    }
                }
            }
        }

        return null;
    }

    private static BlockPos findGround(ServerWorld world, BlockPos around, int verticalRange) {
        int startY = around.getY() + verticalRange;
        int endY = around.getY() - verticalRange;

        for (int y = startY; y >= endY; y--) {
            BlockPos solid = new BlockPos(around.getX(), y, around.getZ());
            BlockState solidState = world.getBlockState(solid);

            if (!solidState.blocksMovement()) {
                continue;
            }

            if (solidState.isIn(BlockTags.LEAVES)) {
                continue;
            }

            if (!world.getFluidState(solid).isEmpty()) {
                continue;
            }

            return solid.up();
        }

        return null;
    }

    private static BlockPos liftSpawnAboveObstacles(ServerWorld world, BlockPos startPos, int maxLift) {
        for (int up = 0; up <= maxLift; up++) {
            BlockPos candidate = startPos.up(up);

            if (!isSpawnVolumeClear(world, candidate)) {
                continue;
            }

            return candidate;
        }

        return null;
    }

    private static boolean isSpawnVolumeClear(ServerWorld world, BlockPos pos) {
        return isCellFree(world, pos) && isCellFree(world, pos.up());
    }

    private static boolean isCellFree(ServerWorld world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);

        return state.getCollisionShape(world, pos).isEmpty()
                && world.getFluidState(pos).isEmpty();
    }

    private static boolean isSpawnSpaceValid(ServerWorld world, BlockPos pos) {
        BlockPos ground = pos.down();
        BlockState groundState = world.getBlockState(ground);

        // Повітря/вода під ногами, лід, сипучий сніг і листя: не спавнимо
        if (!groundState.blocksMovement()
                || groundState.isAir()
                || groundState.isIn(BlockTags.LEAVES)
                || groundState.isIn(BlockTags.ICE)
                || groundState.isOf(Blocks.POWDER_SNOW)
                || !world.getFluidState(ground).isEmpty()) {
            return false;
        }

        // Рейдери не повинні з'являтись там, де вони не бачать сонця (печери, під дахом, під кроною)
        if (!world.isSkyVisible(pos)) {
            return false;
        }

        return isSpawnVolumeClear(world, pos);
    }

    // =========================================================
    // ОСТАННІ СПАВНИ РЕЙДЕРІВ (для /vb SRSP)
    // =========================================================

    private static final int MAX_RECORDED_RAID_SPAWNS = 24;
    private static final Deque<RaidSpawn> RECENT_RAID_SPAWNS = new ArrayDeque<>();

    /** Місце, де справді з'явився рейдер; relocated = його винесло з буферної зони. */
    public record RaidSpawn(RegistryKey<World> dimension, double x, double y, double z, boolean relocated) {
    }

    public static void recordRaidSpawn(ServerWorld world, RaiderEntity raider, boolean relocated) {
        if (raider.getRaid() == null) {
            return; // патрулі й одинаки не рахуємо, тільки рейд
        }

        RECENT_RAID_SPAWNS.addFirst(new RaidSpawn(
                world.getRegistryKey(), raider.getX(), raider.getY(), raider.getZ(), relocated
        ));

        while (RECENT_RAID_SPAWNS.size() > MAX_RECORDED_RAID_SPAWNS) {
            RECENT_RAID_SPAWNS.removeLast();
        }
    }

    public static List<RaidSpawn> getRecentRaidSpawns() {
        return new ArrayList<>(RECENT_RAID_SPAWNS);
    }
}
