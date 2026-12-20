package hik1tka.vb.siege.drawing;

import hik1tka.vb.siege.WoodMaterial;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

/**
 * Стан креслення облогової машини: тип машини (або порожнє креслення), матеріал дощок і
 * прогрес збірки. Живе в NBT стека (у 1.20.1 немає Data Components), як і {@link WoodMaterial}.
 * <p>
 * Використання: {@code state = read(stack); state.advance(); state.write(stack);}
 */
public final class SiegeDrawingState {

    private static final String KEY_MACHINE = "Machine";
    private static final String KEY_PROGRESS = "Progress";

    @Nullable
    private SiegeMachineType type;
    private Identifier material;
    private int progress;

    private SiegeDrawingState(@Nullable SiegeMachineType type, Identifier material, int progress) {
        this.type = type;
        this.material = material;
        this.progress = progress;
    }

    public static SiegeDrawingState read(ItemStack stack) {
        Identifier material = WoodMaterial.readFromStack(stack);
        NbtCompound nbt = stack.getNbt();

        if (nbt == null || !nbt.contains(KEY_MACHINE, NbtElement.STRING_TYPE)) {
            return new SiegeDrawingState(null, material, 0);
        }

        SiegeMachineType type = SiegeMachineType.byId(nbt.getString(KEY_MACHINE));
        int progress = type == null ? 0 : MathHelper.clamp(nbt.getInt(KEY_PROGRESS), 0, type.totalStages());
        return new SiegeDrawingState(type, material, progress);
    }

    public void write(ItemStack stack) {
        WoodMaterial.writeToStack(stack, material);
        NbtCompound nbt = stack.getOrCreateNbt();

        if (type == null) {
            nbt.remove(KEY_MACHINE);
            nbt.remove(KEY_PROGRESS);
        } else {
            nbt.putString(KEY_MACHINE, type.id());
            nbt.putInt(KEY_PROGRESS, progress);
        }
    }

    /** null - порожнє креслення, машину ще не обрано. */
    @Nullable
    public SiegeMachineType type() {
        return type;
    }

    public Identifier material() {
        return material;
    }

    public int progress() {
        return progress;
    }

    public int totalStages() {
        return type == null ? 0 : type.totalStages();
    }

    public boolean isStarted() {
        return progress > 0;
    }

    public boolean isComplete() {
        return type != null && progress >= type.totalStages();
    }

    /** Зміна типу скидає прогрес. */
    public void setType(@Nullable SiegeMachineType newType) {
        if (this.type != newType) {
            this.type = newType;
            this.progress = 0;
        }
    }

    /** Порожнє -> перша машина -> наступна -> ... по колу. */
    public void cycleType() {
        setType(type == null ? SiegeMachineType.values()[0] : type.next());
    }

    public void setMaterial(@Nullable Identifier newMaterial) {
        this.material = newMaterial == null ? WoodMaterial.DEFAULT : newMaterial;
    }

    /** Просуває збірку на один етап. false, якщо машину не обрано або вже зібрано. */
    public boolean advance() {
        if (type == null || isComplete()) {
            return false;
        }
        progress++;
        return true;
    }
}
