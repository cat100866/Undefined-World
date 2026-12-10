package cn.blockforge.generated.mod133be628;

import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.entry.RegistryEntryList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureSet;
import net.minecraft.structure.StructureStart;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.util.math.random.RandomSeed;
import net.minecraft.util.math.random.Xoroshiro128PlusPlusRandom;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.PalettedContainer;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.world.gen.GenerationStep;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.feature.PlacedFeature;
import net.minecraft.world.gen.feature.util.PlacedFeatureIndexer;
import net.minecraft.world.gen.structure.Structure;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public final class UndefPostGen {
    private UndefPostGen() {
    }

    private static final long TICK_BUDGET_NANOS = 8_000_000L;

    /** 「小型结构」包含的结构集（不含村庄、要塞、府邸这些大跨度、重性能的） */
    private static final Set<String> SMALL_STRUCTURE_SETS = Set.of(
            "ruined_portals", "shipwrecks", "ocean_ruins", "buried_treasures",
            "igloos", "desert_pyramids", "swamp_huts", "jungle_temples", "trail_ruins");

    /** 正在跑的后处理任务，键和地形生成一样：玩家 UUID，或者命令方块的固定 UUID */
    private static final Map<UUID, Task> TASKS = new ConcurrentHashMap<>();

    /** 哪些区块的哪一类已经重生成过 */
    private static final Map<RegistryKey<World>, Map<Long, Set<Integer>>> REGEN_DONE = new ConcurrentHashMap<>();

    /** 地形重新生成后调用：这个区块的内容整个换了，以前的「已重生成」记录作废 */
    static void forgetChunk(RegistryKey<World> world, ChunkPos pos) {
        Map<Long, Set<Integer>> perWorld = REGEN_DONE.get(world);
        if (perWorld != null) {
            perWorld.remove(pos.toLong());
        }
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(UndefPostGen::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            TASKS.clear();
            REGEN_DONE.clear();
        });
    }

    /** 结构范围 */
    public enum StructureMode {
        SMALL("small", "screen.mod_133be628.structure_small"),
        ALL("all", "screen.mod_133be628.structure_all");

        private final String id;
        private final String translationKey;

        StructureMode(String id, String translationKey) {
            this.id = id;
            this.translationKey = translationKey;
        }

        public String id() {
            return id;
        }

        public String translationKey() {
            return translationKey;
        }

        public static StructureMode byId(String id) {
            for (StructureMode mode : values()) {
                if (mode.id.equals(id)) {
                    return mode;
                }
            }
            return SMALL;
        }
    }

    /** 重生成的内容 */
    public enum RegenMode {
        VEGETAL("vegetal", "screen.mod_133be628.regen_vegetal", GenerationStep.Feature.VEGETAL_DECORATION),
        ORES("ores", "screen.mod_133be628.regen_ores", GenerationStep.Feature.UNDERGROUND_ORES),
        LAKES("lakes", "screen.mod_133be628.regen_lakes", GenerationStep.Feature.LAKES);

        private final String id;
        private final String translationKey;
        private final GenerationStep.Feature step;

        RegenMode(String id, String translationKey, GenerationStep.Feature step) {
            this.id = id;
            this.translationKey = translationKey;
            this.step = step;
        }

        public String id() {
            return id;
        }

        public String translationKey() {
            return translationKey;
        }

        public GenerationStep.Feature step() {
            return step;
        }

        public static RegenMode byId(String id) {
            for (RegenMode mode : values()) {
                if (mode.id.equals(id)) {
                    return mode;
                }
            }
            return VEGETAL;
        }
    }

    private enum Kind {
        STRUCTURE,
        REGEN
    }

    private static final class Task {
        final Kind kind;
        final ServerWorld world;
        final ServerCommandSource source;
        final ServerPlayerEntity player;
        final StructureMode structureMode;
        final RegenMode regenMode;
        final List<ChunkPos> chunks;
        final ArrayDeque<ChunkPos> todo = new ArrayDeque<>();
        final int total;
        final long seed;
        final UndefChunks.Setup setup;
        /** 结构任务用：过滤后的结构集、以及它们包含的结构（用于从注册表流里筛） */
        final List<RegistryEntry<StructureSet>> structureSets;
        final Set<Structure> allowedStructures;
        /** 结构任务用：区块 → 会覆盖到它的结构起点。第一遍算完，第二遍照着放 */
        final Map<Long, Map<Structure, StructureStart>> starts = new java.util.HashMap<>();

        final Map<Integer, List<Structure>> structuresByStep;
        /** 结构起点计算器比较贵，一个任务只建一次 */
        StructurePlacementCalculator placementCalculator;
        /** 0 = 算结构起点，1 = 放结构 */
        int phase;
        /** 开跑前扫过一遍周边没有（只写日志，不影响放置） */
        boolean scanned;
        int done;
        int found;
        int placed;
        /** 因为之前已经重生成过而跳过的区块数 */
        int skipped;

        Task(Kind kind, ServerWorld world, ServerCommandSource source, ServerPlayerEntity player,
             StructureMode structureMode, RegenMode regenMode, List<ChunkPos> chunks, long seed,
             UndefChunks.Setup setup, List<RegistryEntry<StructureSet>> structureSets,
             Set<Structure> allowedStructures) {
            this.kind = kind;
            this.world = world;
            this.source = source;
            this.player = player;
            this.structureMode = structureMode;
            this.regenMode = regenMode;
            this.chunks = chunks;
            this.todo.addAll(chunks);
            this.total = chunks.size();
            this.seed = seed;
            this.setup = setup;
            this.structureSets = structureSets;
            this.allowedStructures = allowedStructures;
            if (kind == Kind.STRUCTURE) {
                Registry<Structure> registry = world.getRegistryManager().getOrThrow(RegistryKeys.STRUCTURE);
                this.structuresByStep = registry.stream()
                        .collect(Collectors.groupingBy(structure ->
                                structure.getFeatureGenerationStep().ordinal()));
            } else {
                this.structuresByStep = Map.of();
            }
        }

        /** 结构起点计算器只在第一次用到时建，之后整个任务共用 */
        StructurePlacementCalculator placementCalculator() {
            if (placementCalculator == null) {
                Registry<StructureSet> registry = world.getRegistryManager().getOrThrow(RegistryKeys.STRUCTURE_SET);
                placementCalculator = StructurePlacementCalculator.create(
                        setup.noiseConfig(), seed, setup.biomeSource(), registry);
                // 必须先算一遍：同心环（要塞）和排除区都依赖这一步
                placementCalculator.tryCalculate();
                UndefMod.LOGGER.info("结构计算器准备好了：{} 个结构集（模式 {}）",
                        placementCalculator.getStructureSets().size(), structureMode);
            }
            return placementCalculator;
        }
    }

    private static UUID taskKey(ServerWorld world, ServerCommandSource source) {
        ServerPlayerEntity player = source.getPlayer();
        if (player != null) {
            return player.getUuid();
        }
        BlockPos pos = UndefChunks.sourcePos(source, world);
        String name = "post:" + world.getRegistryKey().getValue() + "@"
                + pos.getX() + "," + pos.getY() + "," + pos.getZ();
        return UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    /** 生成遗迹：在已生成的地形上补结构 */
    public static int generateStructures(ServerCommandSource source, StructureMode mode) {
        ServerWorld world = source.getWorld();
        if (!checkUsable(source, world)) {
            return 0;
        }
        if (TASKS.containsKey(taskKey(world, source))) {
            reply(source, Text.translatable("message.mod_133be628.post_busy"));
            return 0;
        }
        List<ChunkPos> chunks = placedChunks(world);
        if (chunks.isEmpty()) {
            reply(source, Text.translatable("message.mod_133be628.post_none"));
            return 0;
        }
        long seed = UndefChunks.lastSeed(world);
        UndefChunks.Setup setup;
        List<RegistryEntry<StructureSet>> sets;
        Set<Structure> allowed;
        try {
            setup = UndefChunks.buildSetup(world, UndefTerrainOptions.WorldKind.OVERWORLD, null, null, seed);
            sets = filterStructureSets(world, mode);
            allowed = collectStructures(sets);
        } catch (Throwable t) {
            UndefMod.LOGGER.error("准备结构生成失败", t);
            reply(source, Text.translatable("message.mod_133be628.chunk_failed"));
            return 0;
        }
        Task task = new Task(Kind.STRUCTURE, world, source, source.getPlayer(), mode, null,
                chunks, seed, setup, sets, allowed);
        TASKS.put(taskKey(world, source), task);
        reply(source, Text.translatable("message.mod_133be628.structure_started",
                chunks.size(), Text.translatable(mode.translationKey())));
        return 1;
    }

    /** 重生成：重跑某一类 feature */
    public static int regenerate(ServerCommandSource source, RegenMode mode) {
        ServerWorld world = source.getWorld();
        if (!checkUsable(source, world)) {
            return 0;
        }
        if (TASKS.containsKey(taskKey(world, source))) {
            reply(source, Text.translatable("message.mod_133be628.post_busy"));
            return 0;
        }
        List<ChunkPos> chunks = placedChunks(world);
        if (chunks.isEmpty()) {
            reply(source, Text.translatable("message.mod_133be628.post_none"));
            return 0;
        }
        long seed = UndefChunks.lastSeed(world);
        UndefChunks.Setup setup;
        try {
            setup = UndefChunks.buildSetup(world, UndefTerrainOptions.WorldKind.OVERWORLD, null, null, seed);
        } catch (Throwable t) {
            UndefMod.LOGGER.error("准备重生成失败", t);
            reply(source, Text.translatable("message.mod_133be628.chunk_failed"));
            return 0;
        }
        Task task = new Task(Kind.REGEN, world, source, source.getPlayer(), null, mode,
                chunks, seed, setup, List.of(), Set.of());
        TASKS.put(taskKey(world, source), task);
        reply(source, Text.translatable("message.mod_133be628.regen_started",
                Text.translatable(mode.translationKey()), chunks.size()));
        return 1;
    }

    private static boolean checkUsable(ServerCommandSource source, ServerWorld world) {
        if (world.getRegistryKey() == World.NETHER || world.getRegistryKey() == World.END) {
            reply(source, Text.translatable("message.mod_133be628.chunk_disabled"));
            return false;
        }
        if (!UndefRules.isUndefinedWorld(world) && !UndefSettings.unlocked()) {
            reply(source, Text.translatable("message.mod_133be628.locked"));
            return false;
        }
        if (!UndefAccess.isAdmin(source)) {
            reply(source, Text.translatable("message.mod_133be628.not_admin"));
            return false;
        }
        return true;
    }

    private static void reply(ServerCommandSource source, Text text) {
        ServerPlayerEntity player = source.getPlayer();
        if (player != null) {
            player.sendMessage(text, false);
        } else {
            source.sendFeedback(() -> text, false);
        }
    }

    /** 本模组实际生成过的区块；没有就返回空表（不在原始虚空里瞎放东西） */
    private static List<ChunkPos> placedChunks(ServerWorld world) {
        Map<Long, int[]> placed = UndefChunks.LAST_PLACED.get(world.getRegistryKey());
        if (placed == null || placed.isEmpty()) {
            return List.of();
        }
        List<ChunkPos> chunks = new ArrayList<>(placed.size());
        for (Long key : placed.keySet()) {
            chunks.add(new ChunkPos(key));
        }
        chunks.sort((a, b) -> {
            int da = a.x * a.x + a.z * a.z;
            int db = b.x * b.x + b.z * b.z;
            return Integer.compare(da, db);
        });
        return chunks;
    }

    /** 按模式挑结构集：小型模式只留白名单里的 */
    private static List<RegistryEntry<StructureSet>> filterStructureSets(ServerWorld world, StructureMode mode) {
        Registry<StructureSet> registry = world.getRegistryManager().getOrThrow(RegistryKeys.STRUCTURE_SET);
        List<RegistryEntry<StructureSet>> result = new ArrayList<>();
        for (RegistryEntry.Reference<StructureSet> entry : registry.streamEntries().toList()) {
            if (mode == StructureMode.SMALL) {
                String path = entry.getKey().map(key -> key.getValue().getPath()).orElse("");
                if (!SMALL_STRUCTURE_SETS.contains(path)) {
                    continue;
                }
            }
            result.add(entry);
        }
        return result;
    }

    /** 从结构集里收集实际用到的 Structure，放置时按它过滤注册表流 */
    private static Set<Structure> collectStructures(List<RegistryEntry<StructureSet>> sets) {
        Set<Structure> allowed = new HashSet<>();
        for (RegistryEntry<StructureSet> entry : sets) {
            for (StructureSet.WeightedEntry weighted : entry.value().structures()) {
                allowed.add(weighted.structure().value());
            }
        }
        return allowed;
    }

    private static void tick(MinecraftServer server) {
        for (Task task : TASKS.values()) {
            ServerPlayerEntity player = task.player;
            if (player != null && (server.getPlayerManager().getPlayer(task.player.getUuid()) == null
                    || task.player.getEntityWorld() != task.world)) {
                TASKS.remove(task.player.getUuid());
                continue;
            }
            step(server, task);
        }
    }

    private static void step(MinecraftServer server, Task task) {
        UUID key = task.player != null ? task.player.getUuid() : null;
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        boolean first = true;
        if (task.kind == Kind.STRUCTURE && !task.scanned) {
            task.scanned = true;
            try {
                scanNeighborhood(task);
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("结构扫描失败（不影响生成）：{}", t.toString());
            }
        }
        while (true) {
            while (!task.todo.isEmpty()) {
                // 结构一块可能很重：无论如何先做一块，之后再看时间预算。
                if (!first && System.nanoTime() > deadline) {
                    reportProgress(task);
                    return;
                }
                first = false;
                ChunkPos pos = task.todo.pollFirst();
                try {
                    if (task.kind == Kind.REGEN) {
                        task.placed += Math.max(0, doRegen(task, pos));
                    } else if (task.phase == 0) {
                        task.found += Math.max(0, computeStarts(task, pos));
                    } else {
                        task.placed += Math.max(0, placeAt(task, pos));
                    }
                } catch (Throwable t) {
                    UndefMod.LOGGER.warn("后处理区块 {} 失败（{}）：{}", pos,
                            task.kind == Kind.STRUCTURE ? "结构" : "重生成", t.toString());
                }
                task.done++;
            }
            // 结构任务两遍走：先把所有区块的结构起点算出来，再回头逐块放。
            // 一个结构（村庄、府邸）往往横跨好几个区块，必须知道邻居的起点才能拼完整。
            if (task.kind == Kind.STRUCTURE && task.phase == 0) {
                task.phase = 1;
                task.todo.addAll(task.chunks);
                continue;
            }
            break;
        }

        if (key != null) {
            TASKS.remove(key);
        } else {
            TASKS.values().remove(task);
        }
        if (task.kind == Kind.STRUCTURE) {
            reply(task.source, Text.translatable("message.mod_133be628.structure_done",
                    task.total, task.placed));
        } else {
            if (task.skipped > 0) {
                reply(task.source, Text.translatable("message.mod_133be628.regen_skipped", task.skipped));
            }
            reply(task.source, Text.translatable("message.mod_133be628.regen_done",
                    Text.translatable(task.regenMode.translationKey()),
                    task.total - task.skipped, task.placed));
        }
    }

    private static void reportProgress(Task task) {
        if (task.player == null) {
            return;
        }
        int shownTotal = task.kind == Kind.STRUCTURE ? task.total * 2 : task.total;
        // 动作栏刷进度，不刷屏。
        task.player.sendMessage(Text.translatable("message.mod_133be628.post_progress",
                task.done, shownTotal, task.kind == Kind.STRUCTURE ? "遗迹" : "重生成"), true);
    }

    /** 结构扫描向外扩几个区块 */
    private static final int SCAN_PAD = 3;

    /** 扫描区块数上限：区域太大的时候只报个数，别在主线程上算太久 */
    private static final int SCAN_LIMIT = 20000;

    /** 日志里最多列这么多个起点，再多就折断，免得刷屏 */
    private static final int SCAN_DETAIL_LIMIT = 16;

    /** 只扫描不放置：向外多扫 3 个区块，数一数这一带有几个结构起点，只写日志。 */
    private static void scanNeighborhood(Task task) {
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        Set<Long> inside = new HashSet<>();
        for (ChunkPos pos : task.chunks) {
            inside.add(pos.toLong());
            minX = Math.min(minX, pos.x);
            maxX = Math.max(maxX, pos.x);
            minZ = Math.min(minZ, pos.z);
            maxZ = Math.max(maxZ, pos.z);
        }
        int width = maxX - minX + 1;
        int depth = maxZ - minZ + 1;
        int scanWidth = width + SCAN_PAD * 2;
        int scanDepth = depth + SCAN_PAD * 2;
        if ((long) scanWidth * scanDepth > SCAN_LIMIT) {
            UndefMod.LOGGER.info("结构扫描跳过：已生成 {} 区块（{}×{}），外扩后 {}×{} 超过上限 {}",
                    task.chunks.size(), width, depth, scanWidth, scanDepth, SCAN_LIMIT);
            return;
        }

        StructurePlacementCalculator calculator = task.placementCalculator();

        int insideReal = 0;
        int ringReal = 0;
        int empty = 0;
        List<String> ringDetail = new ArrayList<>();
        for (int cx = minX - SCAN_PAD; cx <= maxX + SCAN_PAD; cx++) {
            for (int cz = minZ - SCAN_PAD; cz <= maxZ + SCAN_PAD; cz++) {
                boolean inArea = inside.contains(ChunkPos.toLong(cx, cz));
                for (RegistryEntry<StructureSet> set : calculator.getStructureSets()) {
                    boolean hit;
                    try {
                        hit = set.value().placement().shouldGenerate(calculator, cx, cz);
                    } catch (Throwable ignored) {
                        continue;
                    }
                    if (!hit) {
                        continue;
                    }
                    if (!hasContent(task, set, cx, cz)) {
                        // 起点落在这一格的格点上，但群系/地形对不上，真算也是空起点。
                        empty++;
                        continue;
                    }
                    if (inArea) {
                        insideReal++;
                    } else {
                        ringReal++;
                        if (ringDetail.size() < SCAN_DETAIL_LIMIT) {
                            ringDetail.add(set.getKey().map(key -> key.getValue().getPath()).orElse("?")
                                    + "@[" + cx + ", " + cz + "]");
                        }
                    }
                }
            }
        }
        UndefMod.LOGGER.info("结构扫描（已生成 {} 区块 {}×{}，外扩 {} 区块后 {}×{}）："
                        + "区域内能出结构的起点 {} 个，外扩区 {} 个，群系不符的 {} 个",
                task.chunks.size(), width, depth, SCAN_PAD, scanWidth, scanDepth,
                insideReal, ringReal, empty);
        if (ringReal == 0) {
            UndefMod.LOGGER.info("外扩区也没有能出结构的起点：这一带本来就不长结构，不是漏扫");
        } else {
            UndefMod.LOGGER.info("外扩区起点：{}{}", String.join("，", ringDetail),
                    ringReal > ringDetail.size() ? "…（共 " + ringReal + " 个）" : "");
        }
    }

    /** 这个起点真去算的时候能不能出内容（群系不对、位置不对的话起点是空的） */
    private static boolean hasContent(Task task, RegistryEntry<StructureSet> set, int cx, int cz) {
        if (!(task.setup.generator() instanceof NoiseChunkGenerator generator)) {
            return false;
        }
        ChunkPos pos = new ChunkPos(cx, cz);
        for (StructureSet.WeightedEntry weighted : set.value().structures()) {
            Structure structure = weighted.structure().value();
            try {
                StructureStart start = structure.createStructureStart(weighted.structure(),
                        task.world.getRegistryKey(), task.world.getRegistryManager(), generator,
                        task.setup.biomeSource(), task.setup.noiseConfig(),
                        task.world.getStructureTemplateManager(), task.seed, pos, 0, task.world,
                        entry -> structure.getValidBiomes().contains(entry));
                if (start.hasChildren()) {
                    return true;
                }
            } catch (Throwable ignored) {
                // 算不出来就当空的
            }
        }
        return false;
    }

    /** 第一遍：算出这个区块自己的结构起点，并把每个起点「登记」到它实际覆盖到的所有区块上 */
    private static int computeStarts(Task task, ChunkPos pos) {
        ServerWorld world = task.world;
        if (task.setup.generator() instanceof NoiseChunkGenerator generator) {
            WorldChunk chunk = world.getChunk(pos.x, pos.z);
            task.placementCalculator();
            StructureAccessor accessor = new StructureAccessor(world,
                    new GeneratorOptions(task.seed, true, false), null);
            generator.setStructureStarts(world.getRegistryManager(), task.placementCalculator, accessor,
                    chunk, world.getStructureTemplateManager(), world.getRegistryKey());

            int found = 0;
            for (Map.Entry<Structure, StructureStart> entry : chunk.getStructureStarts().entrySet()) {
                Structure structure = entry.getKey();
                StructureStart start = entry.getValue();
                if (!start.hasChildren()) {
                    continue;
                }
                if (!task.allowedStructures.isEmpty() && !task.allowedStructures.contains(structure)) {
                    continue;
                }
                found++;
                register(task, pos, structure, start);
            }
            return found;
        }
        return 0;
    }

    /** 把起点登记到它覆盖到的每个区块上，放置那遍就不用再回头找 */
    private static void register(Task task, ChunkPos origin, Structure structure, StructureStart start) {
        BlockBox box = start.getBoundingBox();
        int minX = Math.max(box.getMinX() >> 4, origin.x - 16);
        int maxX = Math.min(box.getMaxX() >> 4, origin.x + 16);
        int minZ = Math.max(box.getMinZ() >> 4, origin.z - 16);
        int maxZ = Math.min(box.getMaxZ() >> 4, origin.z + 16);
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                task.starts.computeIfAbsent(ChunkPos.toLong(cx, cz), k -> new HashMap<>())
                        .put(structure, start);
            }
        }
    }

    /** 第二遍：把覆盖到当前区块的起点放下来 */
    private static int placeAt(Task task, ChunkPos pos) {
        Map<Structure, StructureStart> here = task.starts.get(pos.toLong());
        if (here == null || here.isEmpty()) {
            return 0;
        }
        ServerWorld world = task.world;
        if (!(task.setup.generator() instanceof NoiseChunkGenerator generator)) {
            return 0;
        }
        WorldChunk chunk = world.getChunk(pos.x, pos.z);
        StructureAccessor accessor = new StructureAccessor(world,
                new GeneratorOptions(task.seed, true, false), null);
        ChunkSectionPos sectionPos = ChunkSectionPos.from(pos, world.getBottomSectionCoord());
        BlockPos origin = sectionPos.getMinPos();
        ChunkRandom random = new ChunkRandom(new Xoroshiro128PlusPlusRandom(RandomSeed.getSeed()));
        long populationSeed = random.setPopulationSeed(task.seed, origin.getX(), origin.getZ());
        BlockBox box = new BlockBox(pos.getStartX(), chunk.getBottomY() + 1, pos.getStartZ(),
                pos.getEndX(), chunk.getTopYInclusive(), pos.getEndZ());

        int placed = 0;
        int steps = GenerationStep.Feature.values().length;
        for (int step = 0; step < steps; step++) {
            // 下标必须遍历完整列表：装饰器种子里的 index 是结构在该 step 里的位置
            List<Structure> structures = task.structuresByStep.getOrDefault(step, List.of());
            int index = 0;
            for (Structure structure : structures) {
                StructureStart start = here.get(structure);
                if (start != null && start.hasChildren()) {
                    random.setDecoratorSeed(populationSeed, index, step);
                    try {
                        start.place(world, accessor, generator, random, box, pos);
                        placed++;
                    } catch (Throwable t) {
                        UndefMod.LOGGER.warn("放置结构 {} 失败（区块 {}）：{}",
                                structure, pos, t.toString());
                    }
                }
                index++;
            }
        }
        return placed;
    }

    private static int doRegen(Task task, ChunkPos pos) {
        ServerWorld world = task.world;
        if (!(task.setup.generator() instanceof NoiseChunkGenerator generator)) {
            return 0;
        }
        Set<Integer> doneSteps = REGEN_DONE
                .computeIfAbsent(world.getRegistryKey(), key -> new ConcurrentHashMap<>())
                .computeIfAbsent(pos.toLong(), key -> ConcurrentHashMap.newKeySet());
        if (!doneSteps.add(task.regenMode.step().ordinal())) {
            task.skipped++;
            return 0;
        }
        WorldChunk chunk = world.getChunk(pos.x, pos.z);
        return runFeatureStep(world, chunk, generator, task.setup, task.regenMode.step(), task.seed);
    }

    /** 只跑指定 generation step 的原版 feature */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int runFeatureStep(ServerWorld world, WorldChunk chunk, NoiseChunkGenerator generator,
                                      UndefChunks.Setup setup, GenerationStep.Feature step, long seed) {
        List<PlacedFeatureIndexer.IndexedFeatures> indexed =
                UndefChunks.indexedFeatures(UndefChunks.indexKey(setup), generator);
        int stepIndex = step.ordinal();
        if (stepIndex >= indexed.size()) {
            return 0;
        }
        ChunkPos chunkPos = chunk.getPos();
        BlockPos origin = ChunkSectionPos.from(chunkPos, world.getBottomSectionCoord()).getMinPos();
        ChunkRandom random = new ChunkRandom(new Xoroshiro128PlusPlusRandom(RandomSeed.getSeed()));
        // 必须用任务自己的种子，而不是存档种子：地形是按用户填的种子生成的，
        // 装饰器种子要是用存档种子，重跑出来的矿脉位置就和当初那版对不上。
        long populationSeed = random.setPopulationSeed(seed, origin.getX(), origin.getZ());

        Set<RegistryEntry<Biome>> biomes = new LinkedHashSet<>();
        for (ChunkSection section : chunk.getSectionArray()) {
            if (section == null) {
                continue;
            }
            section.getBiomeContainer().forEachValue(value -> biomes.add((RegistryEntry<Biome>) value));
        }
        biomes.retainAll(generator.getBiomeSource().getBiomes());
        if (biomes.isEmpty()) {
            return 0;
        }

        PlacedFeatureIndexer.IndexedFeatures stepFeatures = indexed.get(stepIndex);
        IntSet wanted = new IntArraySet();
        for (RegistryEntry<Biome> biome : biomes) {
            List<RegistryEntryList<PlacedFeature>> stepList =
                    generator.getGenerationSettings(biome).getFeatures();
            if (stepIndex >= stepList.size()) {
                continue;
            }
            for (RegistryEntry<PlacedFeature> placed : stepList.get(stepIndex)) {
                int mapped = stepFeatures.indexMapping().applyAsInt(placed.value());
                if (mapped >= 0 && mapped < stepFeatures.features().size()) {
                    wanted.add(mapped);
                }
            }
        }
        int[] indices = wanted.toIntArray();
        Arrays.sort(indices);

        // 矿物这类 feature 绕过 setBlock 直接改区段调色板，方块进去了但区块没标记保存、
        // 高度图不更新、客户端也收不到，已同步过的区块就会出现「服务端有矿、客户端看不见」。
        // 先拍快照，跑完把差异按正常路径写回去。
        List<SectionSnapshot> snapshots = snapshotAround(world, chunkPos);

        // 单区块预算。只重跑一个 step，但 feature 反复经过 ChunkSectionCache，比原版慢，
        // 给紧了会只跑完前几个——矿物按注册顺序排在后面，表现就是只出煤。
        long deadline = System.nanoTime() + 400_000_000L;
        int placed = 0;
        boolean outOfTime = false;
        for (int index : indices) {
            if (System.nanoTime() > deadline) {
                outOfTime = true;
                break;
            }
            PlacedFeature feature = (PlacedFeature) stepFeatures.features().get(index);
            random.setDecoratorSeed(populationSeed, index, stepIndex);
            try {
                if (feature.generate(world, generator, random, origin)) {
                    placed++;
                }
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("重生成「{}」失败（区块 {}）：{}",
                        feature, chunkPos, t.toString());
            }
        }
        if (outOfTime) {
            UndefMod.LOGGER.warn("重生成 {}（区块 {}）超时：跑了 {}/{} 个 feature，剩下的下个区块再说",
                    step, chunkPos, placed, indices.length);
        }
        syncChanges(world, snapshots);
        return placed;
    }

    /** 某个区块跑 feature 之前的方块快照 */
    private record SectionSnapshot(WorldChunk chunk, PalettedContainer<BlockState>[] containers) {
    }

    /** 给目标区块和它已经加载的邻居拍一份方块快照 */
    private static List<SectionSnapshot> snapshotAround(ServerWorld world, ChunkPos center) {
        List<SectionSnapshot> snapshots = new ArrayList<>(9);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = center.x + dx;
                int cz = center.z + dz;
                if ((dx != 0 || dz != 0) && !world.isChunkLoaded(cx, cz)) {
                    continue;
                }
                WorldChunk chunk = world.getChunk(cx, cz);
                ChunkSection[] sections = chunk.getSectionArray();
                PalettedContainer<BlockState>[] copy = new PalettedContainer[sections.length];
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i] != null) {
                        copy[i] = sections[i].getBlockStateContainer().copy();
                    }
                }
                snapshots.add(new SectionSnapshot(chunk, copy));
            }
        }
        return snapshots;
    }

    /** 把快照之后被改过的方块按正常路径重写一遍 */
    private static void syncChanges(ServerWorld world, List<SectionSnapshot> snapshots) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        for (SectionSnapshot snapshot : snapshots) {
            WorldChunk chunk = snapshot.chunk();
            ChunkSection[] sections = chunk.getSectionArray();
            PalettedContainer<BlockState>[] before = snapshot.containers();
            ChunkPos chunkPos = chunk.getPos();
            int bottomSection = chunk.getBottomSectionCoord();
            for (int i = 0; i < sections.length && i < before.length; i++) {
                ChunkSection now = sections[i];
                PalettedContainer<BlockState> old = before[i];
                if (now == null || old == null) {
                    continue;
                }
                int baseY = (bottomSection + i) << 4;
                for (int y = 0; y < 16; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState after = now.getBlockState(x, y, z);
                            BlockState was = old.get(x, y, z);
                            if (after == was) {
                                continue;
                            }
                            now.setBlockState(x, y, z, was, false);
                            pos.set(chunkPos.getStartX() + x, baseY + y, chunkPos.getStartZ() + z);
                            world.setBlockState(pos, after, Block.NOTIFY_LISTENERS);
                        }
                    }
                }
            }
        }
    }
}
