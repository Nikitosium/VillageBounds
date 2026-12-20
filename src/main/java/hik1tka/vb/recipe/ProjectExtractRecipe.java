package hik1tka.vb.recipe;

import hik1tka.vb.item.ProjectStorage;

import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialCraftingRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.List;

/**
 * Папка документів або портфель + ножиці = останній доданий Settlement Project.
 * Контейнер повертається в сітку без цього проєкту, ножиці втрачають міцність.
 */
public class ProjectExtractRecipe extends SpecialCraftingRecipe {

    public ProjectExtractRecipe(Identifier id, CraftingRecipeCategory category) {
        super(id, category);
    }

    private record Plan(int containerSlot, int shearsSlot) {
    }

    private static Plan plan(RecipeInputInventory inventory) {
        int containerSlot = -1;
        int shearsSlot = -1;

        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (ProjectStorage.isContainer(stack)) {
                if (containerSlot != -1) {
                    return null;
                }
                containerSlot = i;
            } else if (stack.isOf(Items.SHEARS)) {
                if (shearsSlot != -1) {
                    return null;
                }
                shearsSlot = i;
            } else {
                return null;
            }
        }

        if (containerSlot == -1 || shearsSlot == -1) {
            return null;
        }

        if (ProjectStorage.read(inventory.getStack(containerSlot)).isEmpty()) {
            return null;
        }

        return new Plan(containerSlot, shearsSlot);
    }

    @Override
    public boolean matches(RecipeInputInventory inventory, World world) {
        return plan(inventory) != null;
    }

    @Override
    public ItemStack craft(RecipeInputInventory inventory, DynamicRegistryManager registryManager) {
        Plan plan = plan(inventory);
        if (plan == null) {
            return ItemStack.EMPTY;
        }

        List<ItemStack> stored = ProjectStorage.read(inventory.getStack(plan.containerSlot()));
        return stored.get(stored.size() - 1).copy();
    }

    @Override
    public DefaultedList<ItemStack> getRemainder(RecipeInputInventory inventory) {
        Plan plan = plan(inventory);
        if (plan == null) {
            return super.getRemainder(inventory);
        }

        DefaultedList<ItemStack> remainder = DefaultedList.ofSize(inventory.size(), ItemStack.EMPTY);

        // Контейнер лишається, але без останнього проєкту
        ItemStack container = inventory.getStack(plan.containerSlot()).copy();
        List<ItemStack> stored = ProjectStorage.read(container);
        stored.remove(stored.size() - 1);
        ProjectStorage.write(container, stored);
        remainder.set(plan.containerSlot(), container);

        // Ножиці лишаються, але з пошкодженням (з урахуванням Unbreaking)
        ItemStack shears = inventory.getStack(plan.shearsSlot()).copy();
        boolean broken = shears.damage(1, Random.create(), null);
        remainder.set(plan.shearsSlot(), broken ? ItemStack.EMPTY : shears);

        return remainder;
    }

    @Override
    public boolean fits(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.PROJECT_EXTRACT_SERIALIZER;
    }
}
