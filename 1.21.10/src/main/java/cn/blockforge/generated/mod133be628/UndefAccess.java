package cn.blockforge.generated.mod133be628;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;

public final class UndefAccess {
    private UndefAccess() {
    }

    public static boolean isAdmin(ServerCommandSource source) {
        if (source == null) {
            return false;
        }
        if (source.hasPermissionLevel(2)) {
            return true;
        }
        return isSingleplayerHost(source.getPlayer());
    }

    public static boolean isAdmin(ServerPlayerEntity player) {
        if (player == null) {
            return false;
        }
        if (player.hasPermissionLevel(2)) {
            return true;
        }
        return isSingleplayerHost(player);
    }

    public static boolean hasCheats(ServerCommandSource source) {
        return source != null && source.hasPermissionLevel(2);
    }

    public static boolean isSingleplayerHost(ServerPlayerEntity player) {
        if (player == null) {
            return false;
        }
        MinecraftServer server = player.getEntityWorld().getServer();
        if (server == null || !server.isSingleplayer()) {
            return false;
        }
        try {
            return server.isHost(new PlayerConfigEntry(player.getGameProfile()));
        } catch (Throwable t) {
            // 拿不到主机档案就按「不是主人」处理，宁可少放行也不要多放行。
            return false;
        }
    }
}
