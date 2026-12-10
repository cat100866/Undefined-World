package cn.blockforge.generated.mod133be628;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** 客户端与服务器之间的两个小包： */
public final class UndefNetworking {
    private UndefNetworking() {
    }

    public static void init() {
        PayloadTypeRegistry.serverboundPlay().register(UndefSeedPayload.TYPE, UndefSeedPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(UndefSyncPayload.TYPE, UndefSyncPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(UndefSeedPayload.TYPE, (payload, context) ->
                context.server().execute(() -> dispatch(context.player(), payload)));
    }

    /** 按 action 分发；空 action 当作地形生成，兼容旧客户端 */
    private static void dispatch(ServerPlayer player, UndefSeedPayload payload) {
        String action = payload.action() == null ? "" : payload.action();
        if ("structures".equals(action)) {
            UndefPostGen.generateStructures(player.createCommandSourceStack(),
                    UndefPostGen.StructureMode.byId(payload.mode()));
        } else if ("regen".equals(action)) {
            UndefPostGen.regenerate(player.createCommandSourceStack(),
                    UndefPostGen.RegenMode.byId(payload.mode()));
        } else {
            UndefChunks.generate(player, payload.seed(), payload.world(), payload.biome(),
                    payload.range(), payload.coords(), payload.detail());
        }
    }

    public static void syncTo(ServerPlayer player) {
        ServerPlayNetworking.send(player, new UndefSyncPayload(
                UndefSettings.gravity(), UndefSettings.spawnEnabled(), UndefSettings.flyEnabled(),
                UndefSettings.unlocked()));
    }

    public static void broadcast(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            syncTo(player);
        }
    }
}
