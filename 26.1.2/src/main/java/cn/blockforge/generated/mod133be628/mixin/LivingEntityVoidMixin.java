package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 无虚空伤害：在「无定义」世界，掉到世界底部也不再每秒扣血 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityVoidMixin {
    @Inject(method = "onBelowWorld", at = @At("HEAD"), cancellable = true)
    private void undef$noVoidDamage(CallbackInfo info) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (UndefRules.isUndefinedWorld(self.level())) {
            info.cancel();
        }
    }
}
