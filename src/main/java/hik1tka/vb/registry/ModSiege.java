package hik1tka.vb.registry;

import hik1tka.vb.VillageBounds;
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

/** Реєстрація частин та BlockEntity облогового верстака. Виклич ModSiege.init(контролер) ПІСЛЯ реєстрації блоків. */
public final class ModSiege {

    public static Block PART_SLAB;
    public static Block PART_FULL;
    public static BlockEntityType<SiegeWorkbenchBlockEntity> WORKBENCH_BE;
    public static BlockEntityType<SiegePartBlockEntity> PART_BE;

    private ModSiege() {
    }

    public static void init(Block controller) {
        FabricBlockSettings settings = FabricBlockSettings.copyOf(Blocks.OAK_PLANKS).nonOpaque().dropsNothing();

        PART_SLAB = Registry.register(Registries.BLOCK, new Identifier(VillageBounds.MOD_ID, "siege_workbench_part_slab"),
                new SiegeWorkbenchPartBlock(settings, Block.createCuboidShape(0, 0, 0, 16, 8, 16)));
        PART_FULL = Registry.register(Registries.BLOCK, new Identifier(VillageBounds.MOD_ID, "siege_workbench_part_full"),
                new SiegeWorkbenchPartBlock(settings, Block.createCuboidShape(0, 0, 0, 16, 16, 16)));

        WORKBENCH_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier(VillageBounds.MOD_ID, "siege_workbench"),
                FabricBlockEntityTypeBuilder.create(SiegeWorkbenchBlockEntity::new, controller).build());
        PART_BE = Registry.register(Registries.BLOCK_ENTITY_TYPE, new Identifier(VillageBounds.MOD_ID, "siege_workbench_part"),
                FabricBlockEntityTypeBuilder.create(SiegePartBlockEntity::new, PART_SLAB, PART_FULL).build());
    }
}
