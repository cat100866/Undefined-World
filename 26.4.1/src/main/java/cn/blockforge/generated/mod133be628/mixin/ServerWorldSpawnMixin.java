package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import cn.blockforge.generated.mod133be628.UndefSettings;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerWorldSpawnMixin {
    @Inject(method = "tickCustomSpawners", at = @At("HEAD"), cancellable = true)
    private void undef$blockSpecialSpawners(boolean spawnMonsters, CallbackInfo callback) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (UndefRules.isUndefinedWorld(self) && !UndefSettings.spawnEnabled()) {
            callback.cancel();
        }
    }
}
