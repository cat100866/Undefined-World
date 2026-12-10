package cn.blockforge.generated.mod133be628;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;

public final class UndefRules {
    private UndefRules() {
    }

    public static void init() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            UndefSettings.load(server);
            // 虚空世界没有地面，原版算出来的出生点在世界的底部；这里统一改到空中。
            ServerLevel overworld = server.overworld();
            if (isUndefinedWorld(overworld)) {
                overworld.setRespawnData(LevelData.RespawnData.of(
                        Level.OVERWORLD, new BlockPos(0, UndefSettings.SPAWN_Y, 0), 0.0f, 0.0f));
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> UndefSettings.save());
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            UndefNetworking.syncTo(handler.player);
            if (isUndefinedWorld(handler.player.level())) {
                // 默认开着飞行：进来就先让他浮起来，省得先掉下去再自己按。
                applyFlightRule(handler.player, true);
                handler.player.sendSystemMessage(Component.translatable("message.mod_133be628.welcome"), false);
            }
        });
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
            // 离开无定义主世界时把借出去的飞行还掉，下界/末地照原版。
            if (isUndefinedWorld(origin) && !isUndefinedWorld(destination)
                    && !player.isCreative() && !player.isSpectator()) {
                Abilities abilities = player.getAbilities();
                abilities.mayfly = false;
                abilities.flying = false;
                player.onUpdateAbilities();
            }
            // 从别的维度走进无定义主世界：按设置把飞行给上。
            if (!isUndefinedWorld(origin) && isUndefinedWorld(destination)) {
                applyFlightRule(player, true);
            }
        });
        ServerTickEvents.END_LEVEL_TICK.register(UndefRules::tickWorld);
    }

    public static void applyFlightRule(ServerPlayer player, boolean startFlying) {
        if (player.isSpectator()) {
            return;
        }
        Abilities abilities = player.getAbilities();
        boolean changed = false;
        if (UndefSettings.flyEnabled()) {
            if (!abilities.mayfly) {
                abilities.mayfly = true;
                changed = true;
            }
            if (startFlying && !abilities.flying) {
                abilities.flying = true;
                changed = true;
            }
        } else if (!player.isCreative() && (abilities.mayfly || abilities.flying)) {
            // 关掉飞行：创造模式本来就自带飞行，不动它。
            abilities.mayfly = false;
            abilities.flying = false;
            changed = true;
        }
        if (changed) {
            player.onUpdateAbilities();
        }
    }

    public static boolean isUndefinedWorld(Level world) {
        return world != null && world.dimensionTypeRegistration().is(UndefMod.DIMENSION_TYPE_KEY);
    }

    public static double gravityMultiplier(Level world) {
        if (!isUndefinedWorld(world)) {
            return 1.0;
        }
        return world.isClientSide() ? UndefClientState.gravity() : UndefSettings.gravity();
    }

    private static void tickWorld(ServerLevel world) {
        if (!isUndefinedWorld(world)) {
            return;
        }
        int rescueY = world.getMinY() + 4;
        for (ServerPlayer player : world.players()) {
            if (!player.isSpectator()) {
                // 双击空格就能落地）；关掉飞行时把借出去的还回去。
                applyFlightRule(player, false);
            }
            // 万一落在世界最底部（例如从旧存档出生点掉下去），送回空中。
            if (player.getY() < rescueY) {
                player.teleportTo(player.getX(), UndefSettings.SPAWN_Y, player.getZ());
            }
        }
    }
}
