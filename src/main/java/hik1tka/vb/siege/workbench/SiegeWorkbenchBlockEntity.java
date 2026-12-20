package hik1tka.vb.siege.workbench;

import hik1tka.vb.platform.ClientHooks;
import hik1tka.vb.registry.ModBlockEntities;
import hik1tka.vb.siege.WoodMaterial;

import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachmentBlockEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.listener.ClientPlayPacketListener;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.s2c.play.BlockEntityUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.state.property.Properties;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

/** Матеріал (дошки) облогового верстака + ковадло, яке стояло в структурі до збірки (для розбирання назад). */
public class SiegeWorkbenchBlockEntity extends BlockEntity implements RenderAttachmentBlockEntity {

    private Identifier material = WoodMaterial.DEFAULT;

    /**
     * Ковадло зі структури: пишемо id блока і поворот, а не весь BlockState, - так простіше й не залежить
     * від NbtHelper. Потрібне лише при розбиранні (на клієнт не синхронізуємо, у рендері не бере участі).
     */
    private Identifier anvilBlock = new Identifier("minecraft", "anvil");
    private Direction anvilFacing = Direction.NORTH;

    public SiegeWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SIEGE_WORKBENCH, pos, state);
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

    /** null (верстак поставлено предметом, без збірки) лишає звичайне ковадло за замовчуванням. */
    public void setAnvil(@Nullable BlockState anvil) {
        if (anvil == null) {
            return;
        }
        this.anvilBlock = Registries.BLOCK.getId(anvil.getBlock());
        if (anvil.contains(Properties.HORIZONTAL_FACING)) {
            this.anvilFacing = anvil.get(Properties.HORIZONTAL_FACING);
        }
        markDirty();
    }

    /** Стан ковадла для відновлення; якщо збережене зникло з гри (видалили мод) - звичайне ковадло. */
    public BlockState getAnvilState() {
        BlockState state = Registries.BLOCK.containsId(anvilBlock)
                ? Registries.BLOCK.get(anvilBlock).getDefaultState()
                : Blocks.ANVIL.getDefaultState();
        if (!state.isIn(BlockTags.ANVIL)) {
            state = Blocks.ANVIL.getDefaultState();
        }
        if (state.contains(Properties.HORIZONTAL_FACING)) {
            state = state.with(Properties.HORIZONTAL_FACING, anvilFacing);
        }
        return state;
    }

    @Override
    protected void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.putString("Material", material.toString());
        nbt.putString("Anvil", anvilBlock.toString());
        nbt.putString("AnvilFacing", anvilFacing.getName());
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        Identifier parsed = nbt.contains("Material") ? Identifier.tryParse(nbt.getString("Material")) : null;
        this.material = parsed != null ? parsed : WoodMaterial.DEFAULT;
        Identifier anvilParsed = nbt.contains("Anvil") ? Identifier.tryParse(nbt.getString("Anvil")) : null;
        this.anvilBlock = anvilParsed != null ? anvilParsed : new Identifier("minecraft", "anvil");
        Direction dir = nbt.contains("AnvilFacing") ? Direction.byName(nbt.getString("AnvilFacing")) : null;
        this.anvilFacing = dir != null && dir.getAxis().isHorizontal() ? dir : Direction.NORTH;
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
