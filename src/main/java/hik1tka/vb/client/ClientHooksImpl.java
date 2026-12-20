package hik1tka.vb.client;

import hik1tka.vb.client.screen.VillageManageScreen;
import hik1tka.vb.client.screen.VillageNamingScreen;
import hik1tka.vb.platform.ClientHooks;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

/** Клієнтська реалізація {@link ClientHooks.Handler}. */
public final class ClientHooksImpl implements ClientHooks.Handler {

    @Override
    public void openNamingScreen(ItemStack stack) {
        MinecraftClient.getInstance().setScreen(new VillageNamingScreen(stack));
    }

    @Override
    public void openManageScreen(ItemStack stack) {
        MinecraftClient.getInstance().setScreen(new VillageManageScreen(stack));
    }

    @Override
    public boolean isControlDown() {
        return Screen.hasControlDown();
    }

    @Override
    public void rerenderBlock(BlockPos pos) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.worldRenderer != null) {
            mc.worldRenderer.scheduleBlockRenders(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
        }
    }
}
