package hik1tka.vb.block;

import hik1tka.vb.block.entity.MultiblockPartBlockEntity;
import hik1tka.vb.block.entity.SiegePartBlockEntity;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;

/** Невидима частина облогового верстака (модель малює контролер). */
public class SiegeWorkbenchPartBlock extends MultiblockPartBlock {

    public SiegeWorkbenchPartBlock(Settings settings, VoxelShape shape) {
        super(settings, shape);
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.INVISIBLE;
    }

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

    // Креатив: не дропати предмет, коли ламаємо через частину
    @Override
    public void onBreak(World world, BlockPos pos, BlockState state, PlayerEntity player) {
        BlockPos c = controllerOf(world, pos);
        if (c != null && player.isCreative() && world.getBlockState(c).getBlock() instanceof SiegeWorkbenchBlock sb) {
            sb.setBreakingInCreative(true);
        }
        super.onBreak(world, pos, state, player);
    }

    // Виживання: ламається з тією ж швидкістю, що й контролер (можна бити по будь-якій частині)
    @Override
    public float calcBlockBreakingDelta(BlockState state, PlayerEntity player, BlockView world, BlockPos pos) {
        BlockPos c = controllerOf(world, pos);
        if (c != null) {
            return world.getBlockState(c).calcBlockBreakingDelta(player, world, c);
        }
        return super.calcBlockBreakingDelta(state, player, world, pos);
    }
}
