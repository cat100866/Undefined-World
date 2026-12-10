package cn.blockforge.generated.mod133be628;

import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.network.protocol.game.ClientboundChunksBiomesPacket;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.HolderGetter;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.WorldGenerationContext;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.levelgen.carver.ConfiguredWorldCarver;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.levelgen.RandomState;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 按种子只生成玩家脚下的这一个区块，而且是一个「完整」的区块 */
public final class UndefChunks {
    /** 地形顶面放在玩家脚下多少格 */
    private static final int GAP_BELOW_PLAYER = 3;

    private static final long TICK_BUDGET_NANOS = 6_000_000L;
    /** 每处理这么多个方块就看一眼时间，别让一整层 256 个方块一次把 tick 拖过头 */
    private static final int BLOCKS_PER_TIME_CHECK = 64;
    /** 后台算地形超过这么久就当它卡住了（手机算得慢，给足时间） */
    private static final long COMPUTE_TIMEOUT_NANOS = 75_000_000_000L;
    /** 「地形 + 洞穴」抄好之后，装饰最多再等这么久 */
    private static final long DECORATE_GRACE_NANOS = 12_000_000_000L;

    private static final long STUCK_FEATURE_NANOS = 6_000_000_000L;
    /** 挖洞穴最多花这么久；超了就先不要洞穴，至少让地形先出来（日志里会记一笔） */
    private static final long CARVE_BUDGET_NANOS = 25_000_000_000L;
    /** 前面几步已经在算地形上花掉这么多时间了，就跳过装饰，优先保证地形能出来 */
    private static final long FEATURE_BUDGET_START_NANOS = 60_000_000_000L;
    /** 装饰（树、花草、矿脉）最多花这么久，超了就算停手，地形和已经放好的东西都保留 */
    private static final long DECORATE_BUDGET_NANOS = 30_000_000_000L;
    /** 单个 feature 超过这么久就单独记一条日志，下次日志里能直接看出是谁慢 */
    private static final long SLOW_FEATURE_NANOS = 2_000_000_000L;
    /** 整列抄完之后，最底下一层如果不是基岩，就换成基岩，再往上随机嵌几块 */
    private static final int BEDROCK_RAGGED = 3;
    /** 区块群系补丁要发给周围多少个区块内的玩家（视距内外的都补一下） */
    private static final int BIOME_PACKET_RADIUS = 8;

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();

    /** 算地形用的后台线程池：不用共享的那个（原版区块生成也在用，挤在一起容易互相等） */
    private static final ExecutorService WORKER = Executors.newCachedThreadPool(task -> {
        Thread thread = new Thread(task, "Undef-Terrain");
        thread.setDaemon(true);
        return thread;
    });

    /** 每个玩家最多只有一个正在跑的生成任务 */
    private static final Map<UUID, Job> JOBS = new ConcurrentHashMap<>();

    /** 一批要生成的区块：1×1 就一个，3×3 九个，9×9 八十一个 */
    private static final class Batch {
        /** 还没生成的区块，按「从上到下、从左到右」的顺序取 */
        final ArrayDeque<ChunkPos> todo = new ArrayDeque<>();
        /** 这一批一共几块 */
        final int total;
        /** 已经处理完几块（成功或失败都算） */
        int done;
        /** 这一批一共贴了多少方块（最后报给玩家看） */
        int placedTotal;
        /** 连续成功/失败计数：连着几块都不成，就把剩下的停掉，免得一直干耗 */
        int failures;

        Batch(int total) {
            this.total = total;
        }

        /** 只有一块的时候沿用以前的说法，不用「第 3 / 9 块」这种 */
        boolean single() {
            return this.total <= 1;
        }
    }

    /** 装饰要用的「feature 索引表」，按世界类型 + 指定群系缓存 */
    private static final Map<String, List<FeatureSorter.StepFeatureData>> INDEXED_FEATURES =
            new ConcurrentHashMap<>();
    /** 记下每个区块上一次贴到的高度范围，换种子重新生成时好清干净（只在服务器线程用） */
    static final Map<ResourceKey<Level>, Map<Long, int[]>> LAST_PLACED = new HashMap<>();
    /** 每个世界最近一次生成地形用的种子 */
    static final Map<ResourceKey<Level>, Long> LAST_SEED = new HashMap<>();

    private static int WARM_UP_TICKS = -1;

    private UndefChunks() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(UndefChunks::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> WARM_UP_TICKS = 200);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            JOBS.clear();
            LAST_PLACED.clear();
            LAST_SEED.clear();
            INDEXED_FEATURES.clear();
            WARM_UP_TICKS = -1;
        });
    }

    /** 进游戏时先在后台把装饰要用的那张表建好 */
    private static void warmUp(MinecraftServer server) {
        WORKER.execute(() -> {
            try {
                ServerLevel overworld = server.overworld();
                Setup setup = buildSetup(overworld, UndefTerrainOptions.WorldKind.OVERWORLD,
                        null, null, overworld.getSeed());
                if (setup.generator() instanceof NoiseBasedChunkGenerator generator) {
                    indexedFeatures(indexKey(setup), generator);
                }
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("预热装饰用的索引表没成功（不影响按 L 生成，只是这次会慢一点）：{}",
                        t.toString());
            }
        });
    }

    private enum Phase {
        /** 后台正在算地形 */
        COMPUTING,
        /** 算完了，等服务器线程接手 */
        READY,
        /** 清掉上一版地形 */
        CLEARING,
        /** 贴新地形 */
        PLACING,
        /** 补群系、装饰、收尾 */
        DECORATING,
        /** 失败或取消 */
        DEAD
    }

    private record Column(int startY, BlockState[] states) {
        int endY() {
            return startY + states.length - 1;
        }
    }

    /** 后台算地形需要的、但只能在服务器线程拿的东西（拿好之后就不再碰世界了） */
    record Setup(UndefTerrainOptions.WorldKind kind, ChunkGenerator generator, RandomState noiseConfig,
                         BiomeSource biomeSource, Registry<Biome> biomeRegistry, LevelHeightAccessor view,
                         RegistryAccess registries, int seaLevel,
                         String forcedBiome, Holder<Biome> forcedEntry, DimensionType dimensionType,
                         FeatureFlagSet enabledFeatures) {
    }

    private record Terrain(Column[] columns, String centerBiome, int groundTop, boolean decorated) {
    }

    /** 取一根柱子上某个方块的方块状态：真实区块直接从临时区块读，退路按列采样 */
    private interface ColumnSource {
        BlockState get(int x, int y, int z);
    }

    /** 每列一个取方块的口子（真实区块所有列共用一个临时区块） */
    private interface ColumnSourceFactory {
        ColumnSource create(int localX, int localZ);
    }

    /** 「已经超时、不用再算了」 */
    private static final class Cancelled extends RuntimeException {
        Cancelled() {
            super(null, null, false, false);
        }
    }

    /** 这次生成是谁发起的：玩家（按 L 或敲命令）、命令方块、控制台 */
    private record Origin(UUID key, ServerLevel world, CommandSourceStack source, boolean playerJob,
                          int originX, int originZ, int wantedTop) {
        /** 发一条消息：玩家走聊天/动作栏，命令方块和控制台走命令反馈 */
        void send(ServerPlayer player, Component text, boolean actionBar) {
            if (this.playerJob && player != null) {
                player.sendSystemMessage(text, actionBar);
            } else if (this.source != null) {
                this.source.sendSuccess(() -> text, false);
            }
        }
    }

    private static final class Job {
        /** 谁发起的这次生成（世界、命令源、是否玩家任务、起始坐标） */
        final Origin origin;
        /** 任务号：玩家任务用玩家 UUID，命令方块任务用坐标算出来的固定 UUID */
        final UUID key;
        final ServerLevel world;
        final ChunkPos pos;
        final long seed;
        final String seedText;
        final int wantedTop;
        final UndefTerrainOptions.WorldKind kind;
        final Setup setup;
        /** 属于哪一批（1×1 也有一个，总数是 1） */
        final Batch batch;

        final boolean vanillaCoords;
        /** 是不是「算太久之后的应急地形」：跳过原版整套流程，直接用采样地形，保证有东西出来 */
        final boolean fallback;
        final long startNanos = System.nanoTime();

        // 后台线程写、服务器线程读
        volatile Phase phase = Phase.COMPUTING;
        /** 现在卡在哪一步（超时的时候写进日志，好知道是地形慢还是洞穴慢） */
        volatile String stage = "准备";
        /** 装饰阶段正在跑的 feature，超时的时候写进日志。 */
        volatile PlacedFeature currentFeature;

        volatile long featureStartedAt;
        /** 当前这个 feature 卡住的堆栈已经记过日志了没有 */
        volatile boolean slowFeatureLogged;
        /** 干活的那个后台线程：卡住的时候由服务器线程把它的堆栈抄进日志 */
        volatile Thread workerThread;
        /** 装饰之前先抄好的「地形 + 洞穴」那一版 */
        volatile Column[] baseColumns;
        volatile String baseBiome = "";
        volatile int baseTop;
        volatile int baseBottom;
        volatile int baseGroundTop;
        /** 上面这一版是什么时候准备好的（0 表示还没准备） */
        volatile long baseReadyAt;
        /** 已经改用「地形 + 洞穴」那一版了没有（只在服务器线程读写） */
        boolean baseUsed;
        /** 超时后由服务器线程置位，后台每一步都看一眼，看到就收手 */
        volatile boolean cancelled;
        volatile String failure;
        volatile Column[] columns;
        /** 慢的时候提醒过玩家一次了没有 */
        boolean hinted;
        volatile String centerBiome = "";
        volatile int sourceTop;
        volatile int sourceBottom;
        volatile int groundTop;
        volatile boolean decorated;
        /** 精简版：不跑装饰，植被、矿物、湖泊都不生成 */
        final boolean lite;

        // 以下只在服务器线程用
        int offset;
        int clearBottom;
        int clearTop;
        int clearY;
        int yCursor;
        int placed;

        Job(Origin origin, ChunkPos pos, long seed, String seedText,
            UndefTerrainOptions.WorldKind kind, Setup setup, Batch batch, boolean vanillaCoords,
            boolean fallback, boolean lite) {
            this.origin = origin;
            this.key = origin.key();
            this.world = origin.world();
            this.pos = pos;
            this.seed = seed;
            this.seedText = seedText;
            this.wantedTop = origin.wantedTop();
            this.kind = kind;
            this.setup = setup;
            this.batch = batch;
            this.vanillaCoords = vanillaCoords;
            this.fallback = fallback;
            this.lite = lite;
        }
    }

    /** 玩家按 L 走的那条路：默认世界类型 + 自动群系 */
    public static int generate(ServerPlayer player, String seedText) {
        return generate(player, seedText, UndefTerrainOptions.WorldKind.OVERWORLD.id(),
                UndefTerrainOptions.AUTO_BIOME);
    }

    /** 不带范围和坐标的调用：一块，原版坐标 */
    public static int generate(ServerPlayer player, String seedText, String worldId, String biomeId) {
        return generate(player, seedText, worldId, biomeId, "1", "vanilla",
                UndefTerrainOptions.Detail.FULL.id());
    }

    /** 玩家按 L 弹窗确认后走这条：范围和坐标也一起带过来 */
    public static int generate(ServerPlayer player, String seedText, String worldId, String biomeId,
                               String rangeId, String coordId, String detailId) {
        return generate(player.createCommandSourceStack(), seedText, worldId, biomeId, rangeId, coordId, detailId);
    }

    /** 命令用的入口（不带范围和坐标）：一块，原版坐标 */
    public static int generate(CommandSourceStack source, String seedText, String worldId, String biomeId) {
        return generate(source, seedText, worldId, biomeId, "1", "vanilla", UndefTerrainOptions.Detail.FULL.id());
    }

    /** 命令用的入口（带世界类型和群系，不带范围）：一块，原版坐标 */
    public static int generate(CommandSourceStack source, String seedText, String worldId, String biomeId,
                               String detailId) {
        return generate(source, seedText, worldId, biomeId, "1", "vanilla", detailId);
    }

    /** 生成范围 1 / 3 / 9 换算成「从中心往外扩几个区块」 */
    private static int radiusOf(String rangeId) {
        if ("3".equals(rangeId)) {
            return 1;
        }
        if ("9".equals(rangeId)) {
            return 4;
        }
        return 0;
    }

    /** 命令方块/控制台的固定任务号：同一个位置在上一块没铺完之前只排一次队 */
    private static UUID commandJobKey(ServerLevel world, CommandSourceStack source) {
        BlockPos pos = sourcePos(source, world);
        String name = world.dimension().identifier() + "@"
                + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }

    /** 命令源所在的位置 */
    static BlockPos sourcePos(CommandSourceStack source, ServerLevel world) {
        try {
            return BlockPos.containing(source.getPosition());
        } catch (Throwable ignored) {
            return world.getRespawnData().pos();
        }
    }

    /** 开干之前回一句话（命令方块也要能在它的输出里看到） */
    private static void reply(CommandSourceStack source, ServerPlayer player, Component text) {
        if (player != null) {
            player.sendSystemMessage(text);
        } else {
            source.sendSuccess(() -> text, false);
        }
    }

    /** 玩家按 L 输入种子（或管理员用命令、命令方块）时调用，一定跑在服务器线程上 */
    public static int generate(CommandSourceStack source, String seedText, String worldId, String biomeId,
                               String rangeId, String coordId) {
        return generate(source, seedText, worldId, biomeId, rangeId, coordId,
                UndefTerrainOptions.Detail.FULL.id());
    }

    /** 完整入口：多一个「生成内容」（完整版 / 精简版） */
    public static int generate(CommandSourceStack source, String seedText, String worldId, String biomeId,
                               String rangeId, String coordId, String detailId) {
        ServerLevel world = source.getLevel();
        ServerPlayer player = source.getPlayer();
        // 下界和末地不提供这个功能。
        if (world.dimension() == Level.NETHER || world.dimension() == Level.END) {
            reply(source, player, Component.translatable("message.mod_133be628.chunk_disabled"));
            return 0;
        }
        if (!UndefRules.isUndefinedWorld(world) && !UndefSettings.unlocked()) {
            reply(source, player, Component.translatable("message.mod_133be628.locked"));
            return 0;
        }

        // 不能再用 isSingleplayer() 糊弄
        if (!UndefAccess.isAdmin(source)) {
            reply(source, player, Component.translatable("message.mod_133be628.not_admin"));
            return 0;
        }

        UUID id = player != null ? player.getUUID() : commandJobKey(world, source);
        if (JOBS.containsKey(id)) {
            reply(source, player, Component.translatable("message.mod_133be628.chunk_busy"));
            return 0;
        }

        UndefTerrainOptions.WorldKind kind = UndefTerrainOptions.WorldKind.byId(worldId);
        if (kind == null) {
            kind = UndefTerrainOptions.WorldKind.OVERWORLD;
        }

        // 种子：留空就用存档的真实种子，这样生成出来和真实世界对得上。
        // 「无定义（虚空）」只用一层基岩，种子和群系都用不上，直接忽略。
        String typed = kind == UndefTerrainOptions.WorldKind.UNDEFINED ? ""
                : (seedText == null ? "" : seedText.trim());
        long seed;
        String shownSeed;
        if (typed.isEmpty()) {
            seed = world.getSeed();
            shownSeed = Long.toString(seed);
        } else {
            seed = parseSeed(typed);
            shownSeed = typed;
        }

        RegistryAccess registries = world.registryAccess();
        Registry<Biome> biomeRegistry = registries.lookupOrThrow(Registries.BIOME);
        Holder<Biome> forced = null;
        String forcedName = null;
        if (kind != UndefTerrainOptions.WorldKind.UNDEFINED && biomeId != null && !biomeId.isBlank()) {
            Identifier biomeKey = Identifier.tryParse(biomeId.trim());
            if (biomeKey != null) {
                forced = biomeRegistry.get(biomeKey).orElse(null);
                forcedName = forced == null ? null : biomeKey.getPath();
            }
            if (forced == null) {
                reply(source, player, Component.translatable("message.mod_133be628.biome_unknown", biomeId));
                return 0;
            }
        }

        Setup setup;
        try {
            setup = buildSetup(world, kind, forced, forcedName, seed);
        } catch (Throwable t) {
            UndefMod.LOGGER.error("准备地形生成器失败（世界类型 {}，种子 {}）", kind.id(), shownSeed, t);
            reply(source, player, Component.translatable("message.mod_133be628.chunk_failed"));
            return 0;
        }

        BlockPos originPos = player != null ? player.blockPosition() : sourcePos(source, world);
        ChunkPos center = ChunkPos.containing(originPos);
        int radius = radiusOf(rangeId);
        // 一块一块来：先把要生成的区块排好队，之后每铺完一块才取下一块。
        Batch batch = new Batch((radius * 2 + 1) * (radius * 2 + 1));
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                batch.todo.add(new ChunkPos(center.x() + dx, center.z() + dz));
            }
        }
        // 中心那一块排第一个：先把脚下铺好，再往外扩。
        batch.todo.remove(center);
        batch.todo.addFirst(center);
        ChunkPos pos = batch.todo.poll();
        int wantedTop = Mth.clamp(originPos.getY() - GAP_BELOW_PLAYER,
                world.getMinY() + 48, world.getMaxY() - 48);
        boolean vanillaCoords = !"relative".equals(coordId);
        Origin jobOrigin = new Origin(id, world, player == null ? source : null, player != null,
                originPos.getX(), originPos.getZ(), wantedTop);
        UndefTerrainOptions.Detail detail = UndefTerrainOptions.Detail.byId(detailId);
        Job job = new Job(jobOrigin, pos, seed, shownSeed, kind, setup, batch, vanillaCoords, false,
                detail.skipsDecoration());
        JOBS.put(id, job);
        if (batch.single()) {
            jobOrigin.send(player, Component.translatable("message.mod_133be628.chunk_started", shownSeed,
                    Component.translatable(kind.translationKey())), false);
        } else {
            jobOrigin.send(player, Component.translatable("message.mod_133be628.batch_started",
                    batch.total, Component.translatable(kind.translationKey()),
                    Component.translatable(vanillaCoords
                            ? "screen.mod_133be628.coord_vanilla"
                            : "screen.mod_133be628.coord_relative")), false);
        }

        WORKER.execute(() -> runJob(job));
        return 1;
    }

    /** 种子可以写数字，也可以写任意文字 */
    public static long parseSeed(String text) {
        String trimmed = text == null ? "" : text.trim();
        OptionalLong parsed = WorldOptions.parseSeed(trimmed);
        return parsed.isPresent() ? parsed.getAsLong() : trimmed.hashCode();
    }

    static Setup buildSetup(ServerLevel world, UndefTerrainOptions.WorldKind kind,
                                    Holder<Biome> forced, String forcedName, long seed) {
        RegistryAccess registries = world.registryAccess();
        LevelStem base = WorldPresets.getNormalOverworld(registries);
        DimensionType baseType = base.type().value();

        LevelHeightAccessor view = LevelHeightAccessor.create(baseType.minY(), baseType.height());
        Registry<Biome> biomeRegistry = registries.lookupOrThrow(Registries.BIOME);

        if (!kind.noiseTerrain()) {
            RandomState simpleConfig = RandomState.create(registries, NoiseGeneratorSettings.OVERWORLD, seed);
            return new Setup(kind, null, simpleConfig, null, biomeRegistry, view, registries, 63,
                    forcedName, forced, baseType, world.enabledFeatures());
        }

        ResourceKey<NoiseGeneratorSettings> settingsKey = switch (kind) {
            case AMPLIFIED -> NoiseGeneratorSettings.AMPLIFIED;
            case FLOATING -> NoiseGeneratorSettings.FLOATING_ISLANDS;
            case CAVES -> NoiseGeneratorSettings.CAVES;
            default -> NoiseGeneratorSettings.OVERWORLD;
        };
        Holder<NoiseGeneratorSettings> settings = registries.lookupOrThrow(Registries.NOISE_SETTINGS)
                .get(settingsKey).orElseThrow(() -> new IllegalStateException("缺少噪声设置 " + settingsKey.identifier()));
        BiomeSource source = forced != null
                ? new FixedBiomeSource(forced)
                : base.generator().getBiomeSource();
        NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(source, settings);
        RandomState noiseConfig = RandomState.create(registries, settingsKey, seed);
        return new Setup(kind, generator, noiseConfig, source, biomeRegistry, view, registries,
                generator.getSeaLevel(), forcedName, forced, baseType, world.enabledFeatures());
    }

    private static void runJob(Job job) {
        long started = System.nanoTime();
        // 记下自己在哪个线程上：真卡住的时候，服务器线程要把这个线程的堆栈抄进日志。
        job.workerThread = Thread.currentThread();
        try {
            Terrain terrain = compute(job);
            checkCancelled(job);
            if (terrain.columns() == null) {
                job.failure = "empty";
                job.phase = Phase.DEAD;
                return;
            }
            int top = Integer.MIN_VALUE;
            int bottom = Integer.MAX_VALUE;
            for (Column column : terrain.columns()) {
                if (column.states().length == 0) {
                    continue;
                }
                top = Math.max(top, column.endY());
                bottom = Math.min(bottom, column.startY());
            }
            if (top == Integer.MIN_VALUE) {
                job.failure = "empty";
                job.phase = Phase.DEAD;
                return;
            }
            job.columns = terrain.columns();
            job.centerBiome = terrain.centerBiome();
            job.sourceTop = top;
            job.sourceBottom = bottom;
            job.groundTop = terrain.groundTop();
            job.decorated = terrain.decorated();
            job.stage = "算完了，等服务器接手";
            job.phase = Phase.READY;
            UndefMod.LOGGER.info("地形算好了（种子 {}，区块 {}，总共 {} ms）",
                    job.seedText, job.pos, (System.nanoTime() - started) / 1_000_000L);
        } catch (Cancelled ignored) {
            // 已经超时放弃了，后台线程到这里就收手，不再占 CPU。
            UndefMod.LOGGER.info("算地形已取消（种子 {}，区块 {}，停在「{}」）",
                    job.seedText, job.pos, job.stage);
        } catch (Throwable t) {
            UndefMod.LOGGER.error("按种子算地形失败（种子 {}，区块 {}，停在「{}」）",
                    job.seedText, job.pos, job.stage, t);
            job.failure = "error";
            job.phase = Phase.DEAD;
        }
    }

    /** 每一步之间都问一句「还要不要继续算」 */
    private static void checkCancelled(Job job) {
        if (job.cancelled) {
            throw new Cancelled();
        }
    }

    private static Terrain compute(Job job) {
        Setup setup = job.setup;
        if (job.fallback) {
            job.stage = "应急地形";
            return switch (setup.kind()) {
                case UNDEFINED -> voidTerrain(job.world.getMinY());
                case FLAT -> flatTerrain(setup);
                default -> sampledTerrain(job, setup);
            };
        }
        return switch (setup.kind()) {
            case UNDEFINED -> voidTerrain(job.world.getMinY());
            case FLAT -> flatTerrain(setup);
            default -> {
                try {
                    yield realTerrain(job, setup);
                } catch (Cancelled cancelled) {
                    throw cancelled;
                } catch (Throwable t) {
                    UndefMod.LOGGER.warn("原版区块流程没成功，改用采样地形（种子 {}，区块 {}，卡在「{}」）：{}",
                            job.seedText, job.pos, job.stage, t.toString());
                    yield sampledTerrain(job, setup);
                }
            }
        };
    }

    /** 等原版 worker 线程池把一步算完 */
    private static <T> T await(String what, java.util.concurrent.CompletableFuture<T> future) {
        try {
            return future.get(30L, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException(what + "等太久了");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new Cancelled();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(what + "失败", e.getCause());
        }
    }

    private static Terrain realTerrain(Job job, Setup setup) {
        LevelHeightAccessor view = setup.view();
        ChunkPos pos = job.pos;
        Blender blender = Blender.empty();
        PalettedContainerFactory palettes = PalettedContainerFactory.create(setup.registries());
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, view, palettes, null);

        // 后台线程一旦去问它，就会回头等主线程，上一版两次卡满两分钟就是这么来的。
        // 反正这里也不生成村庄之类的结构，结构查询返回空就行。
        UndefFeatureWorld shadow = new UndefFeatureWorld(chunk, palettes, job.seed, setup.registries(),
                setup.dimensionType(), setup.biomeSource(), setup.noiseConfig().sampler(),
                setup.seaLevel(), setup.enabledFeatures(), new int[256]);
        StructureManager structures = new StructureManager(shadow,
                new WorldOptions(job.seed, false, false), null);
        long t0 = System.nanoTime();

        job.stage = "定群系";
        await("定群系", setup.generator().createBiomes(setup.noiseConfig(), blender, structures, chunk));
        checkCancelled(job);
        long t1 = System.nanoTime();

        job.stage = "填地形";
        await("填地形", setup.generator().fillFromNoise(blender, setup.noiseConfig(), structures, chunk));
        checkCancelled(job);
        long t2 = System.nanoTime();

        BiomeManager biomeAccess = new BiomeManager((x, y, z) -> biomeAt(chunk, setup, x, y, z), job.seed);

        // 和原版一样先铺地表再挖洞穴。反过来的话洞穴壁上会糊上草和泥土。
        job.stage = "铺地表";
        if (setup.generator() instanceof NoiseBasedChunkGenerator noiseGenerator) {
            noiseGenerator.buildSurface(chunk, new WorldGenerationContext(setup.generator(), view),
                    setup.noiseConfig(), structures, biomeAccess, setup.biomeRegistry(), blender);
        }
        checkCancelled(job);
        long t3 = System.nanoTime();

        // 挖洞穴、峡谷：原版地形里那些地下空腔就是这么来的。
        job.stage = "挖洞穴";
        carveCaves(job, setup, chunk, biomeAccess);
        checkCancelled(job);
        long t4 = System.nanoTime();

        // 装饰阶段也用它来回答原版「这里最高点在哪」，省得再问一遍空的高度图。
        int[] tops = columnTops(chunk, view);
        int groundTop = view.getMinY();
        for (int top : tops) {
            groundTop = Math.max(groundTop, top);
        }

        // 装饰之前先把「地形 + 洞穴」这一版抄下来发布出去。
        // 万一下面装饰卡住了，服务器线程可以先用这一版把地铺出来（山、海、洞穴都是真的），
        // 而不用整块降级成应急地形。
        job.stage = "抄地形";
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        Terrain plain = extractColumns((localX, localZ) -> (x, y, z) -> {
            cursor.set(x, y, z);
            return chunk.getBlockState(cursor);
        }, job, setup);
        publishBase(job, plain, groundTop);

        // 再跑原版装饰，高度按这块地形本来算，矿脉就在平时挖到的那些深度上。
        job.stage = "装饰（树、花草、矿脉）";
        boolean decorated = false;

        if (job.lite) {
            job.stage = "精简版（跳过装饰）";
        } else if (System.nanoTime() - job.startNanos < FEATURE_BUDGET_START_NANOS
                && setup.generator() instanceof NoiseBasedChunkGenerator noiseGenerator) {
            shadow.setColumnTops(tops);
            decorated = decorateVanilla(job, chunk, shadow, noiseGenerator, setup);
            checkCancelled(job);
        } else if (setup.generator() instanceof NoiseBasedChunkGenerator) {
            UndefMod.LOGGER.warn("前面几步太慢，这次先跳过树和矿脉的装饰（种子 {}，区块 {}）",
                    job.seedText, job.pos);
        }
        long t5 = System.nanoTime();

        job.stage = "抄方块";
        Terrain terrain = plain;
        if (decorated) {
            terrain = extractColumns((localX, localZ) -> (x, y, z) -> {
                cursor.set(x, y, z);
                return chunk.getBlockState(cursor);
            }, job, setup);
        }
        long t6 = System.nanoTime();
        UndefMod.LOGGER.info("算地形各步耗时（种子 {}，区块 {}）：群系 {} ms、地形 {} ms、地表 {} ms、"
                        + "洞穴 {} ms、装饰 {} ms、抄方块 {} ms", job.seedText, pos,
                (t1 - t0) / 1_000_000L, (t2 - t1) / 1_000_000L, (t3 - t2) / 1_000_000L,
                (t4 - t3) / 1_000_000L, (t5 - t4) / 1_000_000L, (t6 - t5) / 1_000_000L);
        return new Terrain(terrain.columns(), terrain.centerBiome(), groundTop, decorated);
    }

    /** 把「地形 + 洞穴」这一版挂到任务上，并记下时间 */
    private static void publishBase(Job job, Terrain plain, int groundTop) {
        if (plain.columns() == null) {
            return;
        }
        int top = Integer.MIN_VALUE;
        int bottom = Integer.MAX_VALUE;
        for (Column column : plain.columns()) {
            if (column.states().length == 0) {
                continue;
            }
            top = Math.max(top, column.endY());
            bottom = Math.min(bottom, column.startY());
        }
        if (top == Integer.MIN_VALUE) {
            return;
        }
        job.baseTop = top;
        job.baseBottom = bottom;
        job.baseGroundTop = groundTop;
        job.baseBiome = plain.centerBiome();
        job.baseColumns = plain.columns();
        // 时间戳最后写：服务器线程看到它，就说明上面那些都写好了。
        job.baseReadyAt = System.nanoTime();
        UndefMod.LOGGER.info("地形和洞穴先备好了（种子 {}，区块 {}），接着补树和矿脉",
                job.seedText, job.pos);
    }

    /** 取某处方块的群系 */
    private static Holder<Biome> biomeAt(ProtoChunk chunk, Setup setup, int x, int y, int z) {
        if ((x >> 4) == chunk.getPos().x() && (z >> 4) == chunk.getPos().z()
                && y >= chunk.getMinY() && y < chunk.getMinY() + chunk.getHeight()) {
            try {
                return chunk.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
                        QuartPos.fromBlock(z));
            } catch (Throwable ignored) {
                // 这个高度上区块里没有群系数据，落到下面重新采样。
            }
        }
        if (setup.noiseConfig() == null || setup.biomeSource() == null) {
            return setup.forcedEntry();
        }
        return setup.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y),
                QuartPos.fromBlock(z), setup.noiseConfig().sampler());
    }

    /** 每列最高的非空气方块在哪一层（树还没长，量的是地表） */
    private static int[] columnTops(ProtoChunk chunk, LevelHeightAccessor view) {
        ChunkPos pos = chunk.getPos();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int[] tops = new int[256];
        int top = view.getMaxY();
        int bottom = view.getMinY();
        for (int lz = 0; lz < 16; lz++) {
            for (int lx = 0; lx < 16; lx++) {
                int highest = bottom;
                for (int y = top; y > bottom; y--) {
                    cursor.set(pos.getMinBlockX() + lx, y, pos.getMinBlockZ() + lz);
                    if (!chunk.getBlockState(cursor).isAir()) {
                        highest = y;
                        break;
                    }
                }
                tops[lz * 16 + lx] = highest;
            }
        }
        return tops;
    }

    /** 原版「挖洞穴」这一步 */
    private static void carveCaves(Job job, Setup setup, ProtoChunk chunk, BiomeManager biomeAccess) {
        if (SharedConstants.DEBUG_DISABLE_CARVERS) {
            return;
        }
        if (!(setup.generator() instanceof NoiseBasedChunkGenerator generator) || setup.biomeSource() == null) {
            return;
        }
        try {
            RandomState noiseConfig = setup.noiseConfig();
            Climate.Sampler sampler = noiseConfig.sampler();
            ChunkPos chunkPos = chunk.getPos();

            NoiseChunk noiseSampler = chunk.getOrCreateNoiseChunk(c -> {
                throw new IllegalStateException("噪声采样器没有缓存");
            });
            Aquifer aquifer = noiseSampler.aquifer();
            CarvingContext context = new CarvingContext(generator, setup.registries(), setup.view(), noiseSampler,
                    noiseConfig, generator.generatorSettings().value().surfaceRule());
            CarvingMask mask = chunk.getOrCreateCarvingMask();
            WorldgenRandom chunkRandom = new WorldgenRandom(new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
            long carveStart = System.nanoTime();

            for (int dx = -8; dx <= 8; dx++) {
                checkCancelled(job);
                if (System.nanoTime() - carveStart > CARVE_BUDGET_NANOS) {
                    UndefMod.LOGGER.warn("挖洞穴花的时间太长，这次先不做洞穴了（种子 {}，区块 {}）",
                            job.seedText, job.pos);
                    return;
                }
                for (int dz = -8; dz <= 8; dz++) {
                    ChunkPos source = new ChunkPos(chunkPos.x() + dx, chunkPos.z() + dz);
                    Holder<Biome> biome = setup.biomeSource().getNoiseBiome(
                            QuartPos.fromBlock(source.getMinBlockX()), 0,
                            QuartPos.fromBlock(source.getMinBlockZ()), sampler);
                    BiomeGenerationSettings generationSettings = generator.getBiomeGenerationSettings(biome);
                    int step = 0;
                    for (Holder<ConfiguredWorldCarver<?>> entry : generationSettings.getCarvers()) {
                        ConfiguredWorldCarver<?> carver = entry.value();
                        chunkRandom.setLargeFeatureSeed(job.seed + step, source.x(), source.z());
                        if (carver.isStartChunk(chunkRandom)) {
                            carver.carve(context, chunk, pos -> biomeAccess.getBiome(pos), chunkRandom,
                                    aquifer, source, mask);
                        }
                        step++;
                    }
                }
            }
        } catch (Cancelled cancelled) {
            throw cancelled;
        } catch (Throwable t) {
            // 挖洞失败不影响地形本身，只是这一次没有洞穴；记一条日志继续走。
            UndefMod.LOGGER.warn("原版洞穴生成没成功，这次地形里不会有洞穴（种子 {}，区块 {}）：{}",
                    job.seedText, job.pos, t.toString());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static boolean decorateVanilla(Job job, ProtoChunk chunk, UndefFeatureWorld shadow,
                                           NoiseBasedChunkGenerator generator, Setup setup) {
        List<FeatureSorter.StepFeatureData> indexed;
        job.stage = "装饰（准备）";
        try {
            indexed = indexedFeatures(indexKey(setup), generator);
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("装饰用的 feature 索引表没建起来，这次不长树和矿脉（种子 {}，区块 {}）：{}",
                    job.seedText, job.pos, t.toString());
            return false;
        }

        ChunkPos chunkPos = chunk.getPos();
        BlockPos origin = SectionPos.of(chunkPos, SectionPos.blockToSectionCoord(chunk.getMinY())).origin();
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        long populationSeed = random.setDecorationSeed(job.seed, origin.getX(), origin.getZ());

        // 假世界里只有自己这一块，结果一样。
        Set<Holder<Biome>> biomes = new LinkedHashSet<>();
        for (LevelChunkSection section : chunk.getSections()) {
            if (section == null) {
                continue;
            }
            section.getBiomes().getAll(value -> biomes.add((Holder<Biome>) value));
        }
        biomes.retainAll(generator.getBiomeSource().possibleBiomes());
        if (biomes.isEmpty()) {
            // 极少见：临时区块里还没写进群系数据。
            try {
                biomes.add(chunk.getNoiseBiome(
                        QuartPos.fromBlock(chunkPos.getMinBlockX() + 8),
                        QuartPos.fromBlock(generator.getSeaLevel()),
                        QuartPos.fromBlock(chunkPos.getMinBlockZ() + 8)));
                biomes.retainAll(generator.getBiomeSource().possibleBiomes());
            } catch (Throwable ignored) {
                // 补不上就算了，装饰这一步就当没有群系可长。
            }
        }

        long started = System.nanoTime();
        long budgetEnd = Math.min(started + DECORATE_BUDGET_NANOS,
                job.startNanos + COMPUTE_TIMEOUT_NANOS - 5_000_000_000L);
        int steps = Math.max(GenerationStep.Decoration.values().length, indexed.size());
        int done = 0;
        int skipped = 0;
        int failed = 0;
        boolean outOfTime = false;

        for (int step = 0; step < steps && !outOfTime; step++) {
            if (step >= indexed.size()) {
                continue;
            }
            FeatureSorter.StepFeatureData stepFeatures = indexed.get(step);
            IntSet wanted = new IntArraySet();
            for (Holder<Biome> biome : biomes) {
                List<HolderSet<PlacedFeature>> stepList =
                        generator.getBiomeGenerationSettings(biome).features();
                if (step >= stepList.size()) {
                    continue;
                }
                for (Holder<PlacedFeature> placed : stepList.get(step)) {
                    int mapped = stepFeatures.indexMapping().applyAsInt(placed.value());
                    // 索引表里没有这个 feature 就跳过：正常情况下不会发生，防一手别越界。
                    if (mapped >= 0 && mapped < stepFeatures.features().size()) {
                        wanted.add(mapped);
                    }
                }
            }
            int[] indices = wanted.toIntArray();
            Arrays.sort(indices);
            job.stage = "装饰 " + (step + 1) + "/" + steps;

            for (int index : indices) {
                if (job.cancelled) {
                    throw new Cancelled();
                }
                if (outOfTime || System.nanoTime() > budgetEnd) {
                    outOfTime = true;
                    skipped++;
                    continue;
                }
                PlacedFeature placedFeature = (PlacedFeature) stepFeatures.features().get(index);

                // feature 的随机种子由「全局编号 + step」决定，和原版一致，
                // 少做几个前面的也不会让后面的树长歪。
                random.setFeatureSeed(populationSeed, index, step);
                long featureStart = System.nanoTime();
                job.currentFeature = placedFeature;
                job.featureStartedAt = featureStart;
                job.slowFeatureLogged = false;
                try {
                    // 必须是 placeWithBiomeCheck，不是 place。

                    placedFeature.placeWithBiomeCheck(shadow, generator, random, origin);
                } catch (Throwable t) {
                    failed++;
                    UndefMod.LOGGER.warn("装饰「{}」没成功，跳过它（种子 {}，区块 {}）：{}",
                            shortName(placedFeature), job.seedText, job.pos, t.toString());
                } finally {
                    job.currentFeature = null;
                }
                long spentInFeature = System.nanoTime() - featureStart;
                done++;
                if (spentInFeature > SLOW_FEATURE_NANOS) {
                    UndefMod.LOGGER.warn("装饰「{}」这一个就花了 {} ms（种子 {}，区块 {}）",
                            shortName(placedFeature), spentInFeature / 1_000_000L, job.seedText, job.pos);
                }
            }
        }

        long spent = (System.nanoTime() - started) / 1_000_000L;
        if (outOfTime) {
            UndefMod.LOGGER.warn("装饰超时收工：放了 {} 个、跳过 {} 个、失败 {} 个，花了 {} ms"
                            + "（种子 {}，区块 {}）——地形、洞穴和矿脉都在，只是树和花草少一点",
                    done, skipped, failed, spent, job.seedText, job.pos);
        } else {
            UndefMod.LOGGER.info("装饰完成：{} 个 feature，失败 {} 个，花了 {} ms（种子 {}，区块 {}）",
                    done, failed, spent, job.seedText, job.pos);
        }
        return true;
    }

    /** 装饰索引表的键 */
    /** 这个世界最近一次生成地形用的种子；没生成过就退回存档种子 */
    static long lastSeed(ServerLevel world) {
        Long seed = LAST_SEED.get(world.dimension());
        return seed != null ? seed : world.getSeed();
    }

    static String indexKey(Setup setup) {
        return setup.forcedBiome() == null ? "auto" : setup.forcedBiome();
    }

    /** 建（或直接拿缓存里的）feature 索引表 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static List<FeatureSorter.StepFeatureData> indexedFeatures(String key,
                                                                     NoiseBasedChunkGenerator generator) {
        List<FeatureSorter.StepFeatureData> cached = INDEXED_FEATURES.get(key);
        if (cached != null) {
            return cached;
        }
        long started = System.nanoTime();
        List<FeatureSorter.StepFeatureData> built = FeatureSorter.buildFeaturesPerStep(
                List.copyOf(generator.getBiomeSource().possibleBiomes()),
                biome -> generator.getBiomeGenerationSettings((Holder<Biome>) biome).features(),
                true);
        INDEXED_FEATURES.put(key, built);
        UndefMod.LOGGER.info("建好了装饰用的 feature 索引表（{} 个 step，{} ms）",
                built.size(), (System.nanoTime() - started) / 1_000_000L);
        return built;
    }

    private static String shortName(PlacedFeature feature) {
        String text = String.valueOf(feature);
        return text.length() <= 120 ? text : text.substring(0, 120) + "…";
    }

    /** 把后台地形线程现在的调用堆栈抄进日志 */
    private static void logWorkerStack(Job job) {
        Thread thread = job.workerThread;
        if (thread == null) {
            return;
        }
        StackTraceElement[] stack = thread.getStackTrace();
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(stack.length, 25);
        for (int i = 0; i < limit; i++) {
            sb.append("\n      at ").append(stack[i]);
        }
        UndefMod.LOGGER.warn("后台地形线程现在停在这里（种子 {}，区块 {}，阶段「{}」）：{}",
                job.seedText, job.pos, job.stage, sb);
    }

    /** 退路：不跑原版流程，直接问原版生成器「这一列长什么样」 */
    private static Terrain sampledTerrain(Job job, Setup setup) {
        LevelHeightAccessor view = setup.view();
        ChunkPos pos = job.pos;
        Climate.Sampler sampler = setup.noiseConfig().sampler();
        BiomeSource biomeSource = setup.generator() == null ? null : setup.generator().getBiomeSource();
        NoiseColumn[] samples = new NoiseColumn[256];
        for (int lz = 0; lz < 16; lz++) {
            checkCancelled(job);
            for (int lx = 0; lx < 16; lx++) {
                samples[lz * 16 + lx] = setup.generator().getBaseColumn(pos.getMinBlockX() + lx,
                        pos.getMinBlockZ() + lz, view, setup.noiseConfig());
            }
        }
        Terrain terrain = extractColumns((localX, localZ) -> {
            NoiseColumn sample = samples[localZ * 16 + localX];
            return (x, y, z) -> sample.getBlock(y);
        }, job, setup);

        // 采样出来的是「原版方块」，地表还没铺；按生物群系补上草地/沙子/雪。
        Column[] columns = terrain.columns();
        for (int i = 0; i < columns.length; i++) {
            Column column = columns[i];
            if (column.states().length == 0) {
                continue;
            }
            int lx = i & 15;
            int lz = i >> 4;
            String biome = biomeIdAt(biomeSource, sampler, pos.getMinBlockX() + lx,
                    column.endY(), pos.getMinBlockZ() + lz, view);
            columns[i] = applySurface(column, biome);
        }
        return new Terrain(columns, terrain.centerBiome(), terrain.groundTop(), false);
    }

    /** 把临时区块里每一列都照抄下来，从最底下那一格一直抄到最高的非空气方块 */
    private static Terrain extractColumns(ColumnSourceFactory factory, Job job, Setup setup) {
        LevelHeightAccessor view = setup.view();
        int bottom = view.getMinY();
        int top = view.getMaxY();
        ChunkPos pos = job.pos;
        Climate.Sampler sampler = setup.noiseConfig().sampler();
        BiomeSource biomeSource = setup.biomeSource();
        Column[] columns = new Column[256];
        String[] biomes = new String[256];
        int groundTop = bottom;
        Random depthRandom = new Random(job.seed * 0x9E3779B97F4A7C15L + pos.pack());

        for (int lz = 0; lz < 16; lz++) {
            checkCancelled(job);
            for (int lx = 0; lx < 16; lx++) {
                int index = lz * 16 + lx;
                int x = pos.getMinBlockX() + lx;
                int z = pos.getMinBlockZ() + lz;
                ColumnSource source = factory.create(lx, lz);

                int first = Integer.MAX_VALUE;
                int last = Integer.MIN_VALUE;
                for (int y = bottom; y <= top; y++) {
                    if (source.get(x, y, z).isAir()) {
                        continue;
                    }
                    if (first == Integer.MAX_VALUE) {
                        first = y;
                    }
                    last = y;
                }
                if (first == Integer.MAX_VALUE) {
                    columns[index] = new Column(bottom, new BlockState[0]);
                    biomes[index] = "";
                    continue;
                }

                BlockState[] states = new BlockState[last - first + 1];
                for (int y = first; y <= last; y++) {
                    states[y - first] = source.get(x, y, z);
                }
                if (!states[0].is(Blocks.BEDROCK)) {
                    states[0] = BEDROCK;
                    for (int i = 1; i <= BEDROCK_RAGGED && i < states.length; i++) {
                        if (depthRandom.nextInt(4) == 0) {
                            states[i] = BEDROCK;
                        }
                    }
                }
                columns[index] = new Column(first, states);
                groundTop = Math.max(groundTop, last);
                biomes[index] = biomeSource == null ? ""
                        : biomeIdAt(biomeSource, sampler, x, Mth.clamp(last, bottom, top), z, view);
            }
        }
        return new Terrain(columns, biomes[8 * 16 + 8], groundTop, false);
    }

    private static String biomeIdAt(BiomeSource source, Climate.Sampler sampler,
                                    int x, int y, int z, LevelHeightAccessor view) {
        if (source == null) {
            return "";
        }
        int clamped = Mth.clamp(y, view.getMinY(), view.getMaxY());
        // 采样器要的是「群系坐标」（每 4 格一格），不是方块坐标。
        Holder<Biome> entry = source.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(clamped),
                QuartPos.fromBlock(z), sampler);
        return entry.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
    }

    /** 退路用：把采样出来的石头顶面照生物群系换掉（真的能跑原版流程时用不上这段） */
    private static Column applySurface(Column column, String biome) {
        BlockState[] states = column.states().clone();
        int solidIndex = -1;
        for (int i = states.length - 1; i >= 0; i--) {
            BlockState state = states[i];
            if (!state.isAir() && state.getFluidState().isEmpty()) {
                solidIndex = i;
                break;
            }
        }
        if (solidIndex < 0) {
            return column;
        }
        boolean underwater = solidIndex < states.length - 1;
        BlockState surface = surfaceFor(biome, underwater, column.startY() + solidIndex);
        BlockState filler = fillerFor(biome, underwater);
        int fillerDepth = underwater ? 2 : 3;
        for (int d = 0; d <= fillerDepth; d++) {
            int i = solidIndex - d;
            if (i < 0) {
                break;
            }
            states[i] = d == 0 ? surface : filler;
        }
        if (!underwater && isCold(biome)) {
            BlockState[] grown = new BlockState[states.length + 1];
            System.arraycopy(states, 0, grown, 0, states.length);
            grown[states.length] = Blocks.SNOW.defaultBlockState();
            return new Column(column.startY(), grown);
        }
        return new Column(column.startY(), states);
    }

    private static Terrain flatTerrain(Setup setup) {
        String biome = setup.forcedBiome() == null ? "plains" : setup.forcedBiome();
        BlockState[] states = {
                BEDROCK,
                Blocks.DIRT.defaultBlockState(),
                Blocks.DIRT.defaultBlockState(),
                surfaceFor(biome, false, setup.view().getMinY() + 3)
        };
        Column[] columns = new Column[256];

        Column column = new Column(setup.view().getMinY(), states);
        for (int i = 0; i < 256; i++) {
            columns[i] = column;
        }
        return new Terrain(columns, biome, column.endY(), false);
    }

    /** 虚空地形：只有最底下一层基岩。位置按存档自己的底部算，不是原版主世界的 -64 */
    private static Terrain voidTerrain(int floorY) {
        Column[] columns = new Column[256];
        Column column = new Column(floorY, new BlockState[]{BEDROCK});
        for (int i = 0; i < 256; i++) {
            columns[i] = column;
        }
        return new Terrain(columns, "", floorY, false);
    }

    /** 会不会下雪/结冰的生物群系 */
    private static boolean isCold(String biome) {
        return biome.contains("snow") || biome.contains("frozen") || biome.contains("cold")
                || biome.contains("ice") || biome.equals("grove") || biome.contains("glacier");
    }

    private static BlockState surfaceFor(String biome, boolean underwater, int surfaceY) {
        if (underwater) {
            if (biome.contains("swamp") || biome.contains("mangrove")) {
                return Blocks.MUD.defaultBlockState();
            }
            if (biome.contains("lush") || biome.contains("dripstone")) {
                return Blocks.CLAY.defaultBlockState();
            }
            if (biome.contains("desert") || biome.contains("beach") || biome.contains("ocean")
                    || biome.contains("river")) {
                return Blocks.SAND.defaultBlockState();
            }
            if (biome.contains("badlands")) {
                return Blocks.RED_SAND.defaultBlockState();
            }
            return Blocks.GRAVEL.defaultBlockState();
        }
        if (surfaceY >= 150) {
            return Blocks.SNOW_BLOCK.defaultBlockState();
        }
        if (biome.contains("desert") || biome.contains("beach")) {
            return Blocks.SAND.defaultBlockState();
        }
        if (biome.contains("badlands")) {
            return Blocks.RED_SAND.defaultBlockState();
        }
        if (biome.contains("stony") || biome.contains("windswept") || biome.contains("peak")
                || biome.contains("mountain") || biome.contains("grove")) {
            return Blocks.STONE.defaultBlockState();
        }
        if (biome.contains("mushroom")) {
            return Blocks.MYCELIUM.defaultBlockState();
        }
        if (biome.contains("taiga") || biome.contains("old_growth") || biome.contains("jungle")) {
            return Blocks.PODZOL.defaultBlockState();
        }
        return Blocks.GRASS_BLOCK.defaultBlockState();
    }

    private static BlockState fillerFor(String biome, boolean underwater) {
        if (underwater) {
            if (biome.contains("swamp") || biome.contains("mangrove")) {
                return Blocks.MUD.defaultBlockState();
            }
            if (biome.contains("lush") || biome.contains("dripstone")) {
                return Blocks.CLAY.defaultBlockState();
            }
            if (biome.contains("desert") || biome.contains("beach") || biome.contains("ocean")
                    || biome.contains("river")) {
                return Blocks.SAND.defaultBlockState();
            }
            if (biome.contains("badlands")) {
                return Blocks.RED_SAND.defaultBlockState();
            }
            return Blocks.GRAVEL.defaultBlockState();
        }
        if (biome.contains("desert")) {
            return Blocks.SANDSTONE.defaultBlockState();
        }
        if (biome.contains("badlands")) {
            return Blocks.RED_SANDSTONE.defaultBlockState();
        }
        if (biome.contains("stony") || biome.contains("windswept") || biome.contains("peak")
                || biome.contains("mountain")) {
            return Blocks.STONE.defaultBlockState();
        }
        return Blocks.DIRT.defaultBlockState();
    }

    private static void tick(MinecraftServer server) {
        if (WARM_UP_TICKS > 0 && --WARM_UP_TICKS == 0) {
            warmUp(server);
        }
        for (Job job : JOBS.values()) {
            step(server, job);
            if (job.phase == Phase.CLEARING || job.phase == Phase.PLACING
                    || job.phase == Phase.DECORATING) {
                dropTicks(job.world, job.pos);
            }
        }
    }

    private static void step(MinecraftServer server, Job job) {
        ServerPlayer player = null;
        if (job.origin.playerJob()) {
            // 玩家任务：人下线或者换维度了就收手（和以前一样）。
            player = server.getPlayerList().getPlayer(job.key);
            if (player == null || player.level() != job.world) {
                JOBS.remove(job.key);
                return;
            }
        } else if (server.getLevel(job.world.dimension()) != job.world) {
            JOBS.remove(job.key);
            return;
        }
        switch (job.phase) {
            case COMPUTING -> {
                long elapsed = System.nanoTime() - job.startNanos;
                if (elapsed > COMPUTE_TIMEOUT_NANOS) {
                    // 除了标记失败，还要让后台线程真的停下来，别让它继续占着 CPU。
                    job.cancelled = true;
                    PlacedFeature stuck = job.currentFeature;
                    UndefMod.LOGGER.error("按种子算地形超时，改用应急地形（种子 {}，区块 {}，卡在「{}」{}）",
                            job.seedText, job.pos, job.stage,
                            stuck == null ? "" : "，当前 feature：" + shortName(stuck));
                    logWorkerStack(job);

                    Job fallback = new Job(job.origin, job.pos, job.seed, job.seedText,
                            job.kind, job.setup, job.batch, job.vanillaCoords, true, job.lite);
                    JOBS.put(job.key, fallback);
                    job.origin.send(player, Component.translatable("message.mod_133be628.chunk_fallback"), false);
                    WORKER.execute(() -> runJob(fallback));
                } else if (!job.baseUsed && job.baseReadyAt != 0
                        && System.nanoTime() - job.baseReadyAt > DECORATE_GRACE_NANOS) {
                    // 后台线程多半是被原版某个 feature 卡住了，这里把它停在哪里也抄进日志。
                    job.baseUsed = true;
                    job.cancelled = true;
                    logWorkerStack(job);
                    UndefMod.LOGGER.warn("装饰没在 {} 秒内跑完，先用「地形 + 洞穴」这一版铺"
                                    + "（种子 {}，区块 {}，卡在「{}」{}）",
                            DECORATE_GRACE_NANOS / 1_000_000_000L, job.seedText, job.pos, job.stage,
                            job.currentFeature == null ? "" : "，当前 feature：" + shortName(job.currentFeature));
                    job.columns = job.baseColumns;
                    job.centerBiome = job.baseBiome;
                    job.sourceTop = job.baseTop;
                    job.sourceBottom = job.baseBottom;
                    job.groundTop = job.baseGroundTop;
                    job.decorated = false;
                    job.stage = "装饰超时，先铺地形和洞穴";
                    job.phase = Phase.READY;
                    job.origin.send(player, Component.translatable("message.mod_133be628.chunk_decor_skipped"), false);
                } else if (job.currentFeature != null && !job.slowFeatureLogged
                        && System.nanoTime() - job.featureStartedAt > STUCK_FEATURE_NANOS) {
                    // 把后台线程的堆栈写进日志，下次不用再猜。
                    job.slowFeatureLogged = true;
                    UndefMod.LOGGER.warn("装饰「{}」已经跑了 {} 秒，可能卡住了（种子 {}，区块 {}）",
                            shortName(job.currentFeature),
                            (System.nanoTime() - job.featureStartedAt) / 1_000_000_000L,
                            job.seedText, job.pos);
                    logWorkerStack(job);
                } else if (!job.hinted && elapsed > 20_000_000_000L) {
                    // 超过 20 秒还没好就吱一声，让玩家知道它还在干活，不是卡死了。
                    job.hinted = true;
                    job.origin.send(player, Component.translatable("message.mod_133be628.chunk_working", job.stage), false);
                }
            }
            case READY -> beginPaste(job);
            case CLEARING -> clearStep(job);
            case PLACING -> placeStep(job);
            case DECORATING -> finish(player, job);
            case DEAD -> {
                JOBS.remove(job.key);
                if ("timeout".equals(job.failure)) {
                    job.origin.send(player, Component.translatable("message.mod_133be628.chunk_slow"), false);
                } else {
                    job.origin.send(player, Component.translatable("message.mod_133be628.chunk_failed"), false);
                }
                // 这一块没成功也要接着排下一块，别让整批卡在这里。
                advance(player, job, 0);
            }
            default -> {
            }
        }
    }

    private static void beginPaste(Job job) {
        ServerLevel world = job.world;
        int wantedTop = Mth.clamp(job.wantedTop,
                world.getMinY() + 48, world.getMaxY() - 48);
        int offset;
        if (job.vanillaCoords) {
            // 原版坐标：一格都不挪，最底下的基岩就在世界最底下（主世界 -64），
            // 这样连着生成好几块的时候，它们能拼成一整片和真实世界一样的地形。
            offset = 0;
        } else {
            offset = wantedTop - job.groundTop;
            offset = Math.max(offset, world.getMinY() + 2 - job.sourceBottom);
            offset = Math.min(offset, world.getMaxY() - 2 - job.sourceTop);
        }
        job.offset = offset;

        // 整列清空。源地形比脚下矮的时候，只清源范围会在下面留一层旧地形，
        // 换成虚空或者别的地形以后，挖开地面就会看到老山体。
        job.clearBottom = world.getMinY() + 1;
        job.clearTop = world.getMaxY() - 1;
        job.clearY = job.clearBottom;
        job.phase = Phase.CLEARING;
    }

    private static void clearStep(Job job) {
        ServerLevel world = job.world;
        LevelChunk chunk = world.getChunk(job.pos.x(), job.pos.z());
        int startX = job.pos.getMinBlockX();
        int startZ = job.pos.getMinBlockZ();
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        while (job.clearY <= job.clearTop) {
            int y = job.clearY;
            // 虚空世界整列都是空气，按段跳过比逐格问快两个数量级
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
            if (section.hasOnlyAir()) {
                job.clearY++;
                continue;
            }
            for (int lz = 0; lz < 16; lz++) {
                for (int lx = 0; lx < 16; lx++) {
                    cursor.set(startX + lx, y, startZ + lz);
                    if (!world.getBlockState(cursor).isAir()) {
                        world.setBlock(cursor, AIR, Block.UPDATE_CLIENTS);
                    }

                    if (((lz * 16 + lx) & (BLOCKS_PER_TIME_CHECK - 1)) == 0
                            && System.nanoTime() > deadline) {
                        return;
                    }
                }
            }
            job.clearY++;
        }
        job.yCursor = job.sourceBottom;
        job.phase = Phase.PLACING;
    }

    /** 水放下去会给自己排计划刻，一跑起来就流走了。趁它还没跑，每 tick 清一次 */
    private static void dropTicks(ServerLevel world, ChunkPos pos) {
        // 多清一圈：水会试着往隔壁区块渗，刻排在那里就清不到了。
        BoundingBox column = new BoundingBox(pos.getMinBlockX() - 1, world.getMinY(), pos.getMinBlockZ() - 1,
                pos.getMaxBlockX() + 1, world.getMaxY(), pos.getMaxBlockZ() + 1);
        world.getBlockTicks().clearArea(column);
        world.getFluidTicks().clearArea(column);
    }

    /** 浮空岛、虚空这类源地形底下没有基岩，补一层，不然玩家挖穿就掉出去了 */
    private static void fillFloor(ServerLevel world, ChunkPos pos) {
        int y = world.getMinY();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 256; i++) {
            cursor.set(pos.getMinBlockX() + (i & 15), y, pos.getMinBlockZ() + (i >> 4));
            if (world.getBlockState(cursor).isAir()) {
                world.setBlock(cursor, BEDROCK, Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void placeStep(Job job) {
        ServerLevel world = job.world;
        int startX = job.pos.getMinBlockX();
        int startZ = job.pos.getMinBlockZ();
        Column[] columns = job.columns;
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        while (job.yCursor <= job.sourceTop) {
            int sourceY = job.yCursor;
            int y = sourceY + job.offset;
            if (y > world.getMinY() && y < world.getMaxY()) {
                for (int i = 0; i < 256; i++) {
                    Column column = columns[i];
                    int index = sourceY - column.startY();
                    if (index < 0 || index >= column.states().length) {
                        continue;
                    }
                    BlockState state = column.states()[index];
                    if (state.isAir()) {
                        continue;
                    }
                    cursor.set(startX + (i & 15), y, startZ + (i >> 4));
                    world.setBlock(cursor, state, Block.UPDATE_CLIENTS);
                    job.placed++;

                    if ((i & (BLOCKS_PER_TIME_CHECK - 1)) == 0 && System.nanoTime() > deadline) {
                        return;
                    }
                }
            }
            job.yCursor++;
        }
        fillFloor(world, job.pos);
        job.phase = Phase.DECORATING;
    }

    private static void finish(ServerPlayer player, Job job) {
        int topWorldY = job.sourceTop + job.offset;
        int placed = job.placed;
        if (placed > 0) {
            paintBiome(job);
            // 后台已经在临时区块里跑过原版装饰（树、矿脉…）就不重复了；

            // 精简版要的就是「什么都没有」，所以连简化版补树也不做。
            if (!job.decorated && !job.lite) {
                // 别把树长到人身上；命令方块任务没有玩家，就避开命令源那一格。
                int avoidX = player != null ? player.getBlockX() : job.origin.originX();
                int avoidZ = player != null ? player.getBlockZ() : job.origin.originZ();
                placed += decorate(job.world, job.pos, topWorldY, job.centerBiome, job.seed, avoidX, avoidZ);
            }
            liftPlayerIfStuck(player, job);
            Map<Long, int[]> placedMap = LAST_PLACED.computeIfAbsent(
                    job.world.dimension(), key -> new HashMap<>());
            placedMap.put(job.pos.pack(),
                    new int[]{job.sourceBottom + job.offset, job.sourceTop + job.offset});
            LAST_SEED.put(job.world.dimension(), job.seed);
            // 区块内容是新的了，这一块以前的「已重生成」记录作废。
            UndefPostGen.forgetChunk(job.world.dimension(), job.pos);
        }
        JOBS.remove(job.key);
        if (placed <= 0) {
            job.origin.send(player, Component.translatable("message.mod_133be628.chunk_failed"), false);
            advance(player, job, 0);
            return;
        }
        if (job.batch.single()) {
            job.origin.send(player, Component.translatable(job.fallback
                            ? "message.mod_133be628.chunk_done_quick"
                            : "message.mod_133be628.chunk_done",
                    job.seedText, job.pos.x(), job.pos.z(),
                    Component.translatable(job.kind.translationKey()), placed), false);
        }
        advance(player, job, placed);
    }

    /** 一块处理完了：记个数，还有没生成的就把下一块排上去 */
    private static void advance(ServerPlayer player, Job job, int placed) {
        Batch batch = job.batch;
        batch.done++;
        batch.placedTotal += Math.max(0, placed);
        if (placed <= 0) {
            batch.failures++;
        } else {
            batch.failures = 0;
        }
        // 连着三块都不成，八成是这一片算不出来，剩下的别再一块块耗时间了。
        if (batch.failures >= 3 && !batch.todo.isEmpty()) {
            int left = batch.todo.size();
            batch.todo.clear();
            job.origin.send(player, Component.translatable("message.mod_133be628.batch_aborted", left), false);
            return;
        }
        ChunkPos next = batch.todo.peekFirst();
        if (next == null) {
            if (!batch.single()) {
                job.origin.send(player, Component.translatable("message.mod_133be628.batch_done", batch.total,
                        batch.placedTotal, job.seedText,
                        Component.translatable(job.kind.translationKey())), false);
            }
            return;
        }
        if (!batch.single()) {
            job.origin.send(player, Component.translatable("message.mod_133be628.chunk_progress",
                    batch.done, batch.total, next.x(), next.z()), true);
        }
        batch.todo.pollFirst();
        Job job2 = new Job(job.origin, next, job.seed, job.seedText,
                job.kind, job.setup, batch, job.vanillaCoords, false, job.lite);
        JOBS.put(job.key, job2);
        WORKER.execute(() -> runJob(job2));
    }

    /** 把这一区块的群系数据换成和地形配套的群系 */
    private static void paintBiome(Job job) {
        Setup setup = job.setup;
        if (setup.noiseConfig() == null) {
            return;
        }
        try {
            LevelChunk chunk = job.world.getChunk(job.pos.x(), job.pos.z());
            Climate.Sampler sampler = setup.noiseConfig().sampler();
            if (setup.biomeSource() != null) {
                BiomeSource source = setup.biomeSource();
                chunk.fillBiomesFromNoise((x, y, z, s) -> source.getNoiseBiome(x, y, z, sampler), sampler);
            } else if (setup.forcedEntry() != null) {
                Holder<Biome> forced = setup.forcedEntry();
                chunk.fillBiomesFromNoise((x, y, z, s) -> forced, sampler);
            } else {
                return;
            }
            ClientboundChunksBiomesPacket packet = ClientboundChunksBiomesPacket.forChunks(List.of(chunk));
            for (ServerPlayer other : job.world.players()) {
                if (Math.abs(other.chunkPosition().x() - job.pos.x()) <= BIOME_PACKET_RADIUS
                        && Math.abs(other.chunkPosition().z() - job.pos.z()) <= BIOME_PACKET_RADIUS) {
                    other.connection.send(packet);
                }
            }
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("把区块群系改成 {} 失败", setup.forcedBiome(), t);
        }
    }

    /** 万一树正好长在玩家身上，把人往上挪到空的地方，别卡在方块里 */
    private static void liftPlayerIfStuck(ServerPlayer player, Job job) {
        if (player == null) {
            // 命令方块发起的生成没有玩家要挪。
            return;
        }
        try {
            ServerLevel world = job.world;
            BlockPos feet = player.blockPosition();
            int limit = Math.min(world.getMaxY() - 2, feet.getY() + 40);
            int y = feet.getY();
            while (y <= limit && isBlocked(world, feet.getX(), y, feet.getZ())) {
                y++;
            }
            if (y != feet.getY() && y <= limit) {
                player.teleportTo(feet.getX() + 0.5, y, feet.getZ() + 0.5);
            }
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("把玩家挪出方块失败", t);
        }
    }

    private static boolean isBlocked(ServerLevel world, int x, int y, int z) {
        BlockPos feet = new BlockPos(x, y, z);
        BlockPos head = new BlockPos(x, y + 1, z);
        return !world.getBlockState(feet).getCollisionShape(world, feet).isEmpty()
                || !world.getBlockState(head).getCollisionShape(world, head).isEmpty();
    }

    /** 在地形上补树、仙人掌和花草；按种子稳定决定，同一片地形不会每次长得不一样 */
    private static int decorate(ServerLevel world, ChunkPos pos, int topWorldY, String centerBiome,
                                long seed, int avoidX, int avoidZ) {
        Random rnd = new Random(seed * 0x9E3779B97F4A7C15L + pos.pack());
        int startX = pos.getMinBlockX();
        int startZ = pos.getMinBlockZ();
        int playerX = avoidX;
        int playerZ = avoidZ;
        int placed = 0;

        int treeCount = treeCountFor(centerBiome, rnd);
        int planted = 0;
        for (int attempt = 0; attempt < treeCount * 6 && planted < treeCount; attempt++) {
            int lx = rnd.nextInt(16);
            int lz = rnd.nextInt(16);
            int x = startX + lx;
            int z = startZ + lz;
            if (Math.abs(x - playerX) <= 2 && Math.abs(z - playerZ) <= 2) {
                // 别把树长到玩家身上。
                continue;
            }
            int surface = surfaceY(world, x, z, topWorldY);
            if (surface == Integer.MIN_VALUE) {
                continue;
            }
            Block ground = world.getBlockState(new BlockPos(x, surface, z)).getBlock();
            if (ground != Blocks.GRASS_BLOCK && ground != Blocks.PODZOL && ground != Blocks.MYCELIUM
                    && ground != Blocks.COARSE_DIRT && ground != Blocks.SNOW_BLOCK) {
                continue;
            }
            placed += placeTree(world, rnd, x, surface, z, centerBiome);
            planted++;
        }

        if (centerBiome.contains("desert") || centerBiome.contains("badlands")) {
            int cacti = 1 + rnd.nextInt(2);
            for (int attempt = 0; attempt < cacti * 6 && cacti > 0; attempt++) {
                int lx = rnd.nextInt(16);
                int lz = rnd.nextInt(16);
                int x = startX + lx;
                int z = startZ + lz;
                if (Math.abs(x - playerX) <= 2 && Math.abs(z - playerZ) <= 2) {
                    continue;
                }
                int surface = surfaceY(world, x, z, topWorldY);
                if (surface == Integer.MIN_VALUE) {
                    continue;
                }
                Block ground = world.getBlockState(new BlockPos(x, surface, z)).getBlock();
                if (ground != Blocks.SAND && ground != Blocks.RED_SAND) {
                    continue;
                }
                int height = 1 + rnd.nextInt(3);
                for (int i = 1; i <= height; i++) {
                    placed += putIfAir(world, x, surface + i, z, Blocks.CACTUS.defaultBlockState()) ? 1 : 0;
                }
                cacti--;
            }
        }

        for (int attempt = 0; attempt < 32; attempt++) {
            int lx = rnd.nextInt(16);
            int lz = rnd.nextInt(16);
            int x = startX + lx;
            int z = startZ + lz;
            if (Math.abs(x - playerX) <= 1 && Math.abs(z - playerZ) <= 1) {
                continue;
            }
            int surface = surfaceY(world, x, z, topWorldY);
            if (surface == Integer.MIN_VALUE) {
                continue;
            }
            if (world.getBlockState(new BlockPos(x, surface, z)).getBlock() != Blocks.GRASS_BLOCK) {
                continue;
            }
            Block plant = switch (rnd.nextInt(6)) {
                case 0 -> Blocks.POPPY;
                case 1 -> Blocks.DANDELION;
                case 2 -> Blocks.FERN;
                case 3 -> Blocks.OXEYE_DAISY;
                default -> Blocks.SHORT_GRASS;
            };
            placed += putIfAir(world, x, surface + 1, z, plant.defaultBlockState()) ? 1 : 0;
        }
        return placed;
    }

    /** 按生物群系决定长几棵树（只是大概数量，风格尽量贴原版） */
    private static int treeCountFor(String biome, Random rnd) {
        if (biome.contains("jungle") || biome.contains("dark_forest")) {
            return 7 + rnd.nextInt(4);
        }
        if (biome.contains("cherry") || biome.contains("forest") || biome.contains("taiga")
                || biome.contains("birch") || biome.contains("grove")) {
            return 4 + rnd.nextInt(3);
        }
        if (biome.contains("plains") || biome.contains("meadow") || biome.contains("swamp")
                || biome.contains("savanna")) {
            return rnd.nextInt(3);
        }
        if (biome.contains("windswept") || biome.contains("snow") || biome.contains("peak")) {
            return rnd.nextInt(2);
        }
        return 0;
    }

    private static int placeTree(ServerLevel world, Random rnd, int x, int surfaceY, int z, String biome) {
        BlockState log;
        BlockState leaves;
        boolean tall = false;
        if (biome.contains("jungle")) {
            log = Blocks.JUNGLE_LOG.defaultBlockState();
            leaves = Blocks.JUNGLE_LEAVES.defaultBlockState();
            tall = true;
        } else if (biome.contains("cherry")) {
            log = Blocks.CHERRY_LOG.defaultBlockState();
            leaves = Blocks.CHERRY_LEAVES.defaultBlockState();
        } else if (biome.contains("birch")) {
            log = Blocks.BIRCH_LOG.defaultBlockState();
            leaves = Blocks.BIRCH_LEAVES.defaultBlockState();
        } else if (biome.contains("taiga") || biome.contains("snow") || biome.contains("grove")
                || biome.contains("windswept") || biome.contains("cold")) {
            log = Blocks.SPRUCE_LOG.defaultBlockState();
            leaves = Blocks.SPRUCE_LEAVES.defaultBlockState();
            tall = true;
        } else if (biome.contains("savanna") || biome.contains("badlands")) {
            log = Blocks.ACACIA_LOG.defaultBlockState();
            leaves = Blocks.ACACIA_LEAVES.defaultBlockState();
        } else if (biome.contains("dark_forest")) {
            log = Blocks.DARK_OAK_LOG.defaultBlockState();
            leaves = Blocks.DARK_OAK_LEAVES.defaultBlockState();
        } else {
            log = Blocks.OAK_LOG.defaultBlockState();
            leaves = Blocks.OAK_LEAVES.defaultBlockState();
        }

        int height = (tall ? 6 : 4) + rnd.nextInt(3);
        int placed = 0;
        for (int i = 1; i <= height; i++) {
            placed += put(world, x, surfaceY + i, z, log) ? 1 : 0;
        }
        int crownY = surfaceY + height;
        for (int ly = -1; ly <= 1; ly++) {
            for (int lx = -2; lx <= 2; lx++) {
                for (int lz = -2; lz <= 2; lz++) {
                    boolean corner = Math.abs(lx) == 2 && Math.abs(lz) == 2;
                    if (corner && (ly >= 0 || rnd.nextFloat() < 0.5f)) {
                        continue;
                    }
                    if (lx == 0 && lz == 0 && ly <= 0) {
                        continue;
                    }
                    placed += putIfAir(world, x + lx, crownY + ly, z + lz, leaves) ? 1 : 0;
                }
            }
        }
        return placed;
    }

    /** 从指定的最高点往下找地表（跳过空气和水） */
    private static int surfaceY(ServerLevel world, int x, int z, int fromY) {
        int bottom = Math.max(world.getMinY() + 1, fromY - 80);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(x, fromY, z);
        for (int y = fromY; y >= bottom; y--) {
            pos.setY(y);
            BlockState state = world.getBlockState(pos);
            if (!state.isAir() && state.getFluidState().isEmpty() && state.isSolidRender()) {
                return y;
            }
        }
        return Integer.MIN_VALUE;
    }

    private static boolean put(ServerLevel world, int x, int y, int z, BlockState state) {
        BlockPos pos = new BlockPos(x, y, z);
        BlockState existing = world.getBlockState(pos);
        if (!existing.isAir() && !existing.canBeReplaced()) {
            return false;
        }
        world.setBlock(pos, state, Block.UPDATE_CLIENTS);
        return true;
    }

    private static boolean putIfAir(ServerLevel world, int x, int y, int z, BlockState state) {
        BlockPos pos = new BlockPos(x, y, z);
        if (!world.getBlockState(pos).isAir()) {
            return false;
        }
        world.setBlock(pos, state, Block.UPDATE_CLIENTS);
        return true;
    }
}
