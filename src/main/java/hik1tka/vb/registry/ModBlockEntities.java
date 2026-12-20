package hik1tka.vb.registry;

import hik1tka.vb.VillageBounds;
import hik1tka.vb.block.entity.BallistaBaseBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

/**
 * BlockEntity балісти.
 * <p>
 * Блок балісти зараз не зареєстровано в {@link ModBlocks} (код {@code BallistaBaseBlock} лишився
 * як заготовка), тому тип BE теж не реєструється автоматично: статичний ініціалізатор тут
 * посилався на неіснуюче поле {@code ModBlocks.BALLISTA_BASE} і ламав компіляцію.
 * Коли повернеш балісту: зареєструй блок і виклич {@link #initBallista(Block)} після цього
 * (так само, як {@link ModSiege#init(Block)} для верстака).
 * <p>
 * Облоговий верстак і його частини реєструє {@link ModSiege}: старий тип MULTIBLOCK_PART
 * (три блоки *_base, *_rope, *_anvil) прибрано, бо його замінив {@code ModSiege.PART_BE}.
 */
public final class ModBlockEntities {

    /** null, доки не викликано {@link #initBallista(Block)}. */
    public static BlockEntityType<BallistaBaseBlockEntity> BALLISTA_BASE;

    private ModBlockEntities() {
    }

    public static void initBallista(Block ballistaBlock) {
        BALLISTA_BASE = Registry.register(
                Registries.BLOCK_ENTITY_TYPE,
                new Identifier(VillageBounds.MOD_ID, "ballista"),
                FabricBlockEntityTypeBuilder.create(BallistaBaseBlockEntity::new, ballistaBlock).build()
        );
    }
}
