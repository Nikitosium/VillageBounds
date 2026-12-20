package hik1tka.vb.block.entity;

import hik1tka.vb.registry.ModSiege;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/** Частина облогового верстака. Синхронізує controllerPos на клієнт (потрібно для швидкості ламання). */
public class SiegePartBlockEntity extends MultiblockPartBlockEntity {

    public SiegePartBlockEntity(BlockPos pos, BlockState state) {
        super(ModSiege.PART_BE, pos, state);
    }

    @Override
    public void setControllerPos(BlockPos controllerPos) {
        super.setControllerPos(controllerPos);
        if (world != null && !world.isClient) {
            world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_LISTENERS);
        }
    }

    @Nullable
    @Override
    public Packet<ClientPlayPacketListener> toUpdatePacket() {
        return BlockEntityUpdateS2CPacket.create(this);
    }

    @Override
    public NbtCompound toInitialChunkDataNbt() {
        return createNbt();
    }
}
