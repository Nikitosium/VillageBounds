package hik1tka.vb.block;

import hik1tka.vb.block.entity.MultiblockPartBlockEntity;
import hik1tka.vb.block.entity.SiegeWorkbenchBlockEntity;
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

    /** Клітинка з повним кубом (сама "колода-верстак" у моделі). */
    public static boolean isBenchCell(int dx, int dz) {
        return dx == -1 && dz == 1;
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
        if (world.getBlockEntity(pos) instanceof SiegeWorkbenchBlockEntity be) {
            be.setMaterial(WoodMaterial.readFromStack(stack));
        }
        Direction facing = state.get(FACING);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos p = cell(pos, facing, dx, dz);
                Block part = isBenchCell(dx, dz) ? ModSiege.PART_FULL : ModSiege.PART_SLAB;
                world.setBlockState(p, part.getDefaultState(), Block.NOTIFY_ALL);
                if (world.getBlockEntity(p) instanceof MultiblockPartBlockEntity pbe) {
                    pbe.setControllerPos(pos);
                }
            }
        }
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
                if (!breakingInCreative && world.getBlockEntity(pos) instanceof SiegeWorkbenchBlockEntity be) {
                    Block.dropStack(world, pos, WoodMaterial.createStack(this.asItem(), be.getMaterial()));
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
