package cn.blockforge.generated.mod133be628;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributeReader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.core.particles.ParticleOptions;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

/** 一个「假的迷你世界」，只包着后台那个临时区块 */
final class UndefFeatureWorld implements WorldGenLevel {
    private final ProtoChunk chunk;
    private final ChunkPos pos;
    /** 造「旁边那一格的空壳」要用；和主区块用同一套调色板工厂 */
    private final PalettedContainerFactory palettes;
    /** 旁边各格各自的空壳（键是区块坐标），写进去的方块最后不用 */
    private final Map<Long, ProtoChunk> neighbours = new HashMap<>();
    private final long seed;
    private final RegistryAccess registries;
    private final DimensionType dimension;
    private final BiomeSource biomeSource;
    private final Climate.Sampler sampler;
    private final int seaLevel;
    private final RandomSource random;
    private final FeatureFlagSet enabledFeatures;
    private final BiomeManager biomeAccess;
    private final WorldBorder worldBorder = new WorldBorder();
    private final LevelHeightAccessor view;

    private int[] columnTops;
    /** 假的难度实例：装饰阶段偶尔会问，给个和平难度就够 */
    private final DifficultyInstance difficulty;
    /** 假的 ticks 序号，只增不减 */
    private long subTickCount;

    private final LevelLightEngine lightEngine;

    UndefFeatureWorld(ProtoChunk chunk, PalettedContainerFactory palettes, long seed, RegistryAccess registries,
                      DimensionType dimension, BiomeSource biomeSource,
                      Climate.Sampler sampler, int seaLevel,
                      FeatureFlagSet enabledFeatures, int[] columnTops) {
        this.chunk = chunk;
        this.pos = chunk.getPos();
        this.palettes = palettes;
        this.seed = seed;
        this.registries = registries;
        this.dimension = dimension;
        this.biomeSource = biomeSource;
        this.sampler = sampler;
        this.seaLevel = seaLevel;
        this.random = RandomSource.create(seed);
        this.enabledFeatures = enabledFeatures;
        this.columnTops = columnTops;
        this.view = chunk.getHeightAccessorForGeneration();
        this.biomeAccess = new BiomeManager(this, BiomeManager.obfuscateSeed(seed));
        this.difficulty = new DifficultyInstance(Difficulty.PEACEFUL, 0L, 0L, 0.0f);
        this.lightEngine = new LevelLightEngine(new LightChunkGetter() {
            @Override
            public @Nullable LightChunk getChunkForLighting(int cx, int cz) {
                return null;
            }

            @Override
            public BlockGetter getLevel() {
                return UndefFeatureWorld.this;
            }
        }, false, false) {
            @Override
            public int getRawBrightness(BlockPos pos, int skyDampen) {
                return UndefFeatureWorld.this.approxBrightness(pos, skyDampen);
            }
        };
    }

    /** 给「亮处/暗处」类 feature 一个够用的亮度 */
    private int approxBrightness(BlockPos pos, int skyDampen) {
        if (!inChunk(pos)) {
            return Math.max(0, 15 - skyDampen);
        }
        int top = this.columnTops[((pos.getZ() & 15) << 4) | (pos.getX() & 15)];
        return pos.getY() > top ? Math.max(0, 15 - skyDampen) : 0;
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        if (!inChunk(pos)) {
            return Blocks.AIR.defaultBlockState();
        }
        return this.chunk.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        if (!inChunk(pos)) {
            return Blocks.AIR.defaultBlockState().getFluidState();
        }
        return this.chunk.getFluidState(pos);
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int maxUpdateDepth) {
        if (!inChunk(pos)) {
            return false;
        }
        this.chunk.setBlockState(pos, state, 0);
        return true;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean move) {
        return setBlock(pos, Blocks.AIR.defaultBlockState(), 0, 512);
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drop, @Nullable Entity breakingEntity, int maxUpdateDepth) {
        // 装饰阶段不会真的去「破坏方块掉东西」，这里什么都不做。
        return false;
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return inChunk(pos) ? this.chunk.getBlockEntity(pos) : null;
    }

    @Override
    public <T extends BlockEntity> Optional<T> getBlockEntity(BlockPos pos, BlockEntityType<T> type) {
        BlockEntity entity = getBlockEntity(pos);
        return entity != null && entity.getType() == type ? Optional.of((T) entity) : Optional.empty();
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> state) {
        return state.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> state) {
        return state.test(getFluidState(pos));
    }

    /** 原版写方块之前会先问一句「这里能写吗」。这里就问「在不在这一个区块里」： */
    public boolean isValidForSetBlock(BlockPos pos) {
        return inChunk(pos);
    }

    @Override
    public int getHeight(Heightmap.Types heightmap, int x, int z) {
        // 用进装饰之前量好的每列地表高度，省得再扫一遍，也不会拿到一张空表。
        return this.columnTops[((z & 15) << 4) | (x & 15)] + 1;
    }

    @Override
    public BlockPos getHeightmapPos(Heightmap.Types type, BlockPos pos) {
        return pos.atY(getHeight(type, pos.getX(), pos.getZ()));
    }

    /** 装饰开始前把量好的每列地表高度交进来 */
    void setColumnTops(int[] tops) {
        if (tops != null && tops.length == 256) {
            this.columnTops = tops;
        }
    }

    @Override
    public int getHeight() {
        return this.view.getHeight();
    }

    @Override
    public int getMinY() {
        return this.view.getMinY();
    }

    @Override
    @Nullable
    public ChunkAccess getChunk(int chunkX, int chunkZ, ChunkStatus leastStatus, boolean create) {
        if (chunkX == this.pos.x() && chunkZ == this.pos.z()) {
            return this.chunk;
        }
        // 旁边那一格：给一个空的临时区块。
        // 让它写进自己的空壳里，别让主区块的那一节被重复加锁（那把锁不能重入，会永久卡死）。
        long key = ChunkPos.pack(chunkX, chunkZ);
        ProtoChunk fake = this.neighbours.get(key);
        if (fake == null) {
            fake = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.EMPTY,
                    this.view, this.palettes, null);
            this.neighbours.put(key, fake);
        }
        return fake;
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        return true;
    }

    @Nullable
    @Override
    public BlockGetter getChunkForCollisions(int chunkX, int chunkZ) {
        return getChunk(chunkX, chunkZ, ChunkStatus.FULL, true);
    }

    @Override
    public Holder<Biome> getNoiseBiome(int biomeX, int biomeY, int biomeZ) {
        return getUncachedNoiseBiome(biomeX, biomeY, biomeZ);
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int biomeX, int biomeY, int biomeZ) {
        int minX = this.pos.getMinBlockX() >> 2;
        int minZ = this.pos.getMinBlockZ() >> 2;
        int minY = QuartPos.fromBlock(this.view.getMinY());
        int maxY = QuartPos.fromBlock(this.view.getMaxY());
        int x = Mth.clamp(biomeX, minX, minX + 3);
        int z = Mth.clamp(biomeZ, minZ, minZ + 3);
        int y = Mth.clamp(biomeY, minY, maxY);
        try {
            return this.chunk.getNoiseBiome(x, y, z);
        } catch (Throwable t) {
            return this.biomeSource.getNoiseBiome(biomeX, biomeY, biomeZ, this.sampler);
        }
    }

    @Override
    public BiomeManager getBiomeManager() {
        return this.biomeAccess;
    }

    @Override
    public long getSeed() {
        return this.seed;
    }

    @Override
    public int getSeaLevel() {
        return this.seaLevel;
    }

    @Override
    public int getSkyDarken() {
        return 15;
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public DimensionType dimensionType() {
        return this.dimension;
    }

    @Override
    public RegistryAccess registryAccess() {
        return this.registries;
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return this.enabledFeatures;
    }

    @Override
    public EnvironmentAttributeReader environmentAttributes() {
        return EnvironmentAttributeReader.EMPTY;
    }

    @Nullable
    @Override
    public LevelLightEngine getLightEngine() {
        return this.lightEngine;
    }

    @Override
    public WorldBorder getWorldBorder() {
        return this.worldBorder;
    }

    @Override
    public List<VoxelShape> getEntityCollisions(@Nullable Entity source, AABB testArea) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity except, AABB box, Predicate<? super Entity> predicate) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> filter, AABB box,
                                                  Predicate<? super T> predicate) {
        return List.of();
    }

    @Override
    public void playSound(@Nullable Entity source, BlockPos pos, SoundEvent sound, SoundSource category,
                          float volume, float pitch) {
    }

    @Override
    public void addParticle(ParticleOptions parameters, double x, double y, double z,
                            double velocityX, double velocityY, double velocityZ) {
    }

    @Override
    public void levelEvent(@Nullable Entity source, int eventId, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 emitterPos, GameEvent.Context context) {
    }

    @Override
    public RandomSource getRandom() {
        return this.random;
    }

    @Override
    public long nextSubTickCount() {
        return this.subTickCount++;
    }

    @Override
    public <T> ScheduledTick<T> createTick(BlockPos pos, T type, int delay, TickPriority priority) {
        return new ScheduledTick<>(type, pos, 0L, priority, 0L);
    }

    @Override
    public <T> ScheduledTick<T> createTick(BlockPos pos, T type, int delay) {
        return new ScheduledTick<>(type, pos, 0L, TickPriority.NORMAL, 0L);
    }

    @Override
    public LevelTickAccess<net.minecraft.world.level.block.Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<net.minecraft.world.level.material.Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Nullable
    @Override
    public LevelData getLevelData() {
        return null;
    }

    @Nullable
    @Override
    public MinecraftServer getServer() {
        return null;
    }

    @Nullable
    @Override
    public ChunkSource getChunkSource() {
        return null;
    }

    @Nullable
    @Override
    public ServerLevel getLevel() {
        return null;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return this.difficulty;
    }

    /** 只认这一个临时区块的坐标；区块外一律当空气，和原版「区块没加载」时的表现一致 */
    private boolean inChunk(BlockPos pos) {
        return (pos.getX() >> 4) == this.pos.x()
                && (pos.getZ() >> 4) == this.pos.z()
                && this.view.isInsideBuildHeight(pos.getY());
    }
}
