package hik1tka.vb.block.entity;

import hik1tka.vb.block.WoodMaterial;
import hik1tka.vb.registry.ModSiege;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachmentBlockEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/** Матеріал (дошки) облогового верстака. */
public class SiegeWorkbenchBlockEntity extends BlockEntity implements RenderAttachmentBlockEntity {

    /**
     * Клієнтський хук примусового ре-рендеру позиції після приходу даних матеріалу.
     * На сервері - no-op; реальну реалізацію ставить VillageBoundsClient.
     */
    public static Consumer<BlockPos> CLIENT_RERENDER_HOOK = pos -> {};

    private Identifier material = WoodMaterial.DEFAULT;

    public SiegeWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModSiege.WORKBENCH_BE, pos, state);
    }

    public Identifier getMaterial() {
        return material;
    }

    public void setMaterial(Identifier material) {
        this.material = material == null ? WoodMaterial.DEFAULT : material;
        markDirty();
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
        // Використовуємо вже підключений клієнтський хук ре-рендеру
        if (world != null && world.isClient) {
            CLIENT_RERENDER_HOOK.accept(pos);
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
