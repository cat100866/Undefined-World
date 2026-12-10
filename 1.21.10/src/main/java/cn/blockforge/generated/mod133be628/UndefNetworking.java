package cn.blockforge.generated.mod133be628;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

public final class UndefNetworking {
    private UndefNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.playC2S().register(UndefSeedPayload.ID, UndefSeedPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(UndefSyncPayload.ID, UndefSyncPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(UndefSeedPayload.ID, (payload, context) ->
                context.server().execute(() -> dispatch(context.player(), payload)));
    }

    private static void dispatch(ServerPlayerEntity player, UndefSeedPayload payload) {
        String action = payload.action() == null ? "" : payload.action();
        if ("structures".equals(action)) {
            UndefPostGen.generateStructures(player.getCommandSource(),
                    UndefPostGen.StructureMode.byId(payload.mode()));
        } else if ("regen".equals(action)) {
            UndefPostGen.regenerate(player.getCommandSource(),
                    UndefPostGen.RegenMode.byId(payload.mode()));
        } else {
            UndefChunks.generate(player, payload.seed(), payload.world(), payload.biome(),
                    payload.range(), payload.coords(), payload.detail());
        }
    }

    public static void syncTo(ServerPlayerEntity player) {
        ServerPlayNetworking.send(player, new UndefSyncPayload(
                UndefSettings.gravity(), UndefSettings.spawnEnabled(), UndefSettings.flyEnabled(),
                UndefSettings.unlocked()));
    }

    public static void broadcast(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            syncTo(player);
        }
    }
}
