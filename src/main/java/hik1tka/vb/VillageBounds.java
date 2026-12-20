package hik1tka.vb;

import hik1tka.vb.commands.VillageBoundsServerCommands;
import hik1tka.vb.config.VBConfig;
import hik1tka.vb.network.ServerNetworking;
import hik1tka.vb.poi.JobSiteLinks;
import hik1tka.vb.realm.CityFormation;
import hik1tka.vb.realm.KnightLoyalty;
import hik1tka.vb.recipe.ModRecipes;
import hik1tka.vb.registry.ModBlockEntities;
import hik1tka.vb.registry.ModBlocks;
import hik1tka.vb.registry.ModItems;
import hik1tka.vb.screen.ModScreenHandlers;
import hik1tka.vb.siege.workbench.SiegeAssembly;
import hik1tka.vb.territory.TerritoryLoader;

import net.fabricmc.api.ModInitializer;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Серверний entrypoint: лише порядок ініціалізації підсистем. */
public class VillageBounds implements ModInitializer {
    public static final String MOD_ID = "villagebounds";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return new Identifier(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        VBConfig.load();

        // Реєстри: блоки -> блок-ентіті (залежать від блоків) -> предмети -> решта
        ModBlocks.register();
        ModBlockEntities.register();
        ModItems.register();
        ModScreenHandlers.registerScreenHandlers();
        ModRecipes.register();

        // Ігрові системи
        CityFormation.register();
        TerritoryLoader.register();
        KnightLoyalty.register();
        JobSiteLinks.register();
        SiegeAssembly.register();

        ServerNetworking.register();
        VillageBoundsServerCommands.register();

        LOGGER.info("VillageBounds initialized");
    }
}
