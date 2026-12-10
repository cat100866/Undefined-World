package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import cn.blockforge.generated.mod133be628.UndefSettings;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 刷怪开关的补充：巡逻队、幻翼、流浪商人这类「特殊刷怪器」也一并停掉 */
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
