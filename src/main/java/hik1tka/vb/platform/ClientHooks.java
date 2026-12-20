package hik1tka.vb.platform;

import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;

/**
 * Міст «спільний код -> клієнт». Спільні класи (предмети, блок-ентіті) не можуть напряму
 * посилатись на клієнтські класи, тому викликають ці статичні методи. На сервері це no-op;
 * на клієнті {@code VillageBoundsClient} ставить реальну реалізацію через {@link #install(Handler)}.
 */
public final class ClientHooks {

    public interface Handler {
        void openNamingScreen(ItemStack stack);

        void openManageScreen(ItemStack stack);

        boolean isControlDown();

        void rerenderBlock(BlockPos pos);
    }

    private static final Handler NOOP = new Handler() {
        @Override
        public void openNamingScreen(ItemStack stack) {
        }

        @Override
        public void openManageScreen(ItemStack stack) {
        }

        @Override
        public boolean isControlDown() {
            return false;
        }

        @Override
        public void rerenderBlock(BlockPos pos) {
        }
    };

    private static volatile Handler handler = NOOP;

    private ClientHooks() {
    }

    public static void install(Handler newHandler) {
        handler = newHandler == null ? NOOP : newHandler;
    }

    public static void openNamingScreen(ItemStack stack) {
        handler.openNamingScreen(stack);
    }

    public static void openManageScreen(ItemStack stack) {
        handler.openManageScreen(stack);
    }

    public static boolean isControlDown() {
        return handler.isControlDown();
    }

    /** Примусово перемальовує чанк-секцію з блоком (після приходу даних матеріалу з сервера). */
    public static void rerenderBlock(BlockPos pos) {
        handler.rerenderBlock(pos);
    }
}
