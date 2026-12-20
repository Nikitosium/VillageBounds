package hik1tka.vb.client;

import hik1tka.vb.client.commands.VillageBoundsClientCommands;
import hik1tka.vb.client.hud.InGameHudHandler;
import hik1tka.vb.client.model.SiegeWorkbenchModelClient;
import hik1tka.vb.client.render.SiegeGhostRenderer;
import hik1tka.vb.client.render.TerritoryOverlay;
import hik1tka.vb.client.screen.PortfolioScreen;
import hik1tka.vb.network.ModPackets;
import hik1tka.vb.platform.ClientHooks;
import hik1tka.vb.screen.ModScreenHandlers;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.gui.screen.ingame.HandledScreens;

import java.util.List;

/** Клієнтський entrypoint: лише реєстрація, уся логіка живе в окремих класах. */
public class VillageBoundsClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientHooks.install(new ClientHooksImpl());

        ClientPlayNetworking.registerGlobalReceiver(ModPackets.SYNC_VILLAGES_ID, (client, handler, buf, responseSender) -> {
            List<ClientVillage> loadedVillages = ClientVillages.readFromBuf(buf);
            client.execute(() -> ClientVillages.replaceAll(loadedVillages));
        });

        WorldRenderEvents.END.register(TerritoryOverlay::render);
        HudRenderCallback.EVENT.register(new InGameHudHandler());
        VillageBoundsClientCommands.registerCommands();

        // Підміна текстур дощок облогового верстака за матеріалом
        ModelLoadingPlugin.register(new SiegeWorkbenchModelClient());
        // Голограма облогового верстака, коли він у руці
        SiegeGhostRenderer.register();

        HandledScreens.register(ModScreenHandlers.PORTFOLIO_SCREEN_HANDLER, PortfolioScreen::new);
    }
}
