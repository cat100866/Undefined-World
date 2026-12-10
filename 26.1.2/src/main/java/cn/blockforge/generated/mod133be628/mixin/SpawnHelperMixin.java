package cn.blockforge.generated.mod133be628.mixin;

import cn.blockforge.generated.mod133be628.UndefRules;
import cn.blockforge.generated.mod133be628.UndefSettings;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** 自然刷怪开关：默认关闭，管理员用 /undef spawn true 打开 */
@Mixin(NaturalSpawner.class)
public abstract class SpawnHelperMixin {
    @Inject(method = "spawnForChunk", at = @At("HEAD"), cancellable = true)
    private static void undef$blockNaturalSpawn(ServerLevel world, LevelChunk chunk, NaturalSpawner.SpawnState state,
                                                List<MobCategory> groups, CallbackInfo callback) {
        if (UndefRules.isUndefinedWorld(world) && !UndefSettings.spawnEnabled()) {
            callback.cancel();
        }
    }

    @Inject(method = "spawnMobsForChunkGeneration", at = @At("HEAD"), cancellable = true)
    private static void undef$blockChunkSpawn(ServerLevelAccessor world, Holder<Biome> biome, ChunkPos pos,
                                              RandomSource random, CallbackInfo callback) {
        if (world instanceof ServerLevel serverWorld
                && UndefRules.isUndefinedWorld(serverWorld)
                && !UndefSettings.spawnEnabled()) {
            callback.cancel();
        }
    }
}
