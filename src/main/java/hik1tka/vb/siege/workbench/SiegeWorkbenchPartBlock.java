package hik1tka.vb.siege.workbench;

import hik1tka.vb.siege.multiblock.MultiblockPartBlock;
import hik1tka.vb.siege.multiblock.MultiblockPartBlockEntity;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.IntProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/**
 * Справжня (видима, тверда) частина облогового верстака. Кожна з 8 клітинок - це цей блок
 * зі своїм "part" (0..7) і "facing"; кожен part має власну модель (шматок загальної моделі).
 */
public class SiegeWorkbenchPartBlock extends MultiblockPartBlock {

    public static final DirectionProperty FACING = Properties.HORIZONTAL_FACING;
    public static final IntProperty PART = IntProperty.of("part", 0, 7);

    /** Канонічні зсуви (dx, dz) для part 0..7 (відносно контролера, facing=NORTH). */
    private static final int[][] CELLS = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}, {0, 1}, {1, -1}, {1, 0}, {1, 1}};

    private static final VoxelShape SLAB = Block.createCuboidShape(0, 0, 0, 16, 8, 16);
    private static final VoxelShape FULL = Block.createCuboidShape(0, 0, 0, 16, 16, 16);
    private static final int BENCH = indexOf(-1, 1);
    private static final int ANVIL = indexOf(1, 1);

    public SiegeWorkbenchPartBlock(Settings settings) {
        super(settings, SLAB);
        setDefaultState(getStateManager().getDefaultState().with(FACING, Direction.NORTH).with(PART, 0));
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART);
    }

    public static int indexOf(int dx, int dz) {
        for (int i = 0; i < CELLS.length; i++) {
            if (CELLS[i][0] == dx && CELLS[i][1] == dz) {
                return i;
            }
        }
        throw new IllegalArgumentException();
    }

    public static int dx(int part) {
        return CELLS[part][0];
    }

    public static int dz(int part) {
        return CELLS[part][1];
    }

    // ---------- фізика ----------

    private static VoxelShape shapeOf(BlockState state) {
        int part = state.get(PART);
        if (part == BENCH) {
            return FULL;
        }
        if (part == ANVIL) {
            int steps = (state.get(FACING).getHorizontal() - Direction.NORTH.getHorizontal() + 4) % 4;
            return VoxelShapes.union(SLAB, rotatedBox(6, 8, 10, 14, 15, 14, steps));
        }
        return SLAB;
    }

    /** Поворот паралелепіпеда на steps*90° за годинниковою навколо центру блока. */
    private static VoxelShape rotatedBox(double x1, double y1, double z1, double x2, double y2, double z2, int steps) {
        for (int i = 0; i < steps; i++) {
            double nx1 = 16 - z2, nx2 = 16 - z1, nz1 = x1, nz2 = x2;
            x1 = nx1;
            x2 = nx2;
            z1 = nz1;
            z2 = nz2;
        }
        return Block.createCuboidShape(x1, y1, z1, x2, y2, z2);
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeOf(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return shapeOf(state);
    }

    // ---------- BlockEntity / керування ----------

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new SiegePartBlockEntity(pos, state);
    }

    private static BlockPos controllerOf(BlockView world, BlockPos pos) {
        return world.getBlockEntity(pos) instanceof MultiblockPartBlockEntity be ? be.getControllerPos() : null;
    }

    @Override
    public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
        BlockPos c = controllerOf(world, pos);
        if (c != null) {
            BlockState cs = world.getBlockState(c);
            return cs.getBlock().getPickStack(world, c, cs);
        }
        return ItemStack.EMPTY;
    }

    @Override
    public void onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        BlockPos c = controllerOf(world, pos);
        if (c != null && player.isCreative() && world.getBlockState(c).getBlock() instanceof SiegeWorkbenchBlock sb) {
            sb.setBreakingInCreative(true);
        }
        super.onBreak(world, pos, state, player);
    }

    @Override
    public float calcBlockBreakingDelta(BlockState state, PlayerEntity player, BlockView world, BlockPos pos) {
        BlockPos c = controllerOf(world, pos);
        if (c != null) {
            return world.getBlockState(c).calcBlockBreakingDelta(player, world, c);
        }
        return super.calcBlockBreakingDelta(state, player, world, pos);
    }
}
