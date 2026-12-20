package hik1tka.vb.registry;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.siege.WoodMaterial;
import hik1tka.vb.siege.workbench.SiegeWorkbenchBlock;
import hik1tka.vb.siege.workbench.SiegeWorkbenchPartBlock;
import hik1tka.vb.village.AnchorBlock;

import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/** Усі блоки мода. Поля реєструються під час завантаження класу, {@link #register()} його ініціалізує. */
public final class ModBlocks {

    /** Невидимий блок-якір точки території (предмета немає). */
    public static final Block ANCHOR = registerBlockOnly("anchor",
            new AnchorBlock(FabricBlockSettings.copyOf(Blocks.STRUCTURE_VOID).noCollision().nonOpaque()));

    public static final Block SIEGE_WORKBENCH = registerBlockWithItem("siege_workbench",
            new SiegeWorkbenchBlock(AbstractBlock.Settings.copy(Blocks.OAK_PLANKS).nonOpaque().sounds(SiegeWorkbenchBlock.SOUNDS)));

    /** Клітинка мультиблока верстака (предмета немає, розставляється контролером). */
    public static final Block SIEGE_WORKBENCH_PART = registerBlockOnly("siege_workbench_part",
            new SiegeWorkbenchPartBlock(FabricBlockSettings.copyOf(Blocks.OAK_PLANKS).nonOpaque().dropsNothing().sounds(SiegeWorkbenchBlock.SOUNDS)));

    private static final String[] VANILLA_WOOD_TYPES = {
            "oak_planks", "spruce_planks", "birch_planks", "jungle_planks",
            "acacia_planks", "dark_oak_planks", "mangrove_planks", "cherry_planks",
            "bamboo_planks", "crimson_planks", "warped_planks"
    };

    private ModBlocks() {
    }

    public static void register() {
        // Один Item, але в креативі показуємо його по разу на кожну деревину
        // (різний NBT-матеріал у стеку).
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.FUNCTIONAL).register(content -> {
            for (String woodType : VANILLA_WOOD_TYPES) {
                Identifier material = new Identifier("minecraft", woodType);
                content.add(WoodMaterial.createStack(SIEGE_WORKBENCH.asItem(), material));
            }
        });
    }

    private static Block registerBlockOnly(String name, Block block) {
        return Registry.register(Registries.BLOCK, VillageBounds.id(name), block);
    }

    private static Block registerBlockWithItem(String name, Block block) {
        Block registered = registerBlockOnly(name, block);
        Registry.register(Registries.ITEM, VillageBounds.id(name), new BlockItem(registered, new Item.Settings()));
        return registered;
    }
}
