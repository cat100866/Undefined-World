package cn.blockforge.generated.mod133be628;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.Entity;
import net.minecraft.fluid.FluidState;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.resource.featuretoggle.FeatureSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.TypeFilter;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.StructureWorldAccess;
import net.minecraft.world.WorldProperties;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeAccess;
import net.minecraft.world.biome.source.BiomeCoords;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.biome.source.util.MultiNoiseUtil;
import net.minecraft.world.border.WorldBorder;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkManager;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.PalettesFactory;
import net.minecraft.world.chunk.ProtoChunk;
import net.minecraft.world.chunk.UpgradeData;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.event.GameEvent;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.tick.EmptyTickSchedulers;
import net.minecraft.world.tick.OrderedTick;
import net.minecraft.world.tick.QueryableTickScheduler;
import net.minecraft.world.tick.TickPriority;
import net.minecraft.world.Heightmap;
import net.minecraft.block.Block;
import net.minecraft.fluid.Fluid;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.light.LightingProvider;
import net.minecraft.world.LightType;
import net.minecraft.world.BlockView;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/** 一个「假的迷你世界」，只包着后台那个临时区块 */
final class UndefFeatureWorld implements StructureWorldAccess {
    private final ProtoChunk chunk;
    private final ChunkPos pos;
    /** 造「旁边那一格的空壳」要用；和主区块用同一套调色板工厂 */
    private final PalettesFactory palettes;
    /** 旁边各格各自的空壳（键是区块坐标），写进去的方块最后不用 */
    private final Map<Long, ProtoChunk> neighbours = new HashMap<>();
    private final long seed;
    private final DynamicRegistryManager registries;
    private final DimensionType dimension;
    private final BiomeSource biomeSource;
    private final MultiNoiseUtil.MultiNoiseSampler sampler;
    private final int seaLevel;
    private final Random random;
    private final FeatureSet enabledFeatures;
    private final BiomeAccess biomeAccess;
    private final WorldBorder worldBorder = new WorldBorder();
    private final HeightLimitView view;

    private int[] columnTops;

    UndefFeatureWorld(ProtoChunk chunk, PalettesFactory palettes, long seed, DynamicRegistryManager registries,
                      DimensionType dimension, BiomeSource biomeSource,
                      MultiNoiseUtil.MultiNoiseSampler sampler, int seaLevel,
                      FeatureSet enabledFeatures, int[] columnTops) {
        this.chunk = chunk;
        this.pos = chunk.getPos();
        this.palettes = palettes;
        this.seed = seed;
        this.registries = registries;
        this.dimension = dimension;
        this.biomeSource = biomeSource;
        this.sampler = sampler;
        this.seaLevel = seaLevel;
        this.random = Random.create(seed);
        this.enabledFeatures = enabledFeatures;
        this.columnTops = columnTops;
        this.view = chunk.getHeightLimitView();
        this.biomeAccess = new BiomeAccess(this, BiomeAccess.hashSeed(seed));
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        if (!inChunk(pos)) {
            return Blocks.AIR.getDefaultState();
        }
        return this.chunk.getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        if (!inChunk(pos)) {
            return Blocks.AIR.getDefaultState().getFluidState();
        }
        return this.chunk.getFluidState(pos);
    }

    @Override
    public boolean setBlockState(BlockPos pos, BlockState state, int flags, int maxUpdateDepth) {
        if (!inChunk(pos)) {
            return false;
        }
        this.chunk.setBlockState(pos, state, 0);
        return true;
    }

    @Override
    public boolean isValidForSetBlock(BlockPos pos) {
        return inChunk(pos);
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean move) {
        return setBlockState(pos, Blocks.AIR.getDefaultState(), 0, 512);
    }

    @Override
    public boolean breakBlock(BlockPos pos, boolean drop, @Nullable Entity breakingEntity, int maxUpdateDepth) {
        // 装饰阶段不会真的去「破坏方块掉东西」，这里什么都不做。
        return false;
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return inChunk(pos) ? this.chunk.getBlockEntity(pos) : null;
    }

    @Override
    public int getTopY(Heightmap.Type heightmap, int x, int z) {
        // 用进装饰之前量好的每列地表高度，省得再扫一遍，也不会拿到一张空表。
        return this.columnTops[((z & 15) << 4) | (x & 15)] + 1;
    }

    /** 装饰开始前把量好的每列地表高度交进来 */
    void setColumnTops(int[] tops) {
        if (tops != null && tops.length == 256) {
            this.columnTops = tops;
        }
    }

    @Override
    public boolean testBlockState(BlockPos pos, Predicate<BlockState> state) {
        return state.test(getBlockState(pos));
    }

    @Override
    public boolean testFluidState(BlockPos pos, Predicate<FluidState> state) {
        return state.test(getFluidState(pos));
    }

    @Override
    @Nullable
    public Chunk getChunk(int chunkX, int chunkZ, ChunkStatus leastStatus, boolean create) {
        if (chunkX == this.pos.x && chunkZ == this.pos.z) {
            return this.chunk;
        }
        // 旁边那一格：给一个空的临时区块。
        // 让它写进自己的空壳里，别让主区块的那一节被重复加锁（那把锁不能重入，会永久卡死）。
        long key = ChunkPos.toLong(chunkX, chunkZ);
        ProtoChunk fake = this.neighbours.get(key);
        if (fake == null) {
            fake = new ProtoChunk(new ChunkPos(chunkX, chunkZ), UpgradeData.NO_UPGRADE_DATA,
                    this.view, this.palettes, null);
            this.neighbours.put(key, fake);
        }
        return fake;
    }

    @Override
    public boolean isChunkLoaded(int chunkX, int chunkZ) {
        return true;
    }

    @Nullable
    @Override
    public BlockView getChunkAsView(int chunkX, int chunkZ) {
        return getChunk(chunkX, chunkZ, ChunkStatus.FULL, true);
    }

    @Override
    public WorldBorder getWorldBorder() {
        return this.worldBorder;
    }

    @Override
    public long getSeed() {
        return this.seed;
    }

    @Override
    public Random getRandom() {
        return this.random;
    }

    @Override
    public int getSeaLevel() {
        return this.seaLevel;
    }

    @Override
    public int getAmbientDarkness() {
        return 0;
    }

    @Override
    public boolean isClient() {
        return false;
    }

    @Override
    public DimensionType getDimension() {
        return this.dimension;
    }

    @Override
    public int getHeight() {
        return this.view.getHeight();
    }

    @Override
    public int getBottomY() {
        return this.view.getBottomY();
    }

    @Override
    public BiomeAccess getBiomeAccess() {
        return this.biomeAccess;
    }

    @Override
    public RegistryEntry<Biome> getBiomeForNoiseGen(int biomeX, int biomeY, int biomeZ) {
        int minX = this.pos.getStartX() >> 2;
        int minZ = this.pos.getStartZ() >> 2;
        int minY = BiomeCoords.fromBlock(this.view.getBottomY());
        int maxY = BiomeCoords.fromBlock(this.view.getTopYInclusive());
        int x = MathHelper.clamp(biomeX, minX, minX + 3);
        int z = MathHelper.clamp(biomeZ, minZ, minZ + 3);
        int y = MathHelper.clamp(biomeY, minY, maxY);
        try {
            return this.chunk.getBiomeForNoiseGen(x, y, z);
        } catch (Throwable t) {
            return this.biomeSource.getBiome(biomeX, biomeY, biomeZ, this.sampler);
        }
    }

    @Override
    public RegistryEntry<Biome> getGeneratorStoredBiome(int biomeX, int biomeY, int biomeZ) {
        return getBiomeForNoiseGen(biomeX, biomeY, biomeZ);
    }

    @Override
    public DynamicRegistryManager getRegistryManager() {
        return this.registries;
    }

    @Override
    public FeatureSet getEnabledFeatures() {
        return this.enabledFeatures;
    }

    @Override
    public float getBrightness(Direction direction, boolean shaded) {
        return 1.0F;
    }

    @Override
    @Nullable
    public LightingProvider getLightingProvider() {
        return null;
    }

    @Override
    public int getBaseLightLevel(BlockPos pos, int ambientDarkness) {
        return 15;
    }

    @Override
    public int getLightLevel(LightType type, BlockPos pos) {
        return 15;
    }

    @Override
    public List<Entity> getOtherEntities(@Nullable Entity except, Box box, Predicate<? super Entity> predicate) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntitiesByType(TypeFilter<Entity, T> filter, Box box,
                                                        Predicate<? super T> predicate) {
        return List.of();
    }

    @Override
    public List<? extends PlayerEntity> getPlayers() {
        return List.of();
    }

    @Override
    public void playSound(@Nullable Entity source, BlockPos pos, SoundEvent sound, SoundCategory category,
                          float volume, float pitch) {
    }

    @Override
    public void addParticleClient(ParticleEffect parameters, double x, double y, double z,
                                  double velocityX, double velocityY, double velocityZ) {
    }

    @Override
    public void syncWorldEvent(@Nullable Entity source, int eventId, BlockPos pos, int data) {
    }

    @Override
    public void emitGameEvent(RegistryEntry<GameEvent> event, Vec3d emitterPos, GameEvent.Emitter emitter) {
    }

    @Override
    public long getTickOrder() {
        return 0L;
    }

    @Override
    @Nullable
    public WorldProperties getLevelProperties() {
        return null;
    }

    @Override
    public long getLunarTime() {
        return 0L;
    }

    @Override
    @Nullable
    public LocalDifficulty getLocalDifficulty(BlockPos pos) {
        return null;
    }

    @Override
    @Nullable
    public MinecraftServer getServer() {
        return null;
    }

    @Override
    @Nullable
    public ChunkManager getChunkManager() {
        return null;
    }

    @Nullable
    @Override
    public ServerWorld toServerWorld() {
        return null;
    }

    @Override
    public QueryableTickScheduler<Block> getBlockTickScheduler() {
        return EmptyTickSchedulers.getClientTickScheduler();
    }

    @Override
    public QueryableTickScheduler<Fluid> getFluidTickScheduler() {
        return EmptyTickSchedulers.getClientTickScheduler();
    }

    @Override
    public <T> OrderedTick<T> createOrderedTick(BlockPos pos, T type, int delay, TickPriority priority) {
        return new OrderedTick<>(type, pos, 0L, priority, 0L);
    }

    @Override
    public <T> OrderedTick<T> createOrderedTick(BlockPos pos, T type, int delay) {
        return new OrderedTick<>(type, pos, 0L, TickPriority.NORMAL, 0L);
    }

    /** 只认这一个临时区块的坐标；区块外一律当空气，和原版「区块没加载」时的表现一致 */
    private boolean inChunk(BlockPos pos) {
        return (pos.getX() >> 4) == this.pos.x
                && (pos.getZ() >> 4) == this.pos.z
                && this.view.isInHeightLimit(pos.getY());
    }
}
