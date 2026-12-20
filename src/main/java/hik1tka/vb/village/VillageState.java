package hik1tka.vb.village;

import hik1tka.vb.config.VBConfig;
import hik1tka.vb.geometry.PolygonOps;
import hik1tka.vb.geometry.TerritoryClipper;
import hik1tka.vb.geometry.VillageGeometryUtil;
import hik1tka.vb.item.SettlementProjectItem;
import hik1tka.vb.realm.RealmState;
import hik1tka.vb.registry.ModBlocks;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class VillageState extends PersistentState {
    private final Map<String, VillageData> villages = new LinkedHashMap<>();

    /** Не зберігається в NBT: оновлюється при кожному getServerState. Потрібен для прибирання якорів. */
    private transient MinecraftServer server;

    public static VillageState fromNbt(NbtCompound nbt) {
        VillageState state = new VillageState();

        NbtList villagesList = nbt.getList("Villages", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < villagesList.size(); i++) {
            VillageData data = VillageData.fromNbt(villagesList.getCompound(i));
            state.villages.put(data.getVillageId(), data);
        }

        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList villagesList = new NbtList();

        for (VillageData data : villages.values()) {
            villagesList.add(data.toNbt());
        }

        nbt.put("Villages", villagesList);
        return nbt;
    }

    public static VillageState getServerState(ServerWorld world) {
        VillageState state = world.getServer()
                .getOverworld()
                .getPersistentStateManager()
                .getOrCreate(VillageState::fromNbt, VillageState::new, "village_bounds_data");

        state.server = world.getServer();
        return state;
    }

    public VillageData addVillage(
            String name,
            net.minecraft.util.math.BlockPos center,
            List<net.minecraft.util.math.BlockPos> points,
            String ownerUuid,
            String ownerName
    ) {
        // Межа нової території лягає впритик до меж старих територій цього ж власника, відступає на потрібну
        // відстань від чужих, а старіша територія всередині нової стає її діркою (див. planPlacement);
        // якщо нова територія цілком накрита старою власною, її не створюємо
        Placement placement = planPlacement(points, center, ownerUuid, null);
        if (!placement.ok()) {
            return null;
        }
        List<BlockPos> fitted = settleOnGround(placement.points(), points);

        VillageData data = VillageData.createNew(name, center, fitted, ownerUuid, ownerName);
        data.setHoles(placement.holes());
        villages.put(data.getVillageId(), data);
        markDirty();

        // Піки спрощеного полігона не показуються, тож і їхні якорі зайві;
        // якорі, поставлені гравцем там, де вершини зсунулись до сусіда, теж
        removeUnusedAnchors(points);
        removeUnusedAnchors(data.getPoints());

        // На всіх вершинах, які лишились (зокрема доданих уздовж межі сусіда), мають стояти якорі
        placeMissingAnchors(data.getEffectivePoints());
        for (List<BlockPos> hole : data.getHoles()) {
            placeMissingAnchors(hole);
        }
        return data;
    }

    /**
     * Вершини, які змінило прилягання до сусіда (не збігаються з точками, поставленими гравцем),
     * опускає на землю або піднімає з неї, щоб якір стояв у вільному блоці на поверхні.
     * Якщо поблизу вже є якір (наприклад, сусіда), вершина стає на нього. Незавантажені чанки не чіпає.
     */
    private List<BlockPos> settleOnGround(List<BlockPos> fitted, List<BlockPos> original) {
        if (server == null) {
            return fitted;
        }

        ServerWorld overworld = server.getOverworld();
        Set<BlockPos> clicked = new HashSet<>();
        for (BlockPos point : original) {
            clicked.add(point.toImmutable());
        }

        List<BlockPos> result = new ArrayList<>(fitted.size());
        for (BlockPos point : fitted) {
            result.add(clicked.contains(point.toImmutable()) ? point : findAnchorPos(overworld, point));
        }
        return result;
    }

    /** Де має стояти якір для вершини: існуючий поруч, інакше вільний блок на поверхні (±8 блоків). */
    private BlockPos findAnchorPos(ServerWorld world, BlockPos point) {
        if (!world.isChunkLoaded(point)) {
            return point;
        }

        for (int dy = 0; dy <= 8; dy++) {
            if (world.getBlockState(point.up(dy)).isOf(ModBlocks.ANCHOR)) {
                return point.up(dy);
            }
            if (world.getBlockState(point.down(dy)).isOf(ModBlocks.ANCHOR)) {
                return point.down(dy);
            }
        }

        if (world.getBlockState(point).isAir()) {
            // Опускаємось до землі
            for (int i = 0; i <= 8; i++) {
                if (!world.getBlockState(point.down(i + 1)).isAir()) {
                    return point.down(i);
                }
            }
        } else {
            // Точка всередині блока: піднімаємось до першого вільного місця
            for (int i = 1; i <= 8; i++) {
                if (world.getBlockState(point.up(i)).isAir()) {
                    return point.up(i);
                }
            }
        }

        return point;
    }

    /** Ставить якір на кожній вершині, де його ще немає (лише в завантажених чанках і лише у вільний блок). */
    private void placeMissingAnchors(List<BlockPos> points) {
        if (server == null || points == null) {
            return;
        }

        ServerWorld overworld = server.getOverworld();

        for (BlockPos point : points) {
            if (!overworld.isChunkLoaded(point)) {
                continue;
            }

            if (overworld.getBlockState(point).isAir()) {
                overworld.setBlockState(point, ModBlocks.ANCHOR.getDefaultState());
            }
        }
    }

    public enum PlacementStatus {
        OK,
        /** Територія лягає на іншу так, що виправити це не можна (зокрема цілком усередині чи навколо іншої: анклавів поки немає). */
        OVERLAP,
        /** Якір (вершина) ближче за дозволений радіус до території іншого гравця, або від території нічого не лишилось. */
        TOO_CLOSE_TO_FOREIGN,
        /** Межі перетинають самі себе або геометрію не вдалося підібрати. */
        INVALID_SHAPE
    }

    /** points - зовнішня межа, holes - "дірки" (анклави старих територій і зони відступу від чужих). */
    public record Placement(PlacementStatus status, List<BlockPos> points, List<List<BlockPos>> holes) {
        public boolean ok() {
            return status == PlacementStatus.OK;
        }
    }

    /**
     * Підбирає межу нової території (або зміненої геометрії) відносно вже існуючих.
     *
     * <p>Території ТОГО САМОГО власника: нова вирізається з усіх старих, тож її межа лягає впритик до них,
     * а на кутах старих стоять її вершини (їхні якорі); скільки б територій не було поруч, спірних ділянок не лишається.
     * Анклави поки вимкнені (TerritoryClipper.ALLOW_HOLES): якщо нова цілком усередині старої або стара всередині нової
     * (вийшла б дірка), повертається OVERLAP.
     *
     * <p>Території ІНШИХ власників: сам якір не може стояти ближче за foreignTerritoryExclusionRadius (500) від чужої
     * території. Якщо якорі далі, але стіна між ними заходить у цю зону, стіна замінюється новими вершинами
     * на межі зони й обходить її, доки територія не опиниться далі за радіус.
     * Якщо зона лежить цілком усередині нової території, вийшла б дірка, тож OVERLAP.
     *
     * <p>Нова територія - один шматок: якщо вирізання розрізало її на кілька, лишається той, що містить центр
     * села (дзвін), а за його відсутності найбільший.
     *
     * @param points            вершини, які поставив гравець
     * @param center            центр села (дзвін)
     * @param ownerUuid         власник
     * @param ignoreVillageId   село, яке редагується (саме з собою не порівнюється), або null
     */
    public Placement planPlacement(List<BlockPos> points, BlockPos center, String ownerUuid, String ignoreVillageId) {
        VBConfig config = VBConfig.get();
        double radius = config.foreignTerritoryExclusionRadius;

        List<List<BlockPos>> ownOuterRings = new ArrayList<>();
        List<List<List<PolygonOps.P>>> own = new ArrayList<>();
        List<List<PolygonOps.P>> foreign = new ArrayList<>();

        for (VillageData other : villages.values()) {
            if (ignoreVillageId != null && ignoreVillageId.equals(other.getVillageId())) {
                continue;
            }

            List<BlockPos> polygon = other.getEffectivePoints();
            if (polygon == null || polygon.size() < 3) {
                continue;
            }

            if (other.getOwnerUuid().equals(ownerUuid)) {
                ownOuterRings.add(polygon);

                List<List<PolygonOps.P>> region = new ArrayList<>();
                region.add(toRing(polygon));
                for (List<BlockPos> hole : other.getHoles()) {
                    if (hole.size() >= 3) {
                        region.add(toRing(hole));
                    }
                }
                own.add(region);
            } else {
                // Сам якір не може стояти в зоні відступу (на випадок, якщо чужа територія з'явилась після його постановки)
                if (radius > 0.0) {
                    for (BlockPos point : points) {
                        if (VillageGeometryUtil.isInsideOrNearPolygon(point, polygon, radius)) {
                            return new Placement(PlacementStatus.TOO_CLOSE_TO_FOREIGN, points, List.of());
                        }
                    }
                }

                foreign.add(toRing(polygon));
            }
        }

        // Вершини поруч із межею власної території притягуються до неї (як і раніше)...
        List<BlockPos> snapped = VillageGeometryUtil.snapToNeighbours(points, ownOuterRings, config.neighbourSnapDistance);

        TerritoryClipper.Outcome outcome = TerritoryClipper.clip(
                toRing(snapped), own, foreign, radius, center.getX() + 0.5, center.getZ() + 0.5);

        // ...а якщо притягання зіпсувало контур (самоперетин), беремо точки як вони були
        if (outcome.status() == TerritoryClipper.Status.INVALID) {
            outcome = TerritoryClipper.clip(
                    toRing(points), own, foreign, radius, center.getX() + 0.5, center.getZ() + 0.5);
        }

        switch (outcome.status()) {
            case OK:
                List<BlockPos> outer = fromRing(outcome.outer());
                List<List<BlockPos>> holes = new ArrayList<>();
                for (List<PolygonOps.P> hole : outcome.holes()) {
                    holes.add(fromRing(hole));
                }
                return new Placement(PlacementStatus.OK, outer, holes);
            case INSIDE_OWN:
            case HOLE:
                return new Placement(PlacementStatus.OVERLAP, points, List.of());
            case TOO_CLOSE_TO_FOREIGN:
                return new Placement(PlacementStatus.TOO_CLOSE_TO_FOREIGN, points, List.of());
            default:
                return new Placement(PlacementStatus.INVALID_SHAPE, points, List.of());
        }
    }

    private static List<PolygonOps.P> toRing(List<BlockPos> points) {
        List<PolygonOps.P> ring = new ArrayList<>(points.size());
        for (BlockPos point : points) {
            ring.add(new PolygonOps.P(point.getX(), point.getY(), point.getZ()));
        }
        return ring;
    }

    private static List<BlockPos> fromRing(List<PolygonOps.P> ring) {
        List<BlockPos> points = new ArrayList<>(ring.size());
        for (PolygonOps.P p : ring) {
            points.add(new BlockPos((int) Math.round(p.x()), (int) Math.round(p.y()), (int) Math.round(p.z())));
        }
        return points;
    }

    /** Чи ця точка ближче за дозволений радіус до території іншого гравця (для миттєвої відмови при постановці якоря). */
    public boolean isTooCloseToForeign(BlockPos pos, String ownerUuid) {
        double radius = VBConfig.get().foreignTerritoryExclusionRadius;
        if (radius <= 0.0) {
            return false;
        }

        for (VillageData data : villages.values()) {
            if (data.getOwnerUuid().equals(ownerUuid)) {
                continue;
            }

            List<BlockPos> polygon = data.getEffectivePoints();
            if (polygon != null && polygon.size() >= 3
                    && VillageGeometryUtil.isInsideOrNearPolygon(pos, polygon, radius)) {
                return true;
            }
        }

        return false;
    }

    public VillageData getVillageById(String villageId) {
        return villages.get(villageId);
    }

    public boolean isOriginalDocument(String villageId, String documentId) {
        VillageData data = villages.get(villageId);
        return data != null && data.isOriginalDocument(documentId);
    }

    public boolean renameVillage(String villageId, String newName) {
        VillageData data = villages.get(villageId);
        if (data == null) {
            return false;
        }

        data.setName(newName);
        markDirty();
        return true;
    }

    public boolean replaceVillageGeometry(
            String villageId,
            net.minecraft.util.math.BlockPos newCenter,
            List<net.minecraft.util.math.BlockPos> newPoints
    ) {
        VillageData data = villages.get(villageId);
        if (data == null) {
            return false;
        }

        List<BlockPos> oldPoints = new ArrayList<>(data.getPoints());

        List<List<BlockPos>> oldHoles = new ArrayList<>(data.getHoles());

        // Межа підбирається так само, як для нової території (саму себе не враховуємо)
        Placement placement = planPlacement(newPoints, newCenter, data.getOwnerUuid(), villageId);
        if (!placement.ok()) {
            return false;
        }
        List<BlockPos> fitted = settleOnGround(placement.points(), newPoints);

        data.setCenter(newCenter);
        data.setPoints(fitted);
        data.setHoles(placement.holes());
        markDirty();

        // Старі якорі, яких немає в новій геометрії, і якорі зрізаних піків більше не потрібні
        removeUnusedAnchors(oldPoints);
        for (List<BlockPos> hole : oldHoles) {
            removeUnusedAnchors(hole);
        }
        removeUnusedAnchors(newPoints);
        removeUnusedAnchors(data.getPoints());
        placeMissingAnchors(data.getEffectivePoints());
        for (List<BlockPos> hole : data.getHoles()) {
            placeMissingAnchors(hole);
        }
        return true;
    }

    public boolean transferOwnership(String villageId, String newOwnerUuid, String newOwnerName) {
        VillageData data = villages.get(villageId);
        if (data == null) {
            return false;
        }

        // Новий власник = стара присяга втрачає силу: лицарем знову треба ставати
        if (!newOwnerUuid.equals(data.getOwnerUuid())) {
            data.clearKnight();
        }

        data.setOwnerUuid(newOwnerUuid);
        data.setOwnerName(newOwnerName);
        markDirty();
        return true;
    }

    public boolean setKnight(String villageId, String knightUuid, String knightName) {
        VillageData data = villages.get(villageId);
        if (data == null) {
            return false;
        }

        data.setKnight(knightUuid, knightName);
        markDirty();
        return true;
    }

    public boolean removeVillage(String villageId) {
        VillageData removed = villages.remove(villageId);
        if (removed != null) {
            markDirty();
            removeUnusedAnchors(removed.getPoints());
            for (List<BlockPos> hole : removed.getHoles()) {
                removeUnusedAnchors(hole);
            }

            // Місто, до якого входило село, може розпастись
            if (server != null) {
                RealmState.get(server.getOverworld()).onVillageRemoved(villageId);
            }

            return true;
        }
        return false;
    }

    /**
     * Прибирає з світу блоки-якорі в заданих точках, якщо жодне інше село їх не використовує.
     * Чанк у разі потреби завантажується, щоб якорі не лишались у світі назавжди.
     * Працює в Overworld: у ньому зберігаються села.
     */
    private void removeUnusedAnchors(List<BlockPos> candidates) {
        if (server == null || candidates == null || candidates.isEmpty()) {
            return;
        }

        Set<BlockPos> stillUsed = new HashSet<>();
        for (VillageData data : villages.values()) {
            for (BlockPos point : data.getEffectivePoints()) {
                stillUsed.add(point.toImmutable());
            }
            for (List<BlockPos> hole : data.getHoles()) {
                for (BlockPos point : hole) {
                    stillUsed.add(point.toImmutable());
                }
            }
        }

        ServerWorld overworld = server.getOverworld();

        for (BlockPos pos : candidates) {
            BlockPos immutable = pos.toImmutable();

            if (stillUsed.contains(immutable)) {
                continue;
            }

            if (overworld.getBlockState(immutable).isOf(ModBlocks.ANCHOR)) {
                overworld.setBlockState(immutable, Blocks.AIR.getDefaultState(), Block.NOTIFY_LISTENERS);
            }
        }
    }

    public List<VillageData> getAllVillages() {
        return new ArrayList<>(villages.values());
    }

    public boolean isPositionProtected(
            net.minecraft.util.math.BlockPos pos,
            double outerBuffer
    ) {
        if (villages.isEmpty()) {
            return false;
        }

        for (VillageData data : villages.values()) {
            List<net.minecraft.util.math.BlockPos> points = data.getEffectivePoints();

            if (points == null || points.size() < 3) {
                continue;
            }

            if (VillageGeometryUtil.isInsideOrNearPolygon(
                    pos,
                    points,
                    outerBuffer
            )) {
                return true;
            }
        }

        return false;
    }

    public void writeToBuf(PacketByteBuf buf) {
        buf.writeVarInt(villages.size());

        for (VillageData data : villages.values()) {
            buf.writeString(data.getVillageId(), 64);
            buf.writeString(data.getName(), 64);
            buf.writeBlockPos(data.getCenter());

            List<net.minecraft.util.math.BlockPos> points = data.getPoints();
            buf.writeVarInt(points.size());
            for (net.minecraft.util.math.BlockPos point : points) {
                buf.writeBlockPos(point);
            }

            List<List<BlockPos>> holes = data.getHoles();
            buf.writeVarInt(holes.size());
            for (List<BlockPos> hole : holes) {
                buf.writeVarInt(hole.size());
                for (BlockPos point : hole) {
                    buf.writeBlockPos(point);
                }
            }
        }
    }

    public boolean canManageVillage(ServerPlayerEntity player, ItemStack stack) {
        if (!(stack.getItem() instanceof SettlementProjectItem)) {
            return false;
        }

        String villageId = SettlementProjectItem.getVillageId(stack);
        String documentId = SettlementProjectItem.getDocumentId(stack);
        String ownerUuidInDoc = SettlementProjectItem.getOwnerUuid(stack);

        if (villageId.isEmpty() || documentId.isEmpty() || ownerUuidInDoc.isEmpty()) {
            return false;
        }

        VillageData data = getVillageById(villageId);
        if (data == null) {
            return false;
        }

        if (!data.getOwnerUuid().equals(player.getUuidAsString())) {
            return false;
        }

        if (!data.getOwnerUuid().equals(ownerUuidInDoc)) {
            return false;
        }

        return data.isOriginalDocument(documentId);
    }
}
