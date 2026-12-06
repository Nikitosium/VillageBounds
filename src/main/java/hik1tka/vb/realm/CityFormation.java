package hik1tka.vb.realm;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.VillageData;
import hik1tka.vb.VillageGeometryUtil;
import hik1tka.vb.VillageState;
import hik1tka.vb.item.ProjectStorage;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Утворення міста: у папці/портфелі гравця лежать проєкти щонайменше {@link #MIN_VILLAGES_FOR_CITY} сіл,
 * гравець власник кожного з них, і в кожному селі не менше {@link #MIN_RESIDENTS_PER_VILLAGE} жителів.
 * 10 це НИЖНЯ межа (10 і більше), 5 таких сіл і утворюють місто.
 * Жителі = сутності з тега villagebounds:citizens (зараз villager + guardvillagers:guard).
 *
 * Кількість жителів береться зі збереженого в селі підрахунку (його оновлює TerritoryLoader, коли гравець
 * стоїть у селі), тому всім п'яти селам не треба бути завантаженими одночасно.
 */
public final class CityFormation {
    public static final int MIN_VILLAGES_FOR_CITY = 5;
    public static final int MIN_RESIDENTS_PER_VILLAGE = 10;

    private static final int CHECK_INTERVAL_TICKS = 100;

    public static final TagKey<EntityType<?>> CITIZENS =
            TagKey.of(RegistryKeys.ENTITY_TYPE, new Identifier(VillageBounds.MOD_ID, "citizens"));

    /** Щоб не спамити в чат: пам'ятаємо, про яку проблему вже казали кожному гравцю. */
    private static final Map<UUID, String> LAST_REPORT = new HashMap<>();

    private CityFormation() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % CHECK_INTERVAL_TICKS != 0) {
                return;
            }

            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                checkPlayer(server, player);
            }
        });
    }

    private static void checkPlayer(MinecraftServer server, ServerPlayerEntity player) {
        List<ItemStack> candidates = new ArrayList<>(player.getInventory().main);
        candidates.addAll(player.getInventory().offHand);

        for (ItemStack stack : candidates) {
            if (!ProjectStorage.isContainer(stack)) {
                continue;
            }

            List<ItemStack> projects = ProjectStorage.read(stack);
            if (projects.size() < MIN_VILLAGES_FOR_CITY) {
                continue;
            }

            tryFormCity(server, player, projects);
        }
    }

    private static void tryFormCity(MinecraftServer server, ServerPlayerEntity player, List<ItemStack> projects) {
        ServerWorld overworld = server.getOverworld();
        VillageState villages = VillageState.getServerState(overworld);
        RealmState realms = RealmState.get(overworld);

        // Збираємо села із завершених проєктів
        Set<String> villageIds = new LinkedHashSet<>();
        for (ItemStack project : projects) {
            NbtCompound nbt = project.getNbt();
            if (nbt != null && nbt.getBoolean("ProjectUsed") && nbt.contains("VillageId")) {
                villageIds.add(nbt.getString("VillageId"));
            }
        }

        if (villageIds.size() < MIN_VILLAGES_FOR_CITY) {
            return;
        }

        // Усі села вже в одному місті: нічого робити
        CityData existing = null;
        boolean allInSameCity = true;
        for (String id : villageIds) {
            CityData city = realms.findCityOfVillage(id);
            if (city == null || (existing != null && existing != city)) {
                allInSameCity = false;
                break;
            }
            existing = city;
        }
        if (allInSameCity) {
            return;
        }

        List<String> problems = new ArrayList<>();
        StringBuilder signature = new StringBuilder();
        List<VillageData> villageList = new ArrayList<>();
        String playerUuid = player.getUuidAsString();

        for (String id : villageIds) {
            VillageData village = villages.getVillageById(id);

            if (village == null) {
                problems.add("Документ посилається на село, якого більше немає.");
                signature.append(id).append(":missing;");
                continue;
            }

            villageList.add(village);

            if (realms.findCityOfVillage(id) != null) {
                problems.add("Село «" + village.getName() + "» вже входить до іншого міста.");
                signature.append(id).append(":incity;");
            } else if (!playerUuid.equals(village.getOwnerUuid())) {
                problems.add("Ти не власник села «" + village.getName() + "».");
                signature.append(id).append(":notowner;");
            } else {
                int residents = village.getCachedResidents();
                if (residents < 0) {
                    problems.add("У селі «" + village.getName() + "» ще не підраховано жителів: "
                            + "побудь у ньому кілька секунд.");
                    signature.append(id).append(":uncounted;");
                } else if (residents < MIN_RESIDENTS_PER_VILLAGE) {
                    problems.add("У селі «" + village.getName() + "» " + residents + " з "
                            + MIN_RESIDENTS_PER_VILLAGE + " жителів.");
                    signature.append(id).append(":residents;");
                }
            }
        }

        if (!problems.isEmpty()) {
            String sig = signature.toString();
            if (!sig.equals(LAST_REPORT.get(player.getUuid()))) {
                LAST_REPORT.put(player.getUuid(), sig);
                player.sendMessage(Text.literal("Місто ще не утворилось:").formatted(Formatting.GOLD));
                for (String problem : problems) {
                    player.sendMessage(Text.literal("- " + problem).formatted(Formatting.GRAY));
                }
            }
            return;
        }

        LAST_REPORT.remove(player.getUuid());

        String cityName = "Місто " + villageList.get(0).getName();
        CityData city = realms.createCity(cityName, new ArrayList<>(villageIds), playerUuid, player.getName().getString());

        player.sendMessage(Text.literal("Села об'єднались у місто «" + city.getName() + "». Ти його барон.")
                .formatted(Formatting.GOLD));
    }

    /** Прямокутник, що охоплює полігон села по всій висоті світу; null, якщо полігон некоректний. */
    public static Box boundingBox(ServerWorld world, VillageData village) {
        List<BlockPos> polygon = village.getEffectivePoints();
        if (polygon == null || polygon.size() < 3) {
            return null;
        }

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

        return new Box(minX, world.getBottomY(), minZ, maxX + 1, world.getTopY(), maxZ + 1);
    }

    /** Рахує тільки вже завантажених жителів у межах полігона села. */
    public static int countResidents(ServerWorld world, VillageData village) {
        Box box = boundingBox(world, village);
        if (box == null) {
            return 0;
        }

        List<BlockPos> polygon = village.getEffectivePoints();

        return world.getEntitiesByClass(
                LivingEntity.class,
                box,
                entity -> entity.isAlive()
                        && entity.getType().isIn(CITIZENS)
                        && VillageGeometryUtil.isPointInsidePolygonXZ(entity.getX(), entity.getZ(), polygon)
        ).size();
    }
}
