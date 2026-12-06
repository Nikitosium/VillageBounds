package hik1tka.vb.realm;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Королівство: група міст. Власник = King. */
public class KingdomData {
    private final String kingdomId;
    private String name;
    private final List<String> cityIds;
    private String ownerUuid;
    private String ownerName;

    public KingdomData(String kingdomId, String name, List<String> cityIds, String ownerUuid, String ownerName) {
        this.kingdomId = kingdomId;
        this.name = name;
        this.cityIds = new ArrayList<>(cityIds);
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
    }

    public static KingdomData createNew(String name, List<String> cityIds, String ownerUuid, String ownerName) {
        return new KingdomData(UUID.randomUUID().toString(), name, cityIds, ownerUuid, ownerName);
    }

    public String getKingdomId() {
        return kingdomId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<String> getCityIds() {
        return cityIds;
    }

    public String getOwnerUuid() {
        return ownerUuid;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public void setOwner(String ownerUuid, String ownerName) {
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
    }

    public NbtCompound toNbt() {
        NbtCompound nbt = new NbtCompound();
        nbt.putString("KingdomId", kingdomId);
        nbt.putString("Name", name);
        nbt.putString("OwnerUuid", ownerUuid);
        nbt.putString("OwnerName", ownerName);

        NbtList list = new NbtList();
        for (String id : cityIds) {
            list.add(NbtString.of(id));
        }
        nbt.put("CityIds", list);
        return nbt;
    }

    public static KingdomData fromNbt(NbtCompound nbt) {
        List<String> ids = new ArrayList<>();
        NbtList list = nbt.getList("CityIds", NbtElement.STRING_TYPE);
        for (int i = 0; i < list.size(); i++) {
            ids.add(list.getString(i));
        }

        return new KingdomData(
                nbt.getString("KingdomId"),
                nbt.getString("Name"),
                ids,
                nbt.getString("OwnerUuid"),
                nbt.getString("OwnerName")
        );
    }
}
