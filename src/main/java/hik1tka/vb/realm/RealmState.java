package hik1tka.vb.realm;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.PersistentState;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Міста та королівства. Окремо від VillageState, щоб не чіпати формат збережених сіл.
 * Власник села (Knight) лежить у VillageData, власник міста (Baron) у CityData,
 * власник королівства (King) у KingdomData.
 */
public class RealmState extends PersistentState {
    private final Map<String, CityData> cities = new LinkedHashMap<>();
    private final Map<String, KingdomData> kingdoms = new LinkedHashMap<>();

    public static RealmState fromNbt(NbtCompound nbt) {
        RealmState state = new RealmState();

        NbtList cityList = nbt.getList("Cities", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < cityList.size(); i++) {
            CityData city = CityData.fromNbt(cityList.getCompound(i));
            state.cities.put(city.getCityId(), city);
        }

        NbtList kingdomList = nbt.getList("Kingdoms", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < kingdomList.size(); i++) {
            KingdomData kingdom = KingdomData.fromNbt(kingdomList.getCompound(i));
            state.kingdoms.put(kingdom.getKingdomId(), kingdom);
        }

        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList cityList = new NbtList();
        for (CityData city : cities.values()) {
            cityList.add(city.toNbt());
        }
        nbt.put("Cities", cityList);

        NbtList kingdomList = new NbtList();
        for (KingdomData kingdom : kingdoms.values()) {
            kingdomList.add(kingdom.toNbt());
        }
        nbt.put("Kingdoms", kingdomList);

        return nbt;
    }

    public static RealmState get(ServerWorld world) {
        return world.getServer()
                .getOverworld()
                .getPersistentStateManager()
                .getOrCreate(RealmState::fromNbt, RealmState::new, "village_bounds_realms");
    }

    // ---------------------- міста ----------------------

    public CityData getCity(String cityId) {
        return cities.get(cityId);
    }

    public List<CityData> getAllCities() {
        return new ArrayList<>(cities.values());
    }

    public CityData findCityOfVillage(String villageId) {
        for (CityData city : cities.values()) {
            if (city.getVillageIds().contains(villageId)) {
                return city;
            }
        }
        return null;
    }

    public CityData createCity(String name, List<String> villageIds, String ownerUuid, String ownerName) {
        CityData city = CityData.createNew(name, villageIds, ownerUuid, ownerName);
        cities.put(city.getCityId(), city);
        markDirty();
        return city;
    }

    public boolean setCityOwner(String cityId, String ownerUuid, String ownerName) {
        CityData city = cities.get(cityId);
        if (city == null) {
            return false;
        }
        city.setOwner(ownerUuid, ownerName);
        markDirty();
        return true;
    }

    /**
     * Село видалили: прибираємо його з міста. Якщо в місті лишилось менше сіл, ніж потрібно,
     * місто розпадається (і зникає з королівства).
     */
    public void onVillageRemoved(String villageId) {
        List<String> dissolved = new ArrayList<>();

        for (CityData city : cities.values()) {
            if (city.getVillageIds().remove(villageId)) {
                markDirty();
                if (city.getVillageIds().size() < CityFormation.MIN_VILLAGES_FOR_CITY) {
                    dissolved.add(city.getCityId());
                }
            }
        }

        for (String cityId : dissolved) {
            dissolveCity(cityId);
        }
    }

    public void dissolveCity(String cityId) {
        if (cities.remove(cityId) == null) {
            return;
        }

        Iterator<KingdomData> it = kingdoms.values().iterator();
        while (it.hasNext()) {
            KingdomData kingdom = it.next();
            kingdom.getCityIds().remove(cityId);
            if (kingdom.getCityIds().isEmpty()) {
                it.remove();
            }
        }

        markDirty();
    }

    // ---------------------- королівства ----------------------

    public KingdomData getKingdom(String kingdomId) {
        return kingdoms.get(kingdomId);
    }

    public List<KingdomData> getAllKingdoms() {
        return new ArrayList<>(kingdoms.values());
    }

    public KingdomData findKingdomOfCity(String cityId) {
        for (KingdomData kingdom : kingdoms.values()) {
            if (kingdom.getCityIds().contains(cityId)) {
                return kingdom;
            }
        }
        return null;
    }

    public KingdomData createKingdom(String name, String firstCityId, String ownerUuid, String ownerName) {
        KingdomData kingdom = KingdomData.createNew(name, List.of(firstCityId), ownerUuid, ownerName);
        kingdoms.put(kingdom.getKingdomId(), kingdom);
        markDirty();
        return kingdom;
    }

    public boolean addCityToKingdom(String kingdomId, String cityId) {
        KingdomData kingdom = kingdoms.get(kingdomId);
        if (kingdom == null || !cities.containsKey(cityId) || kingdom.getCityIds().contains(cityId)) {
            return false;
        }
        kingdom.getCityIds().add(cityId);
        markDirty();
        return true;
    }

    public boolean setKingdomOwner(String kingdomId, String ownerUuid, String ownerName) {
        KingdomData kingdom = kingdoms.get(kingdomId);
        if (kingdom == null) {
            return false;
        }
        kingdom.setOwner(ownerUuid, ownerName);
        markDirty();
        return true;
    }
}
