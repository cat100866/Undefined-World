package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import cn.blockforge.generated.mod133be628.UndefSettings;
import net.minecraft.server.world.ServerWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerWorld.class)
public abstract class ServerWorldSpawnMixin {
    @Inject(method = "tickSpawners", at = @At("HEAD"), cancellable = true)
    private void undef$blockSpecialSpawners(boolean spawnMonsters, CallbackInfo callback) {
        ServerWorld self = (ServerWorld) (Object) this;
        if (UndefRules.isUndefinedWorld(self) && !UndefSettings.spawnEnabled()) {
            callback.cancel();
        }
    }
}
