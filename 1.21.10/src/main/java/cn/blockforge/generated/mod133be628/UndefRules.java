package cn.blockforge.generated.mod133be628;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.player.PlayerAbilities;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.GlobalPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProperties;

/** 世界规则：只作用于「无定义」维度类型的主世界 */
public final class UndefRules {
    private UndefRules() {
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            UndefSettings.load(server);
            // 虚空世界没有地面，原版算出来的出生点在世界的底部；这里统一改到空中。
            ServerWorld overworld = server.getOverworld();
            if (isUndefinedWorld(overworld)) {
                overworld.setSpawnPoint(new WorldProperties.SpawnPoint(
                        GlobalPos.create(World.OVERWORLD, new BlockPos(0, UndefSettings.SPAWN_Y, 0)), 0.0f, 0.0f));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> UndefSettings.save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            UndefNetworking.syncTo(handler.player);
            if (isUndefinedWorld(handler.player.getEntityWorld())) {
                // 默认开着飞行：进来就先让他浮起来，省得先掉下去再自己按。
                applyFlightRule(handler.player, true);
                handler.player.sendMessage(Text.translatable("message.mod_133be628.welcome"), false);
            }
        });
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            // 离开无定义主世界时把借出去的飞行还掉，下界/末地照原版。
            if (isUndefinedWorld(origin) && !isUndefinedWorld(destination)
                    && !player.isCreative() && !player.isSpectator()) {
                PlayerAbilities abilities = player.getAbilities();
                abilities.allowFlying = false;
                abilities.flying = false;
                player.sendAbilitiesUpdate();
            }
            // 从别的维度走进无定义主世界：按设置把飞行给上。
            if (!isUndefinedWorld(origin) && isUndefinedWorld(destination)) {
                applyFlightRule(player, true);
            }
        });
        ServerTickEvents.END_WORLD_TICK.register(UndefRules::tickWorld);
    }

    /** 按设置调这个玩家的飞行 */
    public static void applyFlightRule(ServerPlayerEntity player, boolean startFlying) {
        if (player.isSpectator()) {
            return;
        }
        PlayerAbilities abilities = player.getAbilities();
        boolean changed = false;
        if (UndefSettings.flyEnabled()) {
            if (!abilities.allowFlying) {
                abilities.allowFlying = true;
                changed = true;
            }
            if (startFlying && !abilities.flying) {
                abilities.flying = true;
                changed = true;
            }
        } else if (!player.isCreative() && (abilities.allowFlying || abilities.flying)) {
            // 关掉飞行：创造模式本来就自带飞行，不动它。
            abilities.allowFlying = false;
            abilities.flying = false;
            changed = true;
        }
        if (changed) {
            player.sendAbilitiesUpdate();
        }
    }

    /** 这个维度是不是「无定义」类型（不看维度名，只看维度类型） */
    public static boolean isUndefinedWorld(World world) {
        return world != null && world.getDimensionEntry().matchesKey(UndefMod.DIMENSION_TYPE_KEY);
    }

    /** 重力倍率：1.0 表示原版重力，0 表示完全零重力 */
    public static double gravityMultiplier(World world) {
        if (!isUndefinedWorld(world)) {
            return 1.0;
        }
        return world.isClient() ? UndefClientState.gravity() : UndefSettings.gravity();
    }

    private static void tickWorld(ServerWorld world) {
        if (!isUndefinedWorld(world)) {
            return;
        }
        int rescueY = world.getBottomY() + 4;
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (!player.isSpectator()) {
                // 双击空格就能落地）；关掉飞行时把借出去的还回去。
                applyFlightRule(player, false);
            }
            // 万一落在世界最底部（例如从旧存档出生点掉下去），送回空中。
            if (player.getY() < rescueY) {
                player.requestTeleport(player.getX(), UndefSettings.SPAWN_Y, player.getZ());
            }
        }
    }
}
