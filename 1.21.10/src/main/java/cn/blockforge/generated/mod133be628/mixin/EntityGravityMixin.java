package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityGravityMixin {
    @Inject(method = "getFinalGravity", at = @At("RETURN"), cancellable = true)
    private void undef$scaleGravity(CallbackInfoReturnable<Double> info) {
        Entity self = (Entity) (Object) this;
        World world = self.getEntityWorld();
        if (world == null) {
            return;
        }
        double factor = UndefRules.gravityMultiplier(world);
        if (factor < 1.0) {
            info.setReturnValue(info.getReturnValueD() * factor);
        }
    }
}
