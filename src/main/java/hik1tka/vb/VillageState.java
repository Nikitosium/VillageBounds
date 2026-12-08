package hik1tka.vb;

import hik1tka.vb.config.VBConfig;
import hik1tka.vb.item.SettlementProjectItem;
import hik1tka.vb.realm.RealmState;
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
        // Межа нової території лягає впритик до меж сусідніх і повторює їхню форму;
        // якщо територія лягає на чужу або надто близько до території іншого гравця, не створюємо її
        Placement placement = planPlacement(points, ownerUuid, null);
        if (!placement.ok()) {
            return null;
        }
        List<BlockPos> fitted = settleOnGround(placement.points(), points);

        VillageData data = VillageData.createNew(name, center, fitted, ownerUuid, ownerName);
        villages.put(data.getVillageId(), data);
        markDirty();

        // Піки спрощеного полігона не показуються, тож і їхні якорі зайві;
        // якорі, поставлені гравцем там, де вершини зсунулись до сусіда, теж
        removeUnusedAnchors(points);
        removeUnusedAnchors(data.getPoints());

        // На всіх вершинах, які лишились (зокрема доданих уздовж межі сусіда), мають стояти якорі
        placeMissingAnchors(data.getEffectivePoints());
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
            if (world.getBlockState(point.up(dy)).isOf(VillageBounds.ANCHOR_BLOCK)) {
                return point.up(dy);
            }
            if (world.getBlockState(point.down(dy)).isOf(VillageBounds.ANCHOR_BLOCK)) {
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
                overworld.setBlockState(point, VillageBounds.ANCHOR_BLOCK.getDefaultState());
            }
        }
    }

    public enum PlacementStatus {
        OK,
        /** Територія лягає на територію іншого села і виправити це не можна. */
        OVERLAP,
        /** Територія ближче за дозволений радіус до території іншого гравця. */
        TOO_CLOSE_TO_FOREIGN
    }

    public record Placement(PlacementStatus status, List<BlockPos> points) {
        public boolean ok() {
            return status == PlacementStatus.OK;
        }
    }

    /**
     * Перевіряє нову територію (або змінену геометрію) і підбирає її межу:
     * 1) чужа територія ближче за foreignTerritoryExclusionRadius, то TOO_CLOSE_TO_FOREIGN;
     * 2) межа лягає впритик до сусідніх територій (будь-яких власників), стіна, що трохи наїхала,
     *    обходить сусіда кутами; якщо територія лягає на сусіда глибше, то OVERLAP.
     * ignoreVillageId: село, яке редагується (саме з собою не порівнюється).
     */
    public Placement planPlacement(List<BlockPos> points, String ownerUuid, String ignoreVillageId) {
        VBConfig config = VBConfig.get();
        List<List<BlockPos>> neighbours = new ArrayList<>();

        for (VillageData other : villages.values()) {
            if (ignoreVillageId != null && ignoreVillageId.equals(other.getVillageId())) {
                continue;
            }

            List<BlockPos> polygon = other.getEffectivePoints();
            if (polygon == null || polygon.size() < 3) {
                continue;
            }

            boolean foreign = !other.getOwnerUuid().equals(ownerUuid);
            if (foreign && config.foreignTerritoryExclusionRadius > 0.0
                    && VillageGeometryUtil.minDistanceBetweenPolygonsXZ(points, polygon) < config.foreignTerritoryExclusionRadius) {
                return new Placement(PlacementStatus.TOO_CLOSE_TO_FOREIGN, points);
            }

            neighbours.add(polygon);
        }

        List<BlockPos> fitted = VillageGeometryUtil.fitToNeighbours(points, neighbours, config.neighbourSnapDistance);
        if (fitted == null) {
            return new Placement(PlacementStatus.OVERLAP, points);
        }

        return new Placement(PlacementStatus.OK, fitted);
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

        // Межа лягає впритик до сусідніх територій (саму себе не враховуємо)
        Placement placement = planPlacement(newPoints, data.getOwnerUuid(), villageId);
        if (!placement.ok()) {
            return false;
        }
        List<BlockPos> fitted = settleOnGround(placement.points(), newPoints);

        data.setCenter(newCenter);
        data.setPoints(fitted);
        markDirty();

        // Старі якорі, яких немає в новій геометрії, і якорі зрізаних піків більше не потрібні
        removeUnusedAnchors(oldPoints);
        removeUnusedAnchors(newPoints);
        removeUnusedAnchors(data.getPoints());
        placeMissingAnchors(data.getEffectivePoints());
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
        }

        ServerWorld overworld = server.getOverworld();

        for (BlockPos pos : candidates) {
            BlockPos immutable = pos.toImmutable();

            if (stillUsed.contains(immutable)) {
                continue;
            }

            if (overworld.getBlockState(immutable).isOf(VillageBounds.ANCHOR_BLOCK)) {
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