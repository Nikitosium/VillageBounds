package hik1tka.vb.territory;

import hik1tka.vb.config.VBConfig;
import hik1tka.vb.geometry.VillageGeometryUtil;
import hik1tka.vb.realm.CityData;
import hik1tka.vb.realm.CityFormation;
import hik1tka.vb.realm.KingdomData;
import hik1tka.vb.realm.RealmState;
import hik1tka.vb.village.VillageData;
import hik1tka.vb.village.VillageState;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Невидимий чанклоадер територій. Поки гравець стоїть на території (з буфером) свого села, міста або
 * королівства, чанки цієї території тримаються «живими» через тимчасові закладки (tickets):
 * закладка сама зникає за кілька секунд, якщо її не подовжувати. Вийшов із території, і все саме
 * вивантажується; навіть після краша нічого не лишається завантаженим назавжди.
 *
 * Заодно оновлює кеш кількості жителів села (потрібен, щоб місто могло утворитись з сіл,
 * які в цей момент не завантажені).
 */
public final class TerritoryLoader {
    /** Скільки тіків усі чанки села мають простояти завантаженими, перш ніж рахувати жителів. */
    private static final long STABLE_TICKS = 60;

    private static ChunkTicketType<ChunkPos> ticketType;

    /** villageId -> тік сервера, з якого всі чанки села завантажені. */
    private static final Map<String, Long> LOADED_SINCE = new HashMap<>();

    private TerritoryLoader() {
    }

    public static void register() {
        ticketType = ChunkTicketType.create(
                "villagebounds_territory",
                Comparator.comparingLong(ChunkPos::toLong),
                VBConfig.get().ticketExpiryTicks
        );

        ServerTickEvents.END_SERVER_TICK.register(TerritoryLoader::onTick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            LOADED_SINCE.clear();
            TerritoryChunks.clear();
        });
    }

    /** Чи всі чанки села вже достатньо довго завантажені, щоб жителям можна було вірити. */
    public static boolean isStablyLoaded(MinecraftServer server, VillageData village) {
        Long since = LOADED_SINCE.get(village.getVillageId());
        return since != null && server.getTicks() - since >= STABLE_TICKS;
    }

    private static void onTick(MinecraftServer server) {
        VBConfig config = VBConfig.get();
        if (!config.chunkLoaderEnabled || server.getTicks() % config.loaderUpdateIntervalTicks != 0) {
            return;
        }

        ServerWorld overworld = server.getOverworld();
        VillageState villages = VillageState.getServerState(overworld);
        RealmState realms = RealmState.get(overworld);

        long now = server.getTicks();
        Set<String> active = new HashSet<>();

        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (player.getServerWorld() != overworld) {
                continue;
            }

            List<VillageData> scope = findScope(player, villages, realms, config);
            if (scope.isEmpty()) {
                continue;
            }

            keepLoaded(server, overworld, player, scope, config);

            for (VillageData village : scope) {
                active.add(village.getVillageId());
                updateCensus(overworld, villages, village, now);
            }
        }

        // Села, які цього разу ніхто не тримає, більше не вважаються «завантаженими»
        LOADED_SINCE.keySet().retainAll(active);
    }

    /**
     * Що саме тримати живим для гравця: королівство, якщо гравець його король; інакше місто, якщо він барон;
     * інакше лише село, якщо він його власник. Працює, тільки коли гравець стоїть біля такого села.
     */
    private static List<VillageData> findScope(
            ServerPlayerEntity player,
            VillageState villages,
            RealmState realms,
            VBConfig config
    ) {
        String uuid = player.getUuidAsString();
        Set<VillageData> scope = new LinkedHashSet<>();

        for (VillageData village : villages.getAllVillages()) {
            if (!VillageGeometryUtil.isInsideOrNearPolygon(
                    player.getBlockPos(), village.getEffectivePoints(), config.territoryBuffer)) {
                continue;
            }

            CityData city = realms.findCityOfVillage(village.getVillageId());
            KingdomData kingdom = city == null ? null : realms.findKingdomOfCity(city.getCityId());

            if (kingdom != null && uuid.equals(kingdom.getOwnerUuid())) {
                for (String cityId : kingdom.getCityIds()) {
                    CityData kingdomCity = realms.getCity(cityId);
                    if (kingdomCity != null) {
                        addVillages(scope, villages, kingdomCity);
                    }
                }
            } else if (city != null && uuid.equals(city.getOwnerUuid())) {
                addVillages(scope, villages, city);
            } else if (uuid.equals(village.getOwnerUuid())) {
                scope.add(village);
            }
        }

        return new ArrayList<>(scope);
    }

    private static void addVillages(Set<VillageData> scope, VillageState villages, CityData city) {
        for (String villageId : city.getVillageIds()) {
            VillageData village = villages.getVillageById(villageId);
            if (village != null) {
                scope.add(village);
            }
        }
    }

    /** Ставить/подовжує закладки на чанки території: найближчі до гравця першими, не більше ліміту. */
    private static void keepLoaded(
            MinecraftServer server,
            ServerWorld world,
            ServerPlayerEntity player,
            List<VillageData> scope,
            VBConfig config
    ) {
        Set<Long> wanted = new HashSet<>();
        for (VillageData village : scope) {
            for (long packed : TerritoryChunks.get(village)) {
                wanted.add(packed);
            }
        }

        ChunkPos center = player.getChunkPos();

        // Чанки впритул до гравця й так завантажені ванілою: вони не їдять наш ліміт
        int vanillaRadius = Math.max(0, server.getPlayerManager().getSimulationDistance() - 2);

        List<ChunkPos> extra = new ArrayList<>();
        for (long packed : wanted) {
            ChunkPos pos = new ChunkPos(packed);
            if (Math.max(Math.abs(pos.x - center.x), Math.abs(pos.z - center.z)) <= vanillaRadius) {
                continue;
            }
            extra.add(pos);
        }

        extra.sort(Comparator.comparingLong(pos -> distanceSquared(pos, center)));

        ServerChunkManager manager = world.getChunkManager();
        int limit = Math.min(extra.size(), config.maxChunksPerPlayer);
        for (int i = 0; i < limit; i++) {
            ChunkPos pos = extra.get(i);
            manager.addTicket(ticketType, pos, config.ticketRadius, pos);
        }
    }

    private static long distanceSquared(ChunkPos a, ChunkPos b) {
        long dx = a.x - b.x;
        long dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    /** Оновлює збережену кількість жителів, коли село повністю завантажене вже деякий час. */
    private static void updateCensus(ServerWorld world, VillageState villages, VillageData village, long now) {
        long[] chunks = TerritoryChunks.get(village);
        String id = village.getVillageId();

        if (chunks.length == 0 || !allLoaded(world, chunks)) {
            LOADED_SINCE.remove(id);
            return;
        }

        Long since = LOADED_SINCE.putIfAbsent(id, now);
        if (since == null || now - since < STABLE_TICKS) {
            return;
        }

        int residents = CityFormation.countResidents(world, village);
        if (residents != village.getCachedResidents()) {
            village.setCachedResidents(residents);
            villages.markDirty();
        }
    }

    private static boolean allLoaded(ServerWorld world, long[] chunks) {
        ServerChunkManager manager = world.getChunkManager();
        for (long packed : chunks) {
            ChunkPos pos = new ChunkPos(packed);
            if (!manager.isChunkLoaded(pos.x, pos.z)) {
                return false;
            }
        }
        return true;
    }
}
