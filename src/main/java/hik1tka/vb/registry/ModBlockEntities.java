package hik1tka.vb.registry;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.siege.workbench.SiegePartBlockEntity;
import hik1tka.vb.siege.workbench.SiegeWorkbenchBlockEntity;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;

/** Усі типи BlockEntity мода (залежать від {@link ModBlocks}). */
public final class ModBlockEntities {

    public static final BlockEntityType<SiegeWorkbenchBlockEntity> SIEGE_WORKBENCH = register("siege_workbench",
            FabricBlockEntityTypeBuilder.create(SiegeWorkbenchBlockEntity::new, ModBlocks.SIEGE_WORKBENCH).build());

    public static final BlockEntityType<SiegePartBlockEntity> SIEGE_WORKBENCH_PART = register("siege_workbench_part",
            FabricBlockEntityTypeBuilder.create(SiegePartBlockEntity::new, ModBlocks.SIEGE_WORKBENCH_PART).build());

    private ModBlockEntities() {
    }

    /** Змушує Java завантажити клас і виконати статичну реєстрацію вище. */
    public static void register() {
    }

    private static <T extends BlockEntity> BlockEntityType<T> register(String name, BlockEntityType<T> type) {
        return Registry.register(Registries.BLOCK_ENTITY_TYPE, VillageBounds.id(name), type);
    }
}
