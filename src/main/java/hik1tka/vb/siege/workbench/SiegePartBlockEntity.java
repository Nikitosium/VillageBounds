package hik1tka.vb.siege.workbench;

import hik1tka.vb.platform.ClientHooks;
import hik1tka.vb.registry.ModBlockEntities;
import hik1tka.vb.siege.WoodMaterial;
import hik1tka.vb.siege.multiblock.MultiblockPartBlockEntity;

import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachmentBlockEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

/** Частина облогового верстака: controllerPos + матеріал дощок, синхронізуються на клієнт. */
public class SiegePartBlockEntity extends MultiblockPartBlockEntity implements RenderAttachmentBlockEntity {

    private Identifier material = WoodMaterial.DEFAULT;

    public SiegePartBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SIEGE_WORKBENCH_PART, pos, state);
    }

    public Identifier getMaterial() {
        return material;
    }

    public void setMaterial(Identifier material) {
        this.material = material == null ? WoodMaterial.DEFAULT : material;
        markDirty();
        sync();
    }

    @Override
    public void setControllerPos(BlockPos controllerPos) {
        super.setControllerPos(controllerPos);
        sync();
    }

    private void sync() {
        if (world != null && !world.isClient) {
            world.updateListeners(pos, getCachedState(), getCachedState(), Block.NOTIFY_ALL);
        }
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.putString("Material", material.toString());
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        Identifier parsed = nbt.contains("Material") ? Identifier.tryParse(nbt.getString("Material")) : null;
        this.material = parsed != null ? parsed : WoodMaterial.DEFAULT;
        if (world != null && world.isClient) {
            ClientHooks.rerenderBlock(pos);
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

    @Override
    public Identifier getRenderAttachmentData() {
        return material;
    }
}
