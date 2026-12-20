package hik1tka.vb.client;

import net.minecraft.network.PacketByteBuf;
import net.minecraft.util.math.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Клієнтське сховище сіл, синхронізованих із сервера. */
public final class ClientVillages {

    private static final List<ClientVillage> VILLAGES = new ArrayList<>();
    private static final List<ClientVillage> VIEW = Collections.unmodifiableList(VILLAGES);

    private ClientVillages() {
    }

    public static List<ClientVillage> all() {
        return VIEW;
    }

    public static void replaceAll(List<ClientVillage> villages) {
        VILLAGES.clear();
        VILLAGES.addAll(villages);
    }

    @Nullable
    public static ClientVillage findById(String villageId) {
        for (ClientVillage village : VILLAGES) {
            if (village.villageId().equals(villageId)) {
                return village;
            }
        }
        return null;
    }

    /** Формат має збігатися з {@code VillageState.writeToBuf}. */
    public static List<ClientVillage> readFromBuf(PacketByteBuf buf) {
        List<ClientVillage> villages = new ArrayList<>();

        int villageCount = buf.readVarInt();
        for (int i = 0; i < villageCount; i++) {
            String villageId = buf.readString(64);
            String name = buf.readString(64);
            BlockPos center = buf.readBlockPos();

            int pointCount = buf.readVarInt();
            List<BlockPos> points = new ArrayList<>();
            for (int j = 0; j < pointCount; j++) {
                points.add(buf.readBlockPos());
            }

            int holeCount = buf.readVarInt();
            List<List<BlockPos>> holes = new ArrayList<>();
            for (int j = 0; j < holeCount; j++) {
                int holePointCount = buf.readVarInt();
                List<BlockPos> hole = new ArrayList<>();
                for (int k = 0; k < holePointCount; k++) {
                    hole.add(buf.readBlockPos());
                }
                holes.add(hole);
            }

            villages.add(new ClientVillage(villageId, name, center, points, holes));
        }

        return villages;
    }
}
