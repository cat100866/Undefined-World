package cn.blockforge.generated.mod133be628;

import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

public final class UndefAccess {
    private UndefAccess() {
    }

    public static boolean isAdmin(CommandSourceStack source) {
        if (source == null) {
            return false;
        }
        if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        return isSingleplayerHost(source.getPlayer());
    }

    public static boolean isAdmin(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        return isSingleplayerHost(player);
    }

    public static boolean hasCheats(CommandSourceStack source) {
        return source != null && source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    public static boolean isSingleplayerHost(ServerPlayer player) {        if (player == null) {
            return false;
        }
        MinecraftServer server = player.level().getServer();
        if (server == null || !server.isSingleplayer()) {
            return false;
        }
        try {
            return server.isSingleplayerOwner(new NameAndId(player.getGameProfile()));
        } catch (Throwable t) {
            // 拿不到主机档案就按「不是主人」处理，宁可少放行也不要多放行。
            return false;
        }
    }
}
