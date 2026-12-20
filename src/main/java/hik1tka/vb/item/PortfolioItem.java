package hik1tka.vb.item;

import hik1tka.vb.screen.PortfolioScreenHandler;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.SimpleNamedScreenHandlerFactory;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Портфель: ПКМ відкриває GUI зі слотами під Settlement Project.
 * Як і папка, вміє приймати/віддавати проєкти через крафт.
 */
public class PortfolioItem extends Item {

    public PortfolioItem(Item.Settings settings) {
        super(settings);
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);

        if (!world.isClient) {
            user.openHandledScreen(new SimpleNamedScreenHandlerFactory(
                    (syncId, playerInventory, player) -> new PortfolioScreenHandler(syncId, playerInventory, stack),
                    Text.translatable("screen.villagebounds.portfolio")
            ));
        }

        return TypedActionResult.success(stack, world.isClient());
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        ProjectStorage.appendTooltip(stack, tooltip);
    }
}
