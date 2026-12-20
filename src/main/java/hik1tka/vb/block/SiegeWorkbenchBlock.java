package hik1tka.vb.block;

import hik1tka.vb.block.entity.MultiblockPartBlockEntity;
import hik1tka.vb.block.entity.SiegePartBlockEntity;
import hik1tka.vb.block.entity.SiegeWorkbenchBlockEntity;
import hik1tka.vb.registry.ModBlocks;
import hik1tka.vb.registry.ModItems;
import hik1tka.vb.registry.ModSiege;
import net.minecraft.block.Block;
import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.sound.SoundEvents;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Контролер мультиблока 3x3 (стоїть у ЦЕНТРІ). Модель повертається blockstate-ом (facing),
 * сусідні 8 клітинок - невидимі частини. Матеріал дошок - як у балісти.
 * Поки що без логіки/GUI (пустишка).
 */
public class SiegeWorkbenchBlock extends Block implements BlockEntityProvider, MultiblockController {

    /**
     * Звуки верстака та його частин: усе дерев'яне, але ламається він зі звуком зламаного ковадла
     * (block.anvil.destroy). Це спрацьовує скрізь, де гра грає звук ламання блока (гравець, поршень тощо).
     */
    public static final BlockSoundGroup SOUNDS = new BlockSoundGroup(
            1.0f, 1.0f,
            SoundEvents.BLOCK_ANVIL_DESTROY,
            SoundEvents.BLOCK_WOOD_STEP,
            SoundEvents.BLOCK_WOOD_PLACE,
            SoundEvents.BLOCK_WOOD_HIT,
            SoundEvents.BLOCK_WOOD_FALL
    );

    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    private static final VoxelShape SHAPE = Block.createCuboidShape(0, 0, 0, 16, 8, 16);

    private boolean breakingInCreative = false;

    /**
     * Захист від рекурсії: поки структура розбирається (revert), ми самі замінюємо клітинки на
     * ванільні блоки, а кожна заміна частини/контролера знову викликає disassemble()/onStateReplaced().
     * Статичний, бо розбирання завжди йде на серверному потоці й не перетинається між верстаками.
     */
    private static boolean reverting = false;

    public SiegeWorkbenchBlock(Settings settings) {
        super(settings);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    // ---------- геометрія мультиблока ----------

    /** Позиція клітинки (dx,dz) відносно контролера для заданого повороту. Канонічно (NORTH) = як у моделі. */
    public static BlockPos cell(BlockPos origin, Direction facing, int dx, int dz) {
        int steps = (facing.getHorizontal() - Direction.NORTH.getHorizontal() + 4) % 4;
        int x = dx, z = dz;
        for (int i = 0; i < steps; i++) { // поворот на 90° за годинниковою
            int nx = -z;
            int nz = x;
            x = nx;
            z = nz;
        }
        return origin.add(x, 0, z);
    }

    public static boolean canPlaceAt(BlockView world, BlockPos origin, Direction facing) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!world.getBlockState(cell(origin, facing, dx, dz)).isReplaceable()) {
                    return false;
                }
            }
        }
        return true;
    }

    // ---------- розміщення ----------

    @Nullable
    @Override
    public BlockState getPlacementState(ItemPlacementContext ctx) {
        Direction facing = ctx.getHorizontalPlayerFacing().getOpposite();
        if (!canPlaceAt(ctx.getWorld(), ctx.getBlockPos(), facing)) {
            return null;
        }
        return getDefaultState().with(FACING, facing);
    }

    @Override
    public void onPlaced(World world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.onPlaced(world, pos, state, placer, stack);
        if (world.isClient) {
            return;
        }
        Identifier material = WoodMaterial.readFromStack(stack);
        if (world.getBlockEntity(pos) instanceof SiegeWorkbenchBlockEntity be) {
            be.setMaterial(material);
        }
        placeParts(world, pos, state.get(FACING), material);
    }

    /** Ставить 8 невидимих частин навколо контролера і передає їм матеріал та позицію контролера. */
    public static void placeParts(World world, BlockPos origin, Direction facing, Identifier material) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = cell(origin, facing, dx, dz);
                BlockState partState = ModSiege.PART.getDefaultState()
                        .with(SiegeWorkbenchPartBlock.FACING, facing)
                        .with(SiegeWorkbenchPartBlock.PART, SiegeWorkbenchPartBlock.indexOf(dx, dz));
                world.setBlockState(p, partState, Block.NOTIFY_ALL);
                if (world.getBlockEntity(p) instanceof SiegePartBlockEntity pbe) {
                    pbe.setControllerPos(origin);
                    pbe.setMaterial(material);
                }
            }
        }
    }

    /**
     * Збирає верстак на місці готової структури (див. {@link SiegeAssembly}): центр стає
     * контролером, клітинки навколо частинами. Старі блоки (слеби, верстак, ковадло) замінюються.
     */
    public static void assemble(World world, BlockPos origin, Direction facing, Identifier material) {
        assemble(world, origin, facing, material, null);
    }

    /**
     * anvil - стан ковадла, що стояло у структурі: запам'ятовуємо його в контролері, щоб при
     * розбиранні повернути саме те ковадло (звичайне/надтріснуте/пошкоджене, у тому ж повороті).
     */
    public static void assemble(World world, BlockPos origin, Direction facing, Identifier material,
                                @Nullable BlockState anvil) {
        world.setBlockState(origin, ModBlocks.SIEGE_WORKBENCH.getDefaultState().with(FACING, facing), Block.NOTIFY_ALL);
        if (world.getBlockEntity(origin) instanceof SiegeWorkbenchBlockEntity be) {
            be.setMaterial(material);
            be.setAnvil(anvil);
        }
        placeParts(world, origin, facing, material);
    }

    // ---------- ламання ----------

    public void setBreakingInCreative(boolean value) {
        this.breakingInCreative = value;
    }

    @Override
    public void onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        breakingInCreative = player.isCreative();
        super.onBreak(world, pos, state, player);
    }

    /**
     * Зламали САМ контролер (центр). Структура не зникає, а розбирається назад у вихідні блоки
     * (див. {@link #revert}); центр - це клітинка, яку зламали, тож з неї випадає її слеб.
     */
    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock())) {
            // reverting: контролер замінюємо на слеб ми самі всередині revert() - вдруге розбирати не треба
            if (!world.isClient && !reverting) {
                revert(world, pos, state, pos);
            }
            breakingInCreative = false;
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    /** Викликається, коли прибрали ЧАСТИНУ (triggeringPos - зламана клітинка): розбираємо структуру назад. */
    @Override
    public void disassemble(World world, BlockPos controllerPos, BlockPos triggeringPos) {
        if (reverting) {
            return;
        }
        BlockState controllerState = world.getBlockState(controllerPos);
        if (controllerState.getBlock() == this) {
            revert(world, controllerPos, controllerState, triggeringPos);
        }
    }

    /**
     * Повертає вихідну структуру 3x3: 7 нижніх слебів матеріалу, верстак і те саме ковадло, що було
     * при збірці. Клітинка brokenPos (яку зламали) НЕ відновлюється - з неї випадає її ванільний блок
     * (слеб/верстак/ковадло), плюс завжди випадає siege_tool (він при збірці витратився).
     * У творчому режимі структура так само розбирається, але нічого не випадає.
     */
    private static void revert(World world, BlockPos origin, BlockState controllerState, BlockPos brokenPos) {
        // ВАЖЛИВО: усі дані читаємо ДО заміни блоків - після неї BlockEntity контролера зникає
        boolean dropItems = !((SiegeWorkbenchBlock) controllerState.getBlock()).breakingInCreative;
        Direction facing = controllerState.get(FACING);
        Identifier material = WoodMaterial.DEFAULT;
        BlockState anvil = Blocks.ANVIL.getDefaultState();
        if (world.getBlockEntity(origin) instanceof SiegeWorkbenchBlockEntity be) {
            material = be.getMaterial();
            anvil = be.getAnvilState();
        }
        BlockState slab = SiegeAssembly.slabOf(material).getDefaultState();

        reverting = true;
        try {
            // Центр (контролер) першим: так частини, що замінюються далі, вже не бачать контролера
            revertCell(world, origin, facing, 0, 0, brokenPos, dropItems, slab, anvil);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    revertCell(world, origin, facing, dx, dz, brokenPos, dropItems, slab, anvil);
                }
            }
            if (dropItems) {
                Block.dropStack(world, brokenPos, new ItemStack(ModItems.SIEGE_TOOL));
            }
        } finally {
            reverting = false;
        }
    }

    private static void revertCell(World world, BlockPos origin, Direction facing, int dx, int dz,
                                   BlockPos brokenPos, boolean dropItems, BlockState slab, BlockState anvil) {
        BlockPos p = cell(origin, facing, dx, dz);

        BlockState restored;
        if (dx == SiegeAssembly.TABLE_DX && dz == SiegeAssembly.TABLE_DZ) {
            restored = Blocks.CRAFTING_TABLE.getDefaultState();
        } else if (dx == SiegeAssembly.ANVIL_DX && dz == SiegeAssembly.ANVIL_DZ) {
            restored = anvil;
        } else {
            restored = slab;
        }

        if (p.equals(brokenPos)) {
            // Цю клітинку вже прибрали (гравець/вибух/поршень) - не ставимо нічого, лише віддаємо її блок
            if (dropItems) {
                Block.dropStack(world, p, new ItemStack(restored.getBlock()));
            }
            return;
        }

        if (belongsToStructure(world, p, origin)) {
            world.setBlockState(p, restored, Block.NOTIFY_ALL);
        }
    }

    /** Захист від зайвого: чіпаємо лише контролер цього верстака та його власні частини, чужі блоки - ні. */
    private static boolean belongsToStructure(World world, BlockPos p, BlockPos origin) {
        if (p.equals(origin)) {
            return world.getBlockState(p).getBlock() instanceof SiegeWorkbenchBlock;
        }
        return world.getBlockState(p).getBlock() instanceof SiegeWorkbenchPartBlock
                && world.getBlockEntity(p) instanceof MultiblockPartBlockEntity pbe
                && origin.equals(pbe.getControllerPos());
    }

    // ---------- решта ----------

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return SHAPE;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SiegeWorkbenchBlockEntity(pos, state);
    }

    @Override
    public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
        if (world.getBlockEntity(pos) instanceof SiegeWorkbenchBlockEntity be) {
            Identifier material = be.getMaterial();
            return WoodMaterial.createStack(this.asItem(), material);
        }
        return super.getPickStack(world, pos, state);
    }
}
