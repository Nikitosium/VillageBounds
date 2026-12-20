package hik1tka.vb.commands;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.item.SettlementProjectItem;
import hik1tka.vb.network.ServerNetworking;
import hik1tka.vb.village.VillageData;
import hik1tka.vb.village.VillageSpawnRules;
import hik1tka.vb.village.VillageState;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.command.CommandSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class VillageBoundsServerCommands {

    /** Пакет сервер -> клієнт: перемкнути показ буфера. */
    public static final Identifier TOGGLE_BUFFER_ID = new Identifier(VillageBounds.MOD_ID, "toggle_buffer");

    /** Чити (у синглі) / оп-рівень 2 на сервері. */
    private static final int CHEATS_LEVEL = 2;
    /** Видалення територій: тільки адмін (оп-рівень 3+; у синглі з читами це рівень 4). */
    private static final int ADMIN_LEVEL = 3;

    /** Скільки тіків показуємо точки спавну після /vb SRSP (30 секунд). */
    private static final int SPAWN_POINTS_SHOW_TICKS = 600;
    /** Гравець -> тік сервера, до якого показуємо точки. */
    private static final Map<UUID, Integer> SPAWN_POINT_VIEWERS = new HashMap<>();

    public static void register() {
        // Малюємо колони частинок на місцях спавну рейдерів тим, хто викликав /vb SRSP
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (SPAWN_POINT_VIEWERS.isEmpty() || server.getTicks() % 10 != 0) {
                return;
            }

            Iterator<Map.Entry<UUID, Integer>> it = SPAWN_POINT_VIEWERS.entrySet().iterator();

            while (it.hasNext()) {
                Map.Entry<UUID, Integer> entry = it.next();
                ServerPlayerEntity player = server.getPlayerManager().getPlayer(entry.getKey());

                if (player == null || server.getTicks() > entry.getValue()) {
                    it.remove();
                    continue;
                }

                drawSpawnColumns(player);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            LiteralArgumentBuilder<ServerCommandSource> root = CommandManager.literal("vb")
                    .requires(source -> source.hasPermissionLevel(CHEATS_LEVEL))

                    // /vb showbuffer
                    .then(CommandManager.literal("showbuffer")
                            .executes(VillageBoundsServerCommands::toggleBuffer))

                    // /vb remove_territory [page]  і  /vb remove_territory <id>
                    .then(CommandManager.literal("remove_territory")
                            .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                            .executes(context -> listVillages(context, 1))
                            .then(CommandManager.argument("page", IntegerArgumentType.integer(1))
                                    .executes(context -> listVillages(context, IntegerArgumentType.getInteger(context, "page"))))
                            .then(CommandManager.argument("uuid", StringArgumentType.string())
                                    .suggests((context, builder) -> CommandSource.suggestMatching(
                                            VillageState.getServerState(context.getSource().getWorld())
                                                    .getAllVillages().stream().map(VillageData::getVillageId),
                                            builder))
                                    .executes(context -> removeVillage(
                                            context,
                                            StringArgumentType.getString(context, "uuid")))));

            // Регістр у Brigadier має значення, тому реєструємо обидва варіанти
            for (String name : new String[]{"RADE"}) {
                root.then(CommandManager.literal(name).executes(VillageBoundsServerCommands::startRaid));
            }

            for (String name : new String[]{"SRSP","ShowRadeSpawnPoint"}) {
                root.then(CommandManager.literal(name).executes(VillageBoundsServerCommands::showRaidSpawnPoints));
            }

            RealmCommands.attach(root);

            dispatcher.register(root);
        });
    }

    /**
     * /vb RADE: накладає на гравця Bad Omen. Рейд почнеться, коли гравець зайде в село.
     */
    private static int startRaid(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();

        if (player == null) {
            source.sendError(Text.literal("Цю команду може виконати лише гравець."));
            return 0;
        }

        // 120000 тіків = 100 хвилин, як у ванільного Bad Omen
        player.addStatusEffect(new StatusEffectInstance(StatusEffects.BAD_OMEN, 120000, 0));
        source.sendFeedback(
                () -> Text.literal("Накладено Bad Omen. Зайди в село, і почнеться рейд.")
                        .formatted(Formatting.GOLD),
                true
        );
        return 1;
    }

    /**
     * /vb SRSP: на 30 секунд показує колонами частинок, де з'являлись рейдери.
     * Зелені колони: рейдера винесло з буферної зони села, помаранчеві: спавн був поза зоною.
     */
    private static int showRaidSpawnPoints(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();

        if (player == null) {
            source.sendError(Text.literal("Цю команду може виконати лише гравець."));
            return 0;
        }

        List<VillageSpawnRules.RaidSpawn> spawns = VillageSpawnRules.getRecentRaidSpawns();

        if (spawns.isEmpty()) {
            source.sendFeedback(
                    () -> Text.literal("Ще не було спавнів рейдерів. Запусти рейд командою /vb RADE.").formatted(Formatting.GRAY),
                    false
            );
            return 1;
        }

        SPAWN_POINT_VIEWERS.put(player.getUuid(), source.getServer().getTicks() + SPAWN_POINTS_SHOW_TICKS);

        source.sendFeedback(
                () -> Text.literal("Показую точки спавну рейдерів (" + spawns.size()
                        + ") 30 секунд. Зелені: винесені з буферної зони, помаранчеві: спавн поза зоною.")
                        .formatted(Formatting.GOLD),
                false
        );

        int shown = Math.min(5, spawns.size());
        for (int i = 0; i < shown; i++) {
            VillageSpawnRules.RaidSpawn spawn = spawns.get(i);
            String line = String.format("- %d %d %d%s",
                    (int) Math.floor(spawn.x()), (int) Math.floor(spawn.y()), (int) Math.floor(spawn.z()),
                    spawn.relocated() ? " (винесений)" : "");
            source.sendFeedback(() -> Text.literal(line).formatted(Formatting.WHITE), false);
        }

        drawSpawnColumns(player);
        return 1;
    }

    private static void drawSpawnColumns(ServerPlayerEntity player) {
        net.minecraft.server.world.ServerWorld world = player.getServerWorld();

        for (VillageSpawnRules.RaidSpawn spawn : VillageSpawnRules.getRecentRaidSpawns()) {
            if (!spawn.dimension().equals(world.getRegistryKey())) {
                continue;
            }

            ParticleEffect effect = spawn.relocated() ? ParticleTypes.HAPPY_VILLAGER : ParticleTypes.FLAME;

            for (int i = 0; i < 30; i += 2) {
                world.spawnParticles(player, effect, true, spawn.x(), spawn.y() + i, spawn.z(), 1, 0.0, 0.0, 0.0, 0.0);
            }
        }
    }

    private static int toggleBuffer(CommandContext<ServerCommandSource> context) {
        ServerPlayerEntity player = context.getSource().getPlayer();

        if (player == null) {
            context.getSource().sendError(Text.literal("Цю команду може виконати лише гравець."));
            return 0;
        }

        ServerPlayNetworking.send(player, TOGGLE_BUFFER_ID, PacketByteBufs.empty());
        return 1;
    }

    private static int removeVillage(CommandContext<ServerCommandSource> context, String id) {
        ServerCommandSource source = context.getSource();
        VillageState state = VillageState.getServerState(source.getWorld());

        VillageData data = state.getVillageById(id);

        if (data == null) {
            source.sendError(Text.literal("Територію з ID " + id + " не знайдено."));
            return 0;
        }

        String name = data.getName();

        if (!state.removeVillage(id)) {
            source.sendError(Text.literal("Не вдалося видалити територію " + id + "."));
            return 0;
        }

        // Усі гравці одразу отримують оновлений список, щоб територія зникла з рендеру
        for (ServerPlayerEntity player : source.getServer().getPlayerManager().getPlayerList()) {
            ServerNetworking.syncVillagesToPlayer(player);

            // Документ цієї території у гравця (інвентар + скриня Енду) скидається до чистого
            boolean reset = resetDocuments(player.getInventory(), source.getWorld())
                    | resetDocuments(player.getEnderChestInventory(), source.getWorld());

            if (reset) {
                player.sendMessage(Text.literal("Територію видалено, документ скинуто до чистого."), true);
            }
        }

        source.sendFeedback(
                () -> Text.literal("Територію \"" + name + "\" (" + id + ") видалено.").formatted(Formatting.GREEN),
                true
        );
        return 1;
    }

    private static boolean resetDocuments(Inventory inventory, ServerWorld world) {
        boolean any = false;

        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);

            if (!stack.isEmpty() && SettlementProjectItem.resetIfOrphaned(stack, world)) {
                any = true;
            }
        }

        return any;
    }

    private static int listVillages(CommandContext<ServerCommandSource> context, int page) {
        VillageState state = VillageState.getServerState(context.getSource().getWorld());
        List<VillageData> allVillages = new ArrayList<>(state.getAllVillages());
        int pageSize = 9;
        int maxPages = (int) Math.ceil((double) allVillages.size() / pageSize);

        if (allVillages.isEmpty()) {
            context.getSource().sendFeedback(() -> Text.literal("Список територій порожній."), false);
            return 1;
        }

        if (page > maxPages) {
            context.getSource().sendError(Text.literal("Є лише " + maxPages + " сторінок."));
            return 0;
        }

        context.getSource().sendFeedback(
                () -> Text.literal("--- Список територій (Сторінка " + page + "/" + maxPages + ") ---").formatted(Formatting.GOLD),
                false
        );

        int start = (page - 1) * pageSize;
        for (int i = start; i < Math.min(start + pageSize, allVillages.size()); i++) {
            VillageData data = allVillages.get(i);
            String id = data.getVillageId();

            Text idText = Text.literal(id).formatted(Formatting.GREEN)
                    .styled(style -> style
                            .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, id))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Натисніть, щоб скопіювати ID"))));

            // Кнопка підставляє команду видалення в чат, але сама нічого не видаляє
            Text removeBtn = Text.literal(" [видалити]").formatted(Formatting.RED)
                    .styled(style -> style
                            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/vb remove_territory " + id))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Підставити команду видалення в чат"))));

            Text line = Text.literal("- ").append(idText)
                    .append(Text.literal(" | " + data.getName() + " | Власник: " + data.getOwnerName()).formatted(Formatting.WHITE))
                    .append(removeBtn);

            context.getSource().sendFeedback(() -> line, false);
        }

        if (page < maxPages) {
            int nextPage = page + 1;
            Text nextBtn = Text.literal(">>> Наступна сторінка " + nextPage + " <<<")
                    .formatted(Formatting.GREEN, Formatting.BOLD)
                    .styled(style -> style
                            .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/vb remove_territory " + nextPage))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Text.literal("Натисніть для переходу"))));
            context.getSource().sendFeedback(() -> nextBtn, false);
        }

        return 1;
    }
}
