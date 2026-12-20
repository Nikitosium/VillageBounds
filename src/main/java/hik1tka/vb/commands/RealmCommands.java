package hik1tka.vb.commands;

import hik1tka.vb.realm.CityData;
import hik1tka.vb.realm.KingdomData;
import hik1tka.vb.realm.RealmState;
import hik1tka.vb.realm.Title;
import hik1tka.vb.village.VillageData;
import hik1tka.vb.village.VillageState;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Команди для міст, королівств і титулів:
 * /vb setTitle Knight|Baron|King <ціль> <id села/міста/королівства>
 * /vb kingdom create <назва> <id міста>
 * /vb kingdom addCity <id королівства> <id міста>
 * /vb realms
 */
public final class RealmCommands {
    private static final int ADMIN_LEVEL = 3;

    private RealmCommands() {
    }

    public static void attach(LiteralArgumentBuilder<ServerCommandSource> root) {
        // Brigadier чутливий до регістру, тому реєструємо обидва написання
        for (String name : new String[]{"setTitle"}) {
            root.then(CommandManager.literal(name)
                    .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                    .then(CommandManager.argument("title", StringArgumentType.word())
                            .suggests((context, builder) -> CommandSource.suggestMatching(
                                    List.of("Knight", "Baron", "King"), builder))
                            .then(CommandManager.argument("targets", EntityArgumentType.entities())
                                    .then(CommandManager.argument("id", StringArgumentType.word())
                                            .suggests(RealmCommands::suggestTitleIds)
                                            .executes(RealmCommands::setTitle)))));
        }

        root.then(CommandManager.literal("kingdom")
                .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                .then(CommandManager.literal("create")
                        .then(CommandManager.argument("name", StringArgumentType.string())
                                .then(CommandManager.argument("cityId", StringArgumentType.word())
                                        .suggests((context, builder) -> CommandSource.suggestMatching(
                                                cityIds(context.getSource().getWorld()), builder))
                                        .executes(RealmCommands::createKingdom))))
                .then(CommandManager.literal("addCity")
                        .then(CommandManager.argument("kingdomId", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSource.suggestMatching(
                                        kingdomIds(context.getSource().getWorld()), builder))
                                .then(CommandManager.argument("cityId", StringArgumentType.word())
                                        .suggests((context, builder) -> CommandSource.suggestMatching(
                                                cityIds(context.getSource().getWorld()), builder))
                                        .executes(RealmCommands::addCityToKingdom)))));

        root.then(CommandManager.literal("realms")
                .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                .executes(RealmCommands::listRealms));
    }

    // ---------------------- підказки ----------------------

    private static List<String> cityIds(ServerWorld world) {
        List<String> ids = new ArrayList<>();
        for (CityData city : RealmState.get(world).getAllCities()) {
            ids.add(city.getCityId());
        }
        return ids;
    }

    private static List<String> kingdomIds(ServerWorld world) {
        List<String> ids = new ArrayList<>();
        for (KingdomData kingdom : RealmState.get(world).getAllKingdoms()) {
            ids.add(kingdom.getKingdomId());
        }
        return ids;
    }

    private static CompletableFuture<Suggestions> suggestTitleIds(
            CommandContext<ServerCommandSource> context,
            SuggestionsBuilder builder
    ) {
        Title title;
        try {
            title = Title.fromString(StringArgumentType.getString(context, "title"));
        } catch (IllegalArgumentException e) {
            title = null;
        }

        if (title == null) {
            return builder.buildFuture();
        }

        ServerWorld world = context.getSource().getWorld();
        List<String> ids = new ArrayList<>();

        switch (title) {
            case KNIGHT -> {
                for (VillageData village : VillageState.getServerState(world).getAllVillages()) {
                    ids.add(village.getVillageId());
                }
            }
            case BARON -> ids.addAll(cityIds(world));
            case KING -> ids.addAll(kingdomIds(world));
        }

        return CommandSource.suggestMatching(ids, builder);
    }

    // ---------------------- /vb setTitle ----------------------

    private static int setTitle(CommandContext<ServerCommandSource> context) throws CommandSyntaxException {
        ServerCommandSource source = context.getSource();

        Title title = Title.fromString(StringArgumentType.getString(context, "title"));
        if (title == null) {
            source.sendError(Text.literal("Невідомий титул. Доступні: Knight, Baron, King."));
            return 0;
        }

        Collection<? extends Entity> targets = EntityArgumentType.getEntities(context, "targets");
        if (targets.size() != 1) {
            source.sendError(Text.literal("Титул може мати лише один власник: вибери рівно одну сутність (зараз: "
                    + targets.size() + ")."));
            return 0;
        }

        Entity target = targets.iterator().next();
        String id = StringArgumentType.getString(context, "id");
        String ownerUuid = target.getUuidAsString();
        String ownerName = target.getName().getString();

        ServerWorld world = source.getServer().getOverworld();
        String realmName;
        String previousOwner;

        if (title == Title.KNIGHT) {
            VillageState villages = VillageState.getServerState(world);
            VillageData village = villages.getVillageById(id);
            if (village == null) {
                source.sendError(Text.literal("Села з таким id немає."));
                return 0;
            }
            realmName = village.getName();
            previousOwner = village.getOwnerName();
            villages.transferOwnership(id, ownerUuid, ownerName);
            // Адмін-команда ставить і власником, і лицарем одразу
            villages.setKnight(id, ownerUuid, ownerName);
        } else if (title == Title.BARON) {
            RealmState realms = RealmState.get(world);
            CityData city = realms.getCity(id);
            if (city == null) {
                source.sendError(Text.literal("Міста з таким id немає."));
                return 0;
            }
            realmName = city.getName();
            previousOwner = city.getOwnerName();
            realms.setCityOwner(id, ownerUuid, ownerName);
        } else {
            RealmState realms = RealmState.get(world);
            KingdomData kingdom = realms.getKingdom(id);
            if (kingdom == null) {
                source.sendError(Text.literal("Королівства з таким id немає."));
                return 0;
            }
            realmName = kingdom.getName();
            previousOwner = kingdom.getOwnerName();
            realms.setKingdomOwner(id, ownerUuid, ownerName);
        }

        String previous = (previousOwner == null || previousOwner.isEmpty()) ? "ніхто" : previousOwner;
        source.sendFeedback(
                () -> Text.literal(ownerName + " тепер " + title.getId() + " «" + realmName
                        + "» (раніше: " + previous + ").").formatted(Formatting.GOLD),
                true
        );
        return 1;
    }

    // ---------------------- /vb kingdom ----------------------

    private static int createKingdom(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerWorld world = source.getServer().getOverworld();
        RealmState realms = RealmState.get(world);

        String name = StringArgumentType.getString(context, "name");
        String cityId = StringArgumentType.getString(context, "cityId");

        CityData city = realms.getCity(cityId);
        if (city == null) {
            source.sendError(Text.literal("Міста з таким id немає."));
            return 0;
        }

        if (realms.findKingdomOfCity(cityId) != null) {
            source.sendError(Text.literal("Це місто вже входить до королівства."));
            return 0;
        }

        // Власник нового королівства це власник його першого міста; змінюється через /vb setTitle King
        KingdomData kingdom = realms.createKingdom(name, cityId, city.getOwnerUuid(), city.getOwnerName());
        source.sendFeedback(
                () -> Text.literal("Створено королівство «" + kingdom.getName() + "» (id: " + kingdom.getKingdomId() + ").")
                        .formatted(Formatting.GOLD),
                true
        );
        return 1;
    }

    private static int addCityToKingdom(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerWorld world = source.getServer().getOverworld();
        RealmState realms = RealmState.get(world);

        String kingdomId = StringArgumentType.getString(context, "kingdomId");
        String cityId = StringArgumentType.getString(context, "cityId");

        if (realms.getKingdom(kingdomId) == null) {
            source.sendError(Text.literal("Королівства з таким id немає."));
            return 0;
        }
        if (realms.getCity(cityId) == null) {
            source.sendError(Text.literal("Міста з таким id немає."));
            return 0;
        }
        if (realms.findKingdomOfCity(cityId) != null) {
            source.sendError(Text.literal("Це місто вже входить до королівства."));
            return 0;
        }

        realms.addCityToKingdom(kingdomId, cityId);
        source.sendFeedback(() -> Text.literal("Місто додано до королівства.").formatted(Formatting.GOLD), true);
        return 1;
    }

    // ---------------------- /vb realms ----------------------

    private static int listRealms(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        RealmState realms = RealmState.get(source.getServer().getOverworld());

        List<CityData> cities = realms.getAllCities();
        List<KingdomData> kingdoms = realms.getAllKingdoms();

        List<VillageData> knighted = new ArrayList<>();
        for (VillageData village : VillageState.getServerState(source.getServer().getOverworld()).getAllVillages()) {
            if (village.hasKnight()) {
                knighted.add(village);
            }
        }

        if (cities.isEmpty() && kingdoms.isEmpty() && knighted.isEmpty()) {
            source.sendFeedback(() -> Text.literal("Міст і королівств поки немає.").formatted(Formatting.GRAY), false);
            return 1;
        }

        for (CityData city : cities) {
            source.sendFeedback(
                    () -> Text.literal("Місто «" + city.getName() + "» (сіл: " + city.getVillageIds().size()
                            + ", барон: " + city.getOwnerName() + ") id: " + city.getCityId())
                            .formatted(Formatting.YELLOW),
                    false
            );
        }

        for (KingdomData kingdom : kingdoms) {
            source.sendFeedback(
                    () -> Text.literal("Королівство «" + kingdom.getName() + "» (міст: " + kingdom.getCityIds().size()
                            + ", король: " + kingdom.getOwnerName() + ") id: " + kingdom.getKingdomId())
                            .formatted(Formatting.AQUA),
                    false
            );
        }

        for (VillageData village : knighted) {
            source.sendFeedback(
                    () -> Text.literal("Село «" + village.getName() + "» (лицар: " + village.getKnightName()
                            + ", жителів: " + (village.getCachedResidents() < 0 ? "?" : village.getCachedResidents())
                            + ") id: " + village.getVillageId())
                            .formatted(Formatting.GREEN),
                    false
            );
        }

        return 1;
    }
}
