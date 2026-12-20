package hik1tka.vb.network;

import hik1tka.vb.item.SettlementProjectItem;
import hik1tka.vb.village.VillageData;
import hik1tka.vb.village.VillageState;

import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayNetworkHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;

/** Серверні обробники пакетів і синхронізація сіл із клієнтами. */
public final class ServerNetworking {

    private ServerNetworking() {
    }

    public static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ModPackets.SET_VILLAGE_NAME_ID, ServerNetworking::onSetVillageName);
        ServerPlayNetworking.registerGlobalReceiver(ModPackets.RENAME_VILLAGE_ID, ServerNetworking::onRenameVillage);
        ServerPlayNetworking.registerGlobalReceiver(ModPackets.BEGIN_EDIT_BORDERS_ID, ServerNetworking::onBeginEditBorders);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> syncVillagesToPlayer(handler.player));
    }

    public static void syncVillagesToPlayer(ServerPlayerEntity player) {
        VillageState state = VillageState.getServerState(player.getServerWorld());

        PacketByteBuf buf = PacketByteBufs.create();
        state.writeToBuf(buf);

        ServerPlayNetworking.send(player, ModPackets.SYNC_VILLAGES_ID, buf);
    }

    private static void onSetVillageName(MinecraftServer server, ServerPlayerEntity player,
                                         ServerPlayNetworkHandler handler, PacketByteBuf buf, PacketSender responseSender) {
        String name = buf.readString(64);

        server.execute(() -> {
            ItemStack stack = player.getMainHandStack();
            if (stack.getItem() instanceof SettlementProjectItem) {
                SettlementProjectItem.setName(stack, name, player);
            }
        });
    }

    private static void onRenameVillage(MinecraftServer server, ServerPlayerEntity player,
                                        ServerPlayNetworkHandler handler, PacketByteBuf buf, PacketSender responseSender) {
        String newName = buf.readString(64);

        server.execute(() -> {
            ItemStack stack = player.getMainHandStack();
            if (!SettlementProjectItem.canManage(player, stack)) {
                player.sendMessage(Text.translatable("message.villagebounds.manage_denied"), true);
                return;
            }

            VillageState state = VillageState.getServerState(player.getServerWorld());
            String villageId = SettlementProjectItem.getVillageId(stack);

            if (!state.renameVillage(villageId, newName)) {
                player.sendMessage(Text.translatable("message.villagebounds.rename_failed"), true);
                return;
            }

            VillageData data = state.getVillageById(villageId);
            if (data == null) {
                player.sendMessage(Text.translatable("message.villagebounds.rename_failed"), true);
                return;
            }

            SettlementProjectItem.linkDocument(stack, data, SettlementProjectItem.getDocumentId(stack));
            player.sendMessage(Text.translatable("message.villagebounds.rename_success", newName), true);
            syncVillagesToPlayer(player);
        });
    }

    private static void onBeginEditBorders(MinecraftServer server, ServerPlayerEntity player,
                                           ServerPlayNetworkHandler handler, PacketByteBuf buf, PacketSender responseSender) {
        server.execute(() -> {
            ItemStack stack = player.getMainHandStack();
            if (!SettlementProjectItem.canManage(player, stack)) {
                player.sendMessage(Text.translatable("message.villagebounds.manage_denied"), true);
                return;
            }

            VillageState state = VillageState.getServerState(player.getServerWorld());
            String villageId = SettlementProjectItem.getVillageId(stack);
            VillageData data = state.getVillageById(villageId);

            if (data == null) {
                player.sendMessage(Text.translatable("message.villagebounds.document_invalid"), true);
                return;
            }

            SettlementProjectItem.beginEditOnDocument(stack, data, SettlementProjectItem.getDocumentId(stack));
            player.sendMessage(Text.translatable("message.villagebounds.edit_mode_started"), true);
        });
    }
}
