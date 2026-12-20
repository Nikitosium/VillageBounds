package hik1tka.vb.client;

import net.minecraft.util.math.BlockPos;

import java.util.List;

/** Клієнтська копія території села (приходить пакетом SYNC_VILLAGES). */
public record ClientVillage(String villageId, String name, BlockPos center, List<BlockPos> points, List<List<BlockPos>> holes) {
}
