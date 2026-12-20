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
import net.minecraft.item.Items;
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
        world.setBlockState(origin, ModBlocks.SIEGE_WORKBENCH.getDefaultState().with(FACING, facing), Block.NOTIFY_ALL);
        if (world.getBlockEntity(origin) instanceof SiegeWorkbenchBlockEntity be) {
            be.setMaterial(material);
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

    @Override
    public void onStateReplaced(BlockState state, World world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.isOf(newState.getBlock())) {
            if (!world.isClient) {
                // Структура руйнується: інструмент і звичайний верстак повертаються,
                // ковадло та слеби зникають разом з усім мультиблоком (див. нижче).
                if (!breakingInCreative) {
                    Block.dropStack(world, pos, new ItemStack(ModItems.SIEGE_TOOL));
                    Block.dropStack(world, pos, new ItemStack(Items.CRAFTING_TABLE));
                }
                Direction facing = state.get(FACING);
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        if (dx == 0 && dz == 0) {
                            continue;
                        }
                        BlockPos p = cell(pos, facing, dx, dz);
                        if (world.getBlockState(p).getBlock() instanceof SiegeWorkbenchPartBlock
                                && world.getBlockEntity(p) instanceof MultiblockPartBlockEntity pbe
                                && pos.equals(pbe.getControllerPos())) {
                            world.setBlockState(p, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
                        }
                    }
                }
            }
            breakingInCreative = false;
        }
        super.onStateReplaced(state, world, pos, newState, moved);
    }

    /** Викликається, коли прибрали частину: прибираємо контролер (він сам знесе решту й віддасть дроп). */
    @Override
    public void disassemble(World world, BlockPos controllerPos, BlockPos triggeringPos) {
        if (world.getBlockState(controllerPos).getBlock() == this) {
            world.setBlockState(controllerPos, Blocks.AIR.getDefaultState(), Block.NOTIFY_ALL);
        }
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
