package hik1tka.vb.screen;

import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.Identifier;

public class ModScreenHandlers {

    public static final ScreenHandlerType<PortfolioScreenHandler> PORTFOLIO_SCREEN_HANDLER =
            Registry.register(Registries.SCREEN_HANDLER,
                    new Identifier("villagebounds", "portfolio"),
                    new ScreenHandlerType<>(PortfolioScreenHandler::new, FeatureFlags.VANILLA_FEATURES));

    public static void registerScreenHandlers() {
        // Метод викликається в головному класі для ініціалізації статичних полів
    }
}
