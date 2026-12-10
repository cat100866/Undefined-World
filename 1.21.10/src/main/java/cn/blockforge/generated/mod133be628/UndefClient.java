package cn.blockforge.generated.mod133be628;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

public final class UndefClient implements ClientModInitializer {
    private static KeyBinding openSeedDialog;

    @Override
    public void onInitializeClient() {
        openSeedDialog = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.mod_133be628.seed_chunk",
                GLFW.GLFW_KEY_L,
                KeyBinding.Category.MISC));

        ClientPlayNetworking.registerGlobalReceiver(UndefSyncPayload.ID, (payload, context) ->
                UndefClientState.set(payload.gravity(), payload.spawnEnabled(), payload.flyEnabled(),
                        payload.unlocked()));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                return;
            }
            while (openSeedDialog.wasPressed()) {
                if (!canManage(client)) {
                    // 不是管理员就只提示一句，窗口不弹。

                    client.player.sendMessage(Text.translatable("message.mod_133be628.not_admin"), true);
                    continue;
                }
                if (!inUndefinedWorld(client) && !UndefClientState.unlocked()) {
                    client.player.sendMessage(Text.translatable("message.mod_133be628.locked"), false);
                    continue;
                }
                if (client.currentScreen == null) {
                    client.setScreen(new UndefSeedScreen());
                }
            }
        });
    }

    private static boolean inUndefinedWorld(MinecraftClient client) {
        if (client.world == null) {
            return false;
        }
        return client.world.getDimensionEntry().getKey()
                .map(key -> key.equals(UndefMod.DIMENSION_TYPE_KEY))
                .orElse(false);
    }

    private static boolean canManage(MinecraftClient client) {
        if (client.isIntegratedServerRunning()) {
            return true;
        }
        return client.player != null && client.player.hasPermissionLevel(2);
    }
}
