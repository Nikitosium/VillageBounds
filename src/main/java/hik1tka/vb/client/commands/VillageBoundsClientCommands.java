package hik1tka.vb.client.commands;

import hik1tka.vb.commands.VillageBoundsServerCommands;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

/**
 * Команда /vb showbuffer тепер серверна (щоб працювала разом з /vb remove_territory
 * і перевіряла чити/оп). Сервер лише надсилає пакет, а клієнт перемикає показ буфера.
 */
public class VillageBoundsClientCommands {
    // public static, щоб читати стан з інших файлів
    public static boolean SHOW_BUFFER = false;

    // Назва лишилась, щоб не міняти виклик у VillageBoundsClient
    public static void registerCommands() {
        ClientPlayNetworking.registerGlobalReceiver(
                VillageBoundsServerCommands.TOGGLE_BUFFER_ID,
                (client, handler, buf, responseSender) -> client.execute(
                        VillageBoundsClientCommands::toggleBufferVisibility
                )
        );
    }

    public static int toggleBufferVisibility() {
        SHOW_BUFFER = !SHOW_BUFFER;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(
                    Text.literal("Village buffer render: " + (SHOW_BUFFER ? "ON" : "OFF")),
                    false
            );
        }
        return 1;
    }
}
