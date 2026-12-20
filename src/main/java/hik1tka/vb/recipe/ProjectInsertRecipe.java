package hik1tka.vb.recipe;

import hik1tka.vb.item.ProjectStorage;

import net.minecraft.inventory.RecipeInputInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialCraftingRecipe;
import net.minecraft.recipe.book.CraftingRecipeCategory;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Папка документів або портфель + один чи кілька Settlement Project = контейнер з проєктами всередині.
 */
public class ProjectInsertRecipe extends SpecialCraftingRecipe {

    public ProjectInsertRecipe(Identifier id, CraftingRecipeCategory category) {
        super(id, category);
    }

    private record Plan(ItemStack container, List<ItemStack> projects) {
    }

    private static Plan plan(RecipeInputInventory inventory) {
        ItemStack container = null;
        List<ItemStack> projects = new ArrayList<>();

        for (int i = 0; i < inventory.size(); i++) {
            ItemStack stack = inventory.getStack(i);
            if (stack.isEmpty()) {
                continue;
            }

            if (ProjectStorage.isContainer(stack)) {
                if (container != null) {
                    return null;
                }
                container = stack;
            } else if (ProjectStorage.isProject(stack)) {
                projects.add(stack);
            } else {
                return null;
            }
        }

        if (container == null || projects.isEmpty()) {
            return null;
        }

        int total = ProjectStorage.read(container).size() + projects.size();
        if (total > ProjectStorage.capacity(container)) {
            return null;
        }

        return new Plan(container, projects);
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

        ItemStack result = plan.container().copy();
        result.setCount(1);

        List<ItemStack> stored = ProjectStorage.read(result);
        for (ItemStack project : plan.projects()) {
            ItemStack copy = project.copy();
            copy.setCount(1);
            stored.add(copy);
        }

        ProjectStorage.write(result, stored);
        return result;
    }

    @Override
    public boolean fits(int width, int height) {
        return width * height >= 2;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return ModRecipes.PROJECT_INSERT_SERIALIZER;
    }
}
