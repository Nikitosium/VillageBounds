package hik1tka.vb.item;

import net.minecraft.client.item.TooltipContext;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Папка документів: без GUI. Проєкти кладуться і дістаються через меню крафта
 * (див. recipe/ProjectInsertRecipe і recipe/ProjectExtractRecipe).
 */
public class DocumentFolderItem extends Item {

    public DocumentFolderItem(Item.Settings settings) {
        super(settings);
    }

    @Override
    public boolean hasGlint(ItemStack stack) {
        return true;
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        ProjectStorage.appendTooltip(stack, tooltip);
    }
}
