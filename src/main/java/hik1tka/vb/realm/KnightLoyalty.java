package hik1tka.vb.realm;

import hik1tka.vb.VillageData;
import hik1tka.vb.VillageGeometryUtil;
import hik1tka.vb.VillageState;
import hik1tka.vb.config.VBConfig;
import hik1tka.vb.item.ProjectStorage;
import hik1tka.vb.item.SettlementProjectItem;
import hik1tka.vb.territory.TerritoryLoader;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Лицар села. Гравець стає лицарем, якщо одночасно:
 * 1) він тримає оригінальний документ села (в інвентарі, папці чи портфелі) і є його власником;
 * 2) він стоїть на території цього села;
 * 3) щонайменше loyaltyShare (80%) дорослих жителів має до нього репутацію не нижче loyaltyThreshold (15).
 *
 * Репутація = ванільні плітки жителя про гравця (VillagerGossips), саме їх змінює і показує Thief.
 * Лицар у села лише один: поки він є, інші лицарями не стають. Титул скидається, коли змінюється власник села.
 */
public final class KnightLoyalty {
    /** Щоб не спамити в чат: пам'ятаємо останній показаний прогрес для кожного гравця. */
    private static final Map<UUID, String> LAST_REPORT = new HashMap<>();

    private KnightLoyalty() {
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % VBConfig.get().loyaltyCheckIntervalTicks != 0) {
                return;
            }

            for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                check(server, player);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_REPORT.clear());
    }

    private static void check(MinecraftServer server, ServerPlayerEntity player) {
        ServerWorld overworld = server.getOverworld();
        if (player.getServerWorld() != overworld) {
            return;
        }

        VillageState villages = VillageState.getServerState(overworld);
        Set<String> handled = new HashSet<>();

        for (ItemStack document : collectDocuments(player)) {
            if (!SettlementProjectItem.canManage(player, document)) {
                continue;
            }

            String villageId = SettlementProjectItem.getVillageId(document);
            if (!handled.add(villageId)) {
                continue;
            }

            VillageData village = villages.getVillageById(villageId);
            if (village != null) {
                evaluate(server, overworld, villages, player, village);
            }
        }
    }

    private static List<ItemStack> collectDocuments(ServerPlayerEntity player) {
        List<ItemStack> stacks = new ArrayList<>(player.getInventory().main);
        stacks.addAll(player.getInventory().offHand);

        List<ItemStack> documents = new ArrayList<>();
        for (ItemStack stack : stacks) {
            if (ProjectStorage.isProject(stack)) {
                documents.add(stack);
            } else if (ProjectStorage.isContainer(stack)) {
                documents.addAll(ProjectStorage.read(stack));
            }
        }
        return documents;
    }

    private static void evaluate(
            MinecraftServer server,
            ServerWorld world,
            VillageState villages,
            ServerPlayerEntity player,
            VillageData village
    ) {
        // У села вже є лицар (можливо, це ти сам): другого не буде
        if (village.hasKnight()) {
            return;
        }

        List<BlockPos> polygon = village.getEffectivePoints();
        if (polygon == null || polygon.size() < 3
                || !VillageGeometryUtil.isPointInsidePolygonXZ(player.getX(), player.getZ(), polygon)) {
            return;
        }

        // Чекаємо, поки село повністю завантажиться, інакше частину жителів ми просто не побачимо
        if (!TerritoryLoader.isStablyLoaded(server, village)) {
            return;
        }

        Box box = CityFormation.boundingBox(world, village);
        if (box == null) {
            return;
        }

        // Діти ще не мають власних плітків, тому рахуємо тільки дорослих
        List<VillagerEntity> villagers = world.getEntitiesByClass(
                VillagerEntity.class,
                box,
                villager -> villager.isAlive()
                        && !villager.isBaby()
                        && VillageGeometryUtil.isPointInsidePolygonXZ(villager.getX(), villager.getZ(), polygon)
        );

        int total = villagers.size();
        if (total == 0) {
            return;
        }

        VBConfig config = VBConfig.get();
        int loyal = 0;
        for (VillagerEntity villager : villagers) {
            int reputation = villager.getGossip().getReputationFor(player.getUuid(), type -> true);
            if (reputation >= config.loyaltyThreshold) {
                loyal++;
            }
        }

        int required = Math.max(1, (int) Math.ceil(total * config.loyaltyShare - 1e-9));

        if (loyal >= required) {
            villages.setKnight(village.getVillageId(), player.getUuidAsString(), player.getName().getString());
            LAST_REPORT.remove(player.getUuid());
            player.sendMessage(Text.literal("Жителі села «" + village.getName() + "» довіряють тобі ("
                            + loyal + " з " + total + " мають репутацію " + config.loyaltyThreshold
                            + "+). Ти став лицарем цього села.")
                    .formatted(Formatting.GOLD));
            return;
        }

        String report = village.getVillageId() + ":" + loyal + "/" + total;
        if (!report.equals(LAST_REPORT.get(player.getUuid()))) {
            LAST_REPORT.put(player.getUuid(), report);
            player.sendMessage(Text.literal("Село «" + village.getName() + "»: тебе люблять " + loyal + " з "
                            + total + " жителів (репутація " + config.loyaltyThreshold + "+). Потрібно: "
                            + required + ".")
                    .formatted(Formatting.GRAY));
        }
    }
}
