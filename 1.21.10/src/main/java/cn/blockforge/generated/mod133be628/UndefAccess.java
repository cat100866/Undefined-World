package cn.blockforge.generated.mod133be628;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerConfigEntry;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;

/** 权限判定：谁能改无定义世界的参数、谁能按 L 生成区块 */
public final class UndefAccess {
    private UndefAccess() {
    }

    /** 命令源能不能用这些命令：op / 命令方块 / 控制台 / 单人存档主人 */
    public static boolean isAdmin(ServerCommandSource source) {
        if (source == null) {
            return false;
        }
        if (source.hasPermissionLevel(2)) {
            return true;
        }
        return isSingleplayerHost(source.getPlayer());
    }

    /** 这个玩家能不能用：op / 单人存档主人 */
    public static boolean isAdmin(ServerPlayerEntity player) {
        if (player == null) {
            return false;
        }
        if (player.hasPermissionLevel(2)) {
            return true;
        }
        return isSingleplayerHost(player);
    }

    /** 真的开着作弊：不看单人主机，只看权限等级 */
    public static boolean hasCheats(ServerCommandSource source) {
        return source != null && source.hasPermissionLevel(2);
    }

    /** 是不是单人存档的主人（主机本人） */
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
