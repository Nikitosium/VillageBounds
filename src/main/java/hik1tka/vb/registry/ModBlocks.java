package hik1tka.vb.registry;

import hik1tka.vb.block.SiegeWorkbenchBlock;
import hik1tka.vb.block.WoodMaterial;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class ModBlocks {

    public static final Block SIEGE_WORKBENCH = registerBlock("siege_workbench",
            new SiegeWorkbenchBlock(AbstractBlock.Settings.copy(Blocks.OAK_PLANKS).nonOpaque().sounds(SiegeWorkbenchBlock.SOUNDS)));

    private static final String[] VANILLA_WOOD_TYPES = {
            "oak_planks", "spruce_planks", "birch_planks", "jungle_planks",
            "acacia_planks", "dark_oak_planks", "mangrove_planks", "cherry_planks",
            "bamboo_planks", "crimson_planks", "warped_planks"
    };

    private static Block registerBlock(String name, Block block) {
        Identifier id = new Identifier("villagebounds", name);

        Registry.register(Registries.ITEM, id, new BlockItem(block, new Item.Settings()));

        return Registry.register(Registries.BLOCK, id, block);
    }

    public static void registerModBlocks() {
        // Змушує Java завантажити клас і виконати статичну реєстрацію вище
        System.out.println("Registering Mod Blocks for VillageBounds...");

        // Один Item, але в креативі показуємо його по разу на кожну деревину
        // (різний NBT-матеріал у стеку).
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(content -> {
            for (String woodType : VANILLA_WOOD_TYPES) {
                Identifier material = new Identifier("minecraft", woodType);
                content.add(WoodMaterial.createStack(SIEGE_WORKBENCH.asItem(), material));
            }
        });
    }
}
