package hik1tka.vb.client.render;

import hik1tka.vb.client.ClientVillage;
import hik1tka.vb.client.ClientVillages;
import hik1tka.vb.item.ProjectStorage;
import hik1tka.vb.registry.ModItems;
import hik1tka.vb.screen.PortfolioScreenHandler;

import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import org.joml.Matrix4f;

import static hik1tka.vb.client.commands.VillageBoundsClientCommands.SHOW_BUFFER;

/**
 * Малює оверлей територій у світі (кінець WorldRenderEvents): що саме показати
 * залежить від предмета в руці або відкритого портфеля.
 */
public final class TerritoryOverlay {

    private static final String TAG_PROJECT_ACTIVE = "ProjectActive";
    private static final String TAG_PROJECT_USED = "ProjectUsed";
    private static final String TAG_VILLAGE_ID = "VillageId";

    private TerritoryOverlay() {
    }

    public static void render(WorldRenderContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) {
            return;
        }

        ItemStack stack = client.player.getMainHandStack();
        boolean hasProjectInHand = stack.isOf(ModItems.SETTLEMENT_PROJECT);
        boolean holdsContainer = ProjectStorage.isContainer(stack);
        PortfolioScreenHandler portfolioScreen = client.player.currentScreenHandler instanceof PortfolioScreenHandler handler
                ? handler
                : null;

        // Екстрений вихід, якщо малювати нічого не треба
        if (!hasProjectInHand && !holdsContainer && portfolioScreen == null) {
            return;
        }

        NbtCompound nbt = hasProjectInHand ? stack.getNbt() : null;

        Matrix4f matrix = RenderSetup.beginRender(context, client);
        if (matrix == null) {
            return;
        }

        SpecialBlockRenderer.renderSpecialBlocks(matrix, client);

        if (SHOW_BUFFER) {
            BufferZoneRenderer.renderBufferZones(matrix);
        }

        if (hasProjectInHand && nbt != null) {
            renderStoredProject(matrix, stack);
        } else if (portfolioScreen != null) {
            // Відкритий портфель: всі території проєктів, що лежать у ньому
            for (ItemStack project : portfolioScreen.getStoredProjects()) {
                renderStoredProject(matrix, project);
            }
        } else if (holdsContainer) {
            // Папка або портфель у руці: всі території, що в ній збережені
            for (ItemStack project : ProjectStorage.read(stack)) {
                renderStoredProject(matrix, project);
            }
        }

        RenderSetup.endRender(context);
    }

    private static void renderStoredProject(Matrix4f matrix, ItemStack project) {
        NbtCompound projectNbt = project.getNbt();
        if (projectNbt == null) {
            return;
        }

        if (projectNbt.getBoolean(TAG_PROJECT_ACTIVE)) {
            TerritoryRenderer.renderCurrentProject(matrix, project);
        } else if (projectNbt.getBoolean(TAG_PROJECT_USED) && projectNbt.contains(TAG_VILLAGE_ID)) {
            ClientVillage village = ClientVillages.findById(projectNbt.getString(TAG_VILLAGE_ID));
            if (village != null) {
                TerritoryRenderer.renderSingleVillage(matrix, village);
            }
        }
    }
}
