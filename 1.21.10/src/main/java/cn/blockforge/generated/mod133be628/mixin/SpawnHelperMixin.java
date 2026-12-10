package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import cn.blockforge.generated.mod133be628.UndefSettings;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.SpawnHelper;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** 自然刷怪开关：默认关闭，管理员用 /undef spawn true 打开 */
@Mixin(SpawnHelper.class)
public abstract class SpawnHelperMixin {
    @Inject(method = "spawn", at = @At("HEAD"), cancellable = true)
    private static void undef$blockNaturalSpawn(ServerWorld world, WorldChunk chunk, SpawnHelper.Info info,
                                                List<SpawnGroup> groups, CallbackInfo callback) {
        if (UndefRules.isUndefinedWorld(world) && !UndefSettings.spawnEnabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "populateEntities", at = @At("HEAD"), cancellable = true)
    private static void undef$blockChunkSpawn(ServerWorldAccess world, RegistryEntry<Biome> biome, ChunkPos pos,
                                              Random random, CallbackInfo callback) {
        if (world instanceof ServerWorld serverWorld
                && UndefRules.isUndefinedWorld(serverWorld)
                && !UndefSettings.spawnEnabled()) {
            callback.cancel();
        }
    }
}
