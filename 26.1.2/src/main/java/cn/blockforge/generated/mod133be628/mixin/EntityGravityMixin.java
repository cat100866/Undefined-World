package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityGravityMixin {
    @Inject(method = "getGravity", at = @At("RETURN"), cancellable = true)
    private void undef$scaleGravity(CallbackInfoReturnable<Double> info) {
        Entity self = (Entity) (Object) this;
        Level world = self.level();
        if (world == null) {
            return;
        }
        double factor = UndefRules.gravityMultiplier(world);
        if (factor < 1.0) {
            info.setReturnValue(info.getReturnValueD() * factor);
        }
    }
}
