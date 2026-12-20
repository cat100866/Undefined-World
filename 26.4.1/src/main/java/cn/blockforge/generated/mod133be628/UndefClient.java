package cn.blockforge.generated.mod133be628;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.Permissions;
import com.mojang.blaze3d.platform.InputConstants;

public final class UndefClient implements ClientModInitializer {
    private static KeyMapping openSeedDialog;

    @Override
    public void onInitializeClient() {
        openSeedDialog = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.mod_133be628.seed_chunk",
                InputConstants.KEY_L,
                KeyMapping.Category.MISC));

        ClientPlayNetworking.registerGlobalReceiver(UndefSyncPayload.TYPE, (payload, context) ->
                UndefClientState.set(payload.gravity(), payload.spawnEnabled(), payload.flyEnabled(),
                        payload.unlocked()));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) {
                return;
            }
            while (openSeedDialog.consumeClick()) {
                if (!canManage(client)) {
                    // 不是管理员就只提示一句，窗口不弹。

                    client.player.sendSystemMessage(Component.translatable("message.mod_133be628.not_admin"));
                    continue;
                }
                if (!inUndefinedWorld(client) && !UndefClientState.unlocked()) {
                    client.player.sendSystemMessage(Component.translatable("message.mod_133be628.locked"));
                    continue;
                }
                if (client.gui.screen() == null) {
                    client.setScreenAndShow(new UndefSeedScreen());
                }
            }
        });
    }

    private static boolean inUndefinedWorld(Minecraft client) {
        if (client.level == null) {
            return false;
        }
        return client.level.dimensionTypeRegistration().unwrapKey()
                .map(key -> key.equals(UndefMod.DIMENSION_TYPE_KEY))
                .orElse(false);
    }

    private static boolean canManage(Minecraft client) {
        if (client.hasSingleplayerServer()) {
            return true;
        }
        return client.player != null && client.player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
