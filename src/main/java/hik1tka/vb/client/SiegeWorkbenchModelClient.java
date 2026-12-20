package hik1tka.vb.client;

import hik1tka.vb.client.render.SiegeWorkbenchDynamicBakedModel;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.util.ModelIdentifier;

public class SiegeWorkbenchModelClient implements ModelLoadingPlugin {

    @Override
    public void onInitializeModelLoader(ModelLoadingPlugin.Context pluginContext) {
        pluginContext.modifyModelAfterBake().register((model, context) -> {
            if (context.id() instanceof ModelIdentifier id
                    && "villagebounds".equals(id.getNamespace())
                    && ("siege_workbench".equals(id.getPath()) || "siege_workbench_part".equals(id.getPath()))) {
                return new SiegeWorkbenchDynamicBakedModel(model);
            }
            return model;
        });
    }
}
