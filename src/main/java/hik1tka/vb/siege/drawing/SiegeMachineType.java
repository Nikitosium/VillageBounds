package hik1tka.vb.siege.drawing;

import org.jetbrains.annotations.Nullable;

/**
 * Типи облогових машин, які можна зібрати за кресленням.
 * <p>
 * {@code stages} - кількість етапів збірки (скільки разів креслення можна просунути вперед).
 * Значення тимчасові, для балансу: підкрути, коли з'явиться логіка збірки.
 */
public enum SiegeMachineType {
    BALLISTA("ballista", 4),
    CATAPULT("catapult", 5),
    BATTERING_RAM("battering_ram", 3);

    private final String id;
    private final int totalStages;

    SiegeMachineType(String id, int totalStages) {
        this.id = id;
        this.totalStages = totalStages;
    }

    /** Ключ у NBT креслення. Не міняти: збережені креслення посилаються на нього. */
    public String id() {
        return id;
    }

    public int totalStages() {
        return totalStages;
    }

    public String translationKey() {
        return "machine.villagebounds." + id;
    }

    public SiegeMachineType next() {
        SiegeMachineType[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    @Nullable
    public static SiegeMachineType byId(String id) {
        for (SiegeMachineType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
