package hik1tka.vb.realm;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Місто: кілька сіл (від 5), що злились в одне ціле. Власник = Baron. */
public class CityData {
    private final String cityId;
    private String name;
    private final List<String> villageIds;
    private String ownerUuid;
    private String ownerName;

    public CityData(String cityId, String name, List<String> villageIds, String ownerUuid, String ownerName) {
        this.cityId = cityId;
        this.name = name;
        this.villageIds = new ArrayList<>(villageIds);
        this.ownerUuid = ownerUuid;
        this.ownerName = ownerName;
    }

    public static CityData createNew(String name, List<String> villageIds, String ownerUuid, String ownerName) {
        return new CityData(UUID.randomUUID().toString(), name, villageIds, ownerUuid, ownerName);
    }

    public String getCityId() {
        return cityId;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<String> getVillageIds() {
        return villageIds;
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
        nbt.putString("CityId", cityId);
        nbt.putString("Name", name);
        nbt.putString("OwnerUuid", ownerUuid);
        nbt.putString("OwnerName", ownerName);

        NbtList list = new NbtList();
        for (String id : villageIds) {
            list.add(NbtString.of(id));
        }
        nbt.put("VillageIds", list);
        return nbt;
    }

    public static CityData fromNbt(NbtCompound nbt) {
        List<String> ids = new ArrayList<>();
        NbtList list = nbt.getList("VillageIds", NbtElement.STRING_TYPE);
        for (int i = 0; i < list.size(); i++) {
            ids.add(list.getString(i));
        }

        return new CityData(
                nbt.getString("CityId"),
                nbt.getString("Name"),
                ids,
                nbt.getString("OwnerUuid"),
                nbt.getString("OwnerName")
        );
    }
}
