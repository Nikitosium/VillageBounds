package hik1tka.vb.config;

import hik1tka.vb.VillageBounds;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Налаштування мода: файл config/villagebounds.json (створюється при першому запуску).
 * Нові поля, яких ще нема у файлі, дописуються автоматично зі значеннями за замовчуванням.
 */
public final class VBConfig {
    // ---------------------- чанклоадер території ----------------------

    /** Головний вимикач чанклоадера. */
    public boolean chunkLoaderEnabled = true;

    /**
     * Скільки ДОДАТКОВИХ чанків територія може утримувати для одного гравця.
     * Чанки, що й так завантажені біля гравця (simulation distance), у ліміт не рахуються.
     */
    public int maxChunksPerPlayer = 150;

    /** Яку частку площі чанка (0..1) має займати територія з буфером, щоб чанк вважався «нашим». */
    public double minChunkCoverage = 0.30;

    /** Як часто (у тіках) оновлюється чанклоадер. 20 тіків = 1 секунда. */
    public int loaderUpdateIntervalTicks = 20;

    /** Через скільки тіків без оновлення закладка чанка зникає сама (захист від «вічних» чанків). */
    public int ticketExpiryTicks = 100;

    /** 2 = чанк повністю «живий» (жителі ходять). Більше значення вантажить ще й сусідів: дорожче. */
    public int ticketRadius = 2;

    /** Буфер навколо меж території в блоках (так само, як зона рейдерів). */
    public double territoryBuffer = 16.0;

    /**
     * Нова територія прилягає до сусідньої: вершини, що лежать від її межі не далі за цю відстань
     * (у блоках), притягуються до межі, а стіна між ними повторює форму сусідки. 0 = вимкнено.
     */
    public double neighbourSnapDistance = 8.0;

    /**
     * Територію іншого гравця не можна ставити ближче за цю відстань (у блоках) до чужої.
     * Перевіряється і при постановці кожного якоря, і при збереженні. 0 = вимкнено.
     */
    public double foreignTerritoryExclusionRadius = 500.0;

    // ---------------------- лояльність і лицар ----------------------

    /** Мінімальна репутація жителя до гравця (ванільні плітки, їх же показує Thief). */
    public int loyaltyThreshold = 15;

    /** Яка частка дорослих жителів села має любити гравця, щоб він став лицарем (0..1). */
    public double loyaltyShare = 0.80;

    /** Як часто (у тіках) перевіряється лояльність. */
    public int loyaltyCheckIntervalTicks = 100;

    // ---------------------- лінії робочих місць ----------------------

    /** Показувати лінію з партіклів від робочого місця до жителя (коли гравець дивиться на території). */
    public boolean jobSiteLinksEnabled = true;

    /** Як часто (у тіках) малюються лінії. Частинки живуть недовго, тож більше значення дає переривчасту лінію. */
    public int jobSiteLinkIntervalTicks = 10;

    /** У якому радіусі навколо гравця шукати жителів із робочим місцем (блоків). */
    public int jobSiteLinkRadius = 48;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static VBConfig instance = new VBConfig();

    public static VBConfig get() {
        return instance;
    }

    public static void load() {
        Path path = FabricLoader.getInstance().getConfigDir().resolve(VillageBounds.MOD_ID + ".json");
        VBConfig loaded = null;
        boolean parseFailed = false;

        if (Files.exists(path)) {
            try (Reader reader = Files.newBufferedReader(path)) {
                loaded = GSON.fromJson(reader, VBConfig.class);
            } catch (Exception e) {
                parseFailed = true;
                VillageBounds.LOGGER.warn("Не вдалось прочитати {}: {}. Використовую значення за замовчуванням.",
                        path, e.toString());
            }
        }

        if (loaded == null) {
            loaded = new VBConfig();
        }
        loaded.sanitize();
        instance = loaded;

        // Битий файл не перезаписуємо, щоб не втратити правки гравця
        if (parseFailed) {
            return;
        }

        try (Writer writer = Files.newBufferedWriter(path)) {
            GSON.toJson(loaded, writer);
        } catch (IOException e) {
            VillageBounds.LOGGER.warn("Не вдалось записати {}: {}", path, e.toString());
        }
    }

    private void sanitize() {
        maxChunksPerPlayer = clamp(maxChunksPerPlayer, 1, 4096);
        minChunkCoverage = clamp(minChunkCoverage, 0.01, 1.0);
        loaderUpdateIntervalTicks = clamp(loaderUpdateIntervalTicks, 1, 200);
        ticketRadius = clamp(ticketRadius, 2, 3);
        ticketExpiryTicks = Math.max(ticketExpiryTicks, loaderUpdateIntervalTicks * 2 + 20);
        territoryBuffer = clamp(territoryBuffer, 0.0, 128.0);
        neighbourSnapDistance = clamp(neighbourSnapDistance, 0.0, 32.0);
        foreignTerritoryExclusionRadius = clamp(foreignTerritoryExclusionRadius, 0.0, 5000.0);
        loyaltyShare = clamp(loyaltyShare, 0.01, 1.0);
        loyaltyCheckIntervalTicks = clamp(loyaltyCheckIntervalTicks, 20, 1200);
        jobSiteLinkIntervalTicks = clamp(jobSiteLinkIntervalTicks, 2, 100);
        jobSiteLinkRadius = clamp(jobSiteLinkRadius, 8, 128);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
