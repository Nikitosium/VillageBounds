package hik1tka.vb.village;

import hik1tka.vb.geometry.VillageGeometryUtil;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class VillageData {
    private final String villageId;
    private String name;
    private BlockPos center;
    private List<BlockPos> points;
    private List<BlockPos> effectivePoints; // points без піків, кешується

    /**
     * "Дірки" всередині території: сюди лягає старіша територія цього ж власника (анклав)
     * або зона відступу від чужої території. Кільця вже готові, без спрощення.
     */
    private List<List<BlockPos>> holes = new ArrayList<>();

    private String ownerUuid;
    private String ownerName;

    private String originalDocumentId;

    /** Скільки жителів було в селі востаннє, коли воно було повністю завантажене. -1 = ще не рахували. */
    private int cachedResidents = -1;

    /** Лицар села: гравець, якого люблять жителі. Порожній uuid = лицаря немає. */
    private String knightUuid = "";
    private String knightName = "";

    public VillageData(
            String villageId,
            String name,
            BlockPos center,
            List<BlockPos> points,
            String ownerUuid,
            String ownerName,
            String originalDocumentId
    ) {
        this.villageId = villageId;
        this.name = name;
        this.center = center;
        this.points = new ArrayList<>(points);
        this.effectivePoints = VillageGeometryUtil.removeSpikes(this.points);
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
        this.originalDocumentId = originalDocumentId;
    }

    public static VillageData createNew(
            String name,
            BlockPos center,
            List<BlockPos> points,
            String ownerUuid,
            String ownerName
    ) {
        return new VillageData(
                UUID.randomUUID().toString(),
                name,
                center,
                points,
                ownerUuid,
                ownerName,
                UUID.randomUUID().toString()
        );
    }

    public String getVillageId() {
        return villageId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public BlockPos getCenter() {
        return center;
    }

    public void setCenter(BlockPos center) {
        this.center = center;
    }

    public List<BlockPos> getPoints() {
        return points;
    }

    public void setPoints(List<BlockPos> points) {
        this.points = new ArrayList<>(points);
        this.effectivePoints = VillageGeometryUtil.removeSpikes(this.points);
    }

    public List<List<BlockPos>> getHoles() {
        return holes;
    }

    public void setHoles(List<List<BlockPos>> holes) {
        List<List<BlockPos>> copy = new ArrayList<>();
        if (holes != null) {
            for (List<BlockPos> hole : holes) {
                copy.add(new ArrayList<>(hole));
            }
        }
        this.holes = copy;
    }

    /** Точка (XZ) у межах території: всередині зовнішнього контуру й поза всіма дірками (анклавами). */
    public boolean containsXZ(double x, double z) {
        if (effectivePoints == null || effectivePoints.size() < 3
                || !VillageGeometryUtil.isPointInsidePolygonXZ(x, z, effectivePoints)) {
            return false;
        }

        for (List<BlockPos> hole : holes) {
            if (hole.size() >= 3 && VillageGeometryUtil.isPointInsidePolygonXZ(x, z, hole)) {
                return false;
            }
        }

        return true;
    }

    /** Полігон без гострих піків: саме його використовують і логіка, і буфер. */
    public List<BlockPos> getEffectivePoints() {
        return effectivePoints;
    }

    public String getOwnerUuid() {
        return ownerUuid;
    }

    public void setOwnerUuid(String ownerUuid) {
        this.ownerUuid = ownerUuid;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwnerName(String ownerName) {
        this.ownerName = ownerName;
    }

    public int getCachedResidents() {
        return cachedResidents;
    }

    public void setCachedResidents(int cachedResidents) {
        this.cachedResidents = cachedResidents;
    }

    public boolean hasKnight() {
        return knightUuid != null && !knightUuid.isEmpty();
    }

    public String getKnightUuid() {
        return knightUuid == null ? "" : knightUuid;
    }

    public String getKnightName() {
        return knightName == null ? "" : knightName;
    }

    public void setKnight(String knightUuid, String knightName) {
        this.knightUuid = knightUuid == null ? "" : knightUuid;
        this.knightName = knightName == null ? "" : knightName;
    }

    public void clearKnight() {
        this.knightUuid = "";
        this.knightName = "";
    }

    public String getOriginalDocumentId() {
        return originalDocumentId;
    }

    public boolean isOriginalDocument(String documentId) {
        return originalDocumentId != null
                && !originalDocumentId.isEmpty()
                && originalDocumentId.equals(documentId);
    }

    public NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("VillageId", villageId);
        nbt.putString("Name", name);
        nbt.put("Center", NbtHelper.fromBlockPos(center));
        nbt.putString("OwnerUuid", ownerUuid);
        nbt.putString("OwnerName", ownerName);
        nbt.putString("OriginalDocumentId", originalDocumentId == null ? "" : originalDocumentId);

        NbtList pointsList = new NbtList();
        for (BlockPos point : points) {
            pointsList.add(NbtHelper.fromBlockPos(point));
        }
        nbt.put("Points", pointsList);

        NbtList holesList = new NbtList();
        for (List<BlockPos> hole : holes) {
            NbtList holePoints = new NbtList();
            for (BlockPos point : hole) {
                holePoints.add(NbtHelper.fromBlockPos(point));
            }

            NbtCompound holeNbt = new NbtCompound();
            holeNbt.put("Points", holePoints);
            holesList.add(holeNbt);
        }
        nbt.put("Holes", holesList);

        nbt.putInt("CachedResidents", cachedResidents);
        nbt.putString("KnightUuid", getKnightUuid());
        nbt.putString("KnightName", getKnightName());

        return nbt;
    }

    public static VillageData fromNbt(NbtCompound nbt) {
        String villageId = nbt.getString("VillageId");
        String name = nbt.getString("Name");
        BlockPos center = NbtHelper.toBlockPos(nbt.getCompound("Center"));
        String ownerUuid = nbt.getString("OwnerUuid");
        String ownerName = nbt.getString("OwnerName");
        String originalDocumentId = nbt.getString("OriginalDocumentId");

        List<BlockPos> points = new ArrayList<>();
        NbtList pointsList = nbt.getList("Points", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < pointsList.size(); i++) {
            points.add(NbtHelper.toBlockPos(pointsList.getCompound(i)));
        }

        VillageData data = new VillageData(
                villageId,
                name,
                center,
                points,
                ownerUuid,
                ownerName,
                originalDocumentId
        );

        // Нові поля: у старих світах їх немає, тоді лишаються значення за замовчуванням
        if (nbt.contains("Holes", NbtElement.LIST_TYPE)) {
            List<List<BlockPos>> holes = new ArrayList<>();
            NbtList holesList = nbt.getList("Holes", NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < holesList.size(); i++) {
                NbtList holePoints = holesList.getCompound(i).getList("Points", NbtElement.COMPOUND_TYPE);
                List<BlockPos> hole = new ArrayList<>();
                for (int j = 0; j < holePoints.size(); j++) {
                    hole.add(NbtHelper.toBlockPos(holePoints.getCompound(j)));
                }
                holes.add(hole);
            }
            data.setHoles(holes);
        }
        if (nbt.contains("CachedResidents", NbtElement.INT_TYPE)) {
            data.setCachedResidents(nbt.getInt("CachedResidents"));
        }
        data.setKnight(nbt.getString("KnightUuid"), nbt.getString("KnightName"));

        return data;
    }
}
