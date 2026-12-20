package hik1tka.vb.registry;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.block.SiegeWorkbenchBlock;
import hik1tka.vb.block.SiegeWorkbenchPartBlock;
import hik1tka.vb.block.entity.SiegePartBlockEntity;
import hik1tka.vb.block.entity.SiegeWorkbenchBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/** Реєстрація частини та BlockEntity облогового верстака. Виклич ModSiege.init(контролер) ПІСЛЯ реєстрації блоків. */
public final class ModSiege {

    public static Block PART;
    public static BlockEntityType<SiegeWorkbenchBlockEntity> WORKBENCH_BE;
    public static BlockEntityType<SiegePartBlockEntity> PART_BE;

    private ModSiege() {
    }

    public static void init(Block controller) {
        PART = Registry.register(Registries.BLOCK, new Identifier(VillageBounds.MOD_ID, "siege_workbench_part"),
                new SiegeWorkbenchPartBlock(FabricBlockSettings.copyOf(Blocks.OAK_PLANKS).nonOpaque().dropsNothing().sounds(SiegeWorkbenchBlock.SOUNDS)));

        WORKBENCH_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier(VillageBounds.MOD_ID, "siege_workbench"),
                FabricBlockEntityTypeBuilder.create(SiegeWorkbenchBlockEntity::new, controller).build());
        PART_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier(VillageBounds.MOD_ID, "siege_workbench_part"),
                FabricBlockEntityTypeBuilder.create(SiegePartBlockEntity::new, PART).build());
    }
}
