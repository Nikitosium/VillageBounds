package hik1tka.vb.recipe;

import hik1tka.vb.VillageBounds;

import net.minecraft.recipe.RecipeSerializer;
import net.minecraft.recipe.SpecialRecipeSerializer;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class ModRecipes {

    public static final RecipeSerializer<ProjectInsertRecipe> PROJECT_INSERT_SERIALIZER =
            Registry.register(Registries.RECIPE_SERIALIZER,
                    new Identifier(VillageBounds.MOD_ID, "crafting_special_project_insert"),
                    new SpecialRecipeSerializer<>(ProjectInsertRecipe::new));

    public static final RecipeSerializer<ProjectExtractRecipe> PROJECT_EXTRACT_SERIALIZER =
            Registry.register(Registries.RECIPE_SERIALIZER,
                    new Identifier(VillageBounds.MOD_ID, "crafting_special_project_extract"),
                    new SpecialRecipeSerializer<>(ProjectExtractRecipe::new));

    public static void register() {
        // Викликається з головного класу, щоб статичні поля зареєструвались
    }
}
