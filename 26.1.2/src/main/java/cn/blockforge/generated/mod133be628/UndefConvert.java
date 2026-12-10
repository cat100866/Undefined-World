package cn.blockforge.generated.mod133be628;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

public final class UndefConvert {
    public static final String DIMENSION_TYPE_ID = "mod_133be628:undefined";

    // 26.x 起世界生成设置和游戏规则都在 data/ 下，不在 level.dat 里。
    private static final String WORLD_GEN_PATH = "data/minecraft/world_gen_settings.dat";
    private static final String GAME_RULES_PATH = "data/minecraft/game_rules.dat";

    private UndefConvert() {
    }

    public enum Target {
        NORMAL("normal"),
        FLAT("flat"),
        AMPLIFIED("amplified"),
        LARGE_BIOMES("large_biomes");

        private final String id;

        Target(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public String translationKey() {
            return "screen.mod_133be628.convert_type_" + id;
        }

        public static Target byId(String id) {
            if (id != null) {
                for (Target target : values()) {
                    if (target.id.equals(id)) {
                        return target;
                    }
                }
            }
            return null;
        }
    }

    public record Result(String folder, int oldMinY, int oldHeight, int newMinY, int newHeight) {
        public boolean truncated() {
            if (this.oldMinY == Integer.MIN_VALUE || this.newMinY == Integer.MIN_VALUE) {
                return false;
            }
            return this.oldMinY < this.newMinY || this.oldMinY + this.oldHeight > this.newMinY + this.newHeight;
        }
    }

    public static Path savesDirectory() {
        return Minecraft.getInstance().getLevelSource().getBaseDir();
    }

    public static boolean isUndefinedSave(String saveName) {
        if (saveName == null || saveName.isBlank()) {
            return false;
        }
        Path dir = savesDirectory().resolve(saveName);
        try {
            if (!Files.isRegularFile(dir.resolve("level.dat"))) {
                return false;
            }
            return DIMENSION_TYPE_ID.equals(overworldType(settingsRoot(dir)));
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("读取存档「{}」的世界类型失败：{}", saveName, t.toString());
            return false;
        }
    }

    public static Result convert(String saveName, Target target, String suffix, IntConsumer progress)
            throws IOException {
        Path saves = savesDirectory();
        Path src = saves.resolve(saveName).normalize();
        if (!src.startsWith(saves) || !Files.isDirectory(src)) {
            throw new IOException("找不到存档文件夹：" + saveName);
        }
        CompoundTag original = readLevel(src.resolve("level.dat"));
        String oldType = overworldType(settingsRoot(src));
        if (!DIMENSION_TYPE_ID.equals(oldType)) {
            throw new IOException("这个存档不是无定义世界（主世界类型是 " + oldType + "）");
        }

        int[] oldRange = dimensionTypeRange(oldType);
        int[] newRange = dimensionTypeRange(overworldTypeOfPreset(target));
        BlockPos playerPos = hostPlayerPos(original);

        String folder = uniqueFolder(saves, saveName, target);
        Path dst = saves.resolve(folder);
        boolean ok = false;
        UndefChunkFix.Outcome chunks = UndefChunkFix.Outcome.NONE;
        try {
            progress.accept(2);
            copyTree(src, dst, progress);
            progress.accept(55);

            chunks = UndefChunkFix.rewrite(dst,
                    oldRange == null ? Integer.MIN_VALUE : oldRange[0],
                    oldRange == null ? Integer.MIN_VALUE : oldRange[1],
                    newRange == null ? Integer.MIN_VALUE : newRange[0],
                    newRange == null ? Integer.MIN_VALUE : newRange[1],
                    playerPos.getX(), playerPos.getZ(), progress);
            progress.accept(86);
            rewriteLevel(dst, target, suffix, newRange, chunks.surfaceY());
            progress.accept(94);
            sanitizePlayerData(dst.resolve("players"), newRange, chunks.surfaceY());

            try {
                Files.deleteIfExists(dst.resolve("undefined_world.json"));
            } catch (IOException e) {
                UndefMod.LOGGER.warn("删除转换后存档里的模组设置失败（不影响游玩）：{}", e.toString());
            }
            progress.accept(100);
            ok = true;
        } finally {
            if (!ok) {
                // 转换没成功就把这个半截的复制文件夹删掉，别在存档列表里留个坏的。
                deleteTree(dst);
            }
        }
        UndefMod.LOGGER.info("转换存档 {}：改写了 {} 个区块，玩家那一列的地表是 {}",
                folder, chunks.chunks(), chunks.surfaceY());

        return new Result(folder,
                oldRange == null ? Integer.MIN_VALUE : oldRange[0],
                oldRange == null ? Integer.MIN_VALUE : oldRange[1],
                newRange == null ? Integer.MIN_VALUE : newRange[0],
                newRange == null ? Integer.MIN_VALUE : newRange[1]);
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = new ArrayList<>(walk.toList());
            paths.sort(Comparator.reverseOrder());
            for (Path path : paths) {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // 删不掉就算了，反正已经报错给玩家了。
                }
            }
        } catch (IOException e) {
            UndefMod.LOGGER.warn("清理没转换完的存档文件夹失败：{}", e.toString());
        }
    }

    private static CompoundTag readLevel(Path levelDat) throws IOException {
        return NbtIo.readCompressed(levelDat, NbtAccounter.unlimitedHeap());
    }

    private static CompoundTag settingsRoot(Path saveDir) throws IOException {
        Path file = saveDir.resolve(WORLD_GEN_PATH);
        if (Files.isRegularFile(file)) {
            return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        }
        CompoundTag level = readLevel(saveDir.resolve("level.dat"));
        CompoundTag old = level.getCompoundOrEmpty("Data").getCompound("WorldGenSettings").orElse(null);
        CompoundTag root = new CompoundTag();
        if (old != null) {
            root.put("data", old);
        }
        return root;
    }

    private static String overworldType(CompoundTag settings) {
        CompoundTag dimensions = settings.getCompoundOrEmpty("data").getCompoundOrEmpty("dimensions");
        CompoundTag overworld = dimensions.getCompoundOrEmpty("minecraft:overworld");
        return overworld.getStringOr("type", "");
    }

    private static void copyTree(Path src, Path dst, IntConsumer progress) throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(src)) {
            files = new ArrayList<>(walk.filter(Files::isRegularFile).toList());
        }
        files.sort(Comparator.comparing(Path::toString));
        Files.createDirectories(dst);
        int done = 0;
        for (Path file : files) {
            Path relative = src.relativize(file);
            String name = relative.toString();
            if (name.endsWith("session.lock") || name.endsWith("undefined_world.json")) {
                continue;
            }
            // 只复制存档里该有的东西，别把外面的路径带进来。
            if (name.contains("..")) {
                continue;
            }
            Path out = dst.resolve(relative);
            Path parent = out.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.copy(file, out, StandardCopyOption.REPLACE_EXISTING);
            done++;
            // 复制大存档时也让进度条动起来。
            progress.accept(2 + (int) (60.0 * done / Math.max(1, files.size())));
        }
    }

    private static String uniqueFolder(Path saves, String base, Target target) {
        String clean = base == null ? "" : base.replaceAll("[^a-zA-Z0-9_\\-]", "_");
        if (clean.isBlank()) {
            clean = "undefined";
        }
        String root = clean + "_" + target.id();
        String name = root;
        int index = 2;
        while (Files.exists(saves.resolve(name))) {
            name = root + "_" + index;
            index++;
            if (index > 999) {
                break;
            }
        }
        return name;
    }

    private static void rewriteLevel(Path dst, Target target, String suffix, int[] newRange,
                                     Integer surfaceY) throws IOException {
        Path levelDat = dst.resolve("level.dat");
        CompoundTag root = readLevel(levelDat);
        CompoundTag data = root.getCompound("Data")
                .orElseThrow(() -> new IOException("level.dat 里没有 Data"));

        Path genFile = dst.resolve(WORLD_GEN_PATH);
        if (Files.isRegularFile(genFile)) {
            CompoundTag gen = NbtIo.readCompressed(genFile, NbtAccounter.unlimitedHeap());
            gen.put("data", freshSettings(gen.getCompoundOrEmpty("data"), target));
            NbtIo.writeCompressed(gen, genFile);
        } else {
            CompoundTag old = data.getCompound("WorldGenSettings")
                    .orElseThrow(() -> new IOException("level.dat 里没有世界生成设置"));
            data.put("WorldGenSettings", freshSettings(old, target));
        }

        // 名字改一下，存档列表里能分出哪个是转换出来的。
        String oldName = data.getStringOr("LevelName", "");
        String newName = oldName == null || oldName.isBlank()
                ? (suffix == null || suffix.isBlank() ? "转换世界" : suffix)
                : oldName + " · " + (suffix == null ? "" : suffix);
        data.putString("LevelName", newName.trim());

        enableSpawning(dst, data);

        // 再把「永久飞行」收回去。
        Optional<CompoundTag> player = data.getCompound("Player");
        if (player.isPresent()) {
            CompoundTag playerData = player.get();
            moveSpawnToPlayer(data, playerData, newRange, surfaceY);
            sanitizeAbilities(playerData);
            data.put("Player", playerData);
        } else if (newRange != null) {
            fixSpawnPoint(data, newRange, surfaceY);
        }

        root.put("Data", data);
        NbtIo.writeCompressed(root, levelDat);

        String check = overworldType(settingsRoot(dst));
        if (check.isBlank() || check.startsWith("mod_133be628:")) {
            throw new IOException("写好的存档里主世界类型还是 " + check);
        }
    }

    private static CompoundTag freshSettings(CompoundTag old, Target target) throws IOException {
        CompoundTag fresh = new CompoundTag();
        fresh.putLong("seed", old.getLongOr("seed", 0L));
        fresh.putBoolean("generate_structures",
                old.getBooleanOr("generate_structures", old.getBooleanOr("generate_features", true)));
        fresh.putBoolean("bonus_chest", old.getBooleanOr("bonus_chest", false));
        fresh.put("dimensions", presetDimensions(target));
        checkSettings(fresh);
        return fresh;
    }

    private static void enableSpawning(Path dst, CompoundTag data) throws IOException {
        Path file = dst.resolve(GAME_RULES_PATH);
        if (!Files.isRegularFile(file)) {
            CompoundTag rules = data.getCompoundOrEmpty("GameRules");
            rules.putString("doMobSpawning", "true");
            data.put("GameRules", rules);
            return;
        }
        CompoundTag rules = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
        CompoundTag values = rules.getCompoundOrEmpty("data");
        // 26.x 把 doMobSpawning 拆成了「生物」和「敌对生物」两条。
        values.putBoolean("minecraft:spawn_mobs", true);
        values.putBoolean("minecraft:spawn_monsters", true);
        rules.put("data", values);
        NbtIo.writeCompressed(rules, file);
    }

    private static void checkSettings(CompoundTag settings) throws IOException {
        if (!settings.contains("seed")) {
            throw new IOException("新世界设置里没有种子");
        }
        CompoundTag dimensions = settings.getCompound("dimensions")
                .orElseThrow(() -> new IOException("新世界设置里没有维度"));
        for (String key : new String[]{"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"}) {
            CompoundTag dimension = dimensions.getCompound(key)
                    .orElseThrow(() -> new IOException("新世界设置里少了 " + key));
            if (dimension.getStringOr("type", "").isBlank()) {
                throw new IOException(key + " 没有维度类型");
            }
            if (!dimension.contains("generator")) {
                throw new IOException(key + " 没有地形生成器");
            }
        }
    }

    private static void moveSpawnToPlayer(CompoundTag data, CompoundTag player, int[] newRange,
                                          Integer surfaceY) {
        try {
            ListTag pos = player.getList("Pos").orElse(null);
            if (pos == null || pos.size() < 3) {
                return;
            }
            double x = pos.getDoubleOr(0, 0.0);
            double y = pos.getDoubleOr(1, 0.0);
            double z = pos.getDoubleOr(2, 0.0);
            if (newRange != null) {
                double stand = standY(newRange[0], newRange[1], y, surfaceY);
                if (stand != y) {
                    // 玩家自己也挪到新的地面上，不然一进游戏还在世界底部往下掉。
                    y = stand;
                    ListTag moved = new ListTag();
                    moved.add(DoubleTag.valueOf(x));
                    moved.add(DoubleTag.valueOf(y));
                    moved.add(DoubleTag.valueOf(z));
                    player.put("Pos", moved);
                }
            }
            BlockPos spawn = BlockPos.containing(x, y, z);
            data.store("spawn", LevelData.RespawnData.CODEC,
                    LevelData.RespawnData.of(Level.OVERWORLD, spawn, 0.0f, 0.0f));
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("挪动转换后存档的出生点失败（不影响打开）：{}", t.toString());
        }
    }

    private static double standY(int newMinY, int newHeight, double oldY, Integer surfaceY) {
        int top = newMinY + newHeight - 1;
        int floor = newMinY + 1;
        int wanted = (int) Math.floor(oldY);
        if (wanted >= floor && wanted <= top - 1) {
            return oldY;
        }
        if (surfaceY == null) {
            return top - 2;
        }
        return Math.max(floor, Math.min(top - 1, surfaceY));
    }

    private static void fixSpawnPoint(CompoundTag data, int[] newRange, Integer surfaceY) {
        try {
            Optional<LevelData.RespawnData> spawn =
                    data.read("spawn", LevelData.RespawnData.CODEC);
            if (spawn.isEmpty()) {
                return;
            }
            BlockPos pos = spawn.get().pos();
            double stand = standY(newRange[0], newRange[1], pos.getY(), surfaceY);
            if (stand == pos.getY()) {
                return;
            }
            data.store("spawn", LevelData.RespawnData.CODEC,
                    LevelData.RespawnData.of(Level.OVERWORLD,
                            BlockPos.containing(pos.getX(), stand, pos.getZ()), 0.0f, 0.0f));
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("修正转换后存档的出生点失败（不影响打开）：{}", t.toString());
        }
    }

    private static void sanitizeAbilities(CompoundTag playerData) {
        int gameMode = playerData.getIntOr("playerGameType", 0);
        if (gameMode == 1 || gameMode == 3) {
            return;
        }
        CompoundTag abilities = playerData.getCompoundOrEmpty("abilities");
        abilities.putBoolean("mayfly", false);
        abilities.putBoolean("flying", false);
        playerData.put("abilities", abilities);
    }

    private static void sanitizePlayerData(Path playerDataDir, int[] newRange, Integer surfaceY) {
        if (!Files.isDirectory(playerDataDir)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> list = Files.list(playerDataDir)) {
            files = list.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".dat"))
                    .toList();
        } catch (IOException e) {
            UndefMod.LOGGER.warn("读取玩家数据失败（不影响打开）：{}", e.toString());
            return;
        }
        for (Path file : files) {
            try {
                CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
                Optional<CompoundTag> wrapped = root.getCompound("Data");
                CompoundTag data = wrapped.orElse(root);
                if (data.isEmpty()) {
                    continue;
                }
                sanitizeAbilities(data);
                if (newRange != null) {
                    liftPlayer(data, newRange, surfaceY);
                }
                if (wrapped.isPresent()) {
                    root.put("Data", data);
                }
                NbtIo.writeCompressed(root, file);
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("改写玩家数据 {} 失败（不影响打开）：{}",
                        file.getFileName(), t.toString());
            }
        }
    }

    private static void liftPlayer(CompoundTag data, int[] newRange, Integer surfaceY) {
        try {
            ListTag pos = data.getList("Pos").orElse(null);
            if (pos == null || pos.size() < 3) {
                return;
            }
            double x = pos.getDoubleOr(0, 0.0);
            double y = pos.getDoubleOr(1, 0.0);
            double z = pos.getDoubleOr(2, 0.0);
            double stand = standY(newRange[0], newRange[1], y, surfaceY);
            if (stand == y) {
                return;
            }
            ListTag moved = new ListTag();
            moved.add(DoubleTag.valueOf(x));
            moved.add(DoubleTag.valueOf(stand));
            moved.add(DoubleTag.valueOf(z));
            data.put("Pos", moved);
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("挪动玩家位置失败（不影响打开）：{}", t.toString());
        }
    }

    private static BlockPos hostPlayerPos(CompoundTag level) {
        CompoundTag data = level.getCompoundOrEmpty("Data");
        ListTag pos = data.getCompoundOrEmpty("Player").getListOrEmpty("Pos");
        if (pos.size() >= 3) {
            return BlockPos.containing(pos.getDoubleOr(0, 0.0), pos.getDoubleOr(1, 0.0), pos.getDoubleOr(2, 0.0));
        }
        return data.read("spawn", LevelData.RespawnData.CODEC)
                .map(LevelData.RespawnData::pos)
                .orElse(BlockPos.ZERO);
    }

    private static Tag presetDimensions(Target target) throws IOException {
        JsonObject json = presetJson(target);
        JsonElement dimensions = json.get("dimensions");
        if (dimensions == null || !dimensions.isJsonObject()) {
            throw new IOException("世界预设 " + target.id() + " 里没有 dimensions");
        }
        return toNbt(dimensions);
    }

    private static String overworldTypeOfPreset(Target target) {
        try {
            JsonObject json = presetJson(target);
            JsonObject dimensions = json.getAsJsonObject("dimensions");
            if (dimensions == null) {
                return "";
            }
            JsonObject overworld = dimensions.getAsJsonObject("minecraft:overworld");
            if (overworld == null || !overworld.has("type")) {
                return "";
            }
            return overworld.get("type").getAsString();
        } catch (Throwable t) {
            return "";
        }
    }

    private static JsonObject presetJson(Target target) throws IOException {
        JsonObject fromPacks = readJsonFromResourceManager("worldgen/world_preset/" + target.id() + ".json");
        if (fromPacks != null) {
            return fromPacks;
        }
        JsonObject fromJar = readJsonFromClasspath("minecraft", "worldgen/world_preset/" + target.id() + ".json");
        if (fromJar == null) {
            throw new IOException("找不到原版世界预设 " + target.id());
        }
        return fromJar;
    }

    private static JsonObject readJsonFromResourceManager(String path) {
        try {
            Optional<net.minecraft.server.packs.resources.Resource> resource =
                    Minecraft.getInstance().getResourceManager().getResource(Identifier.fromNamespaceAndPath("minecraft", path));
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().open()) {
                return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    private static JsonObject readJsonFromClasspath(String namespace, String path) {
        String full = "/data/" + namespace + "/" + path;
        try (InputStream in = WorldPresets.class.getResourceAsStream(full)) {
            if (in == null) {
                return null;
            }
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                    .getAsJsonObject();
        } catch (Throwable t) {
            return null;
        }
    }

    private static int[] dimensionTypeRange(String dimensionTypeId) {
        try {
            Identifier id = Identifier.tryParse(dimensionTypeId == null ? "" : dimensionTypeId);
            if (id == null) {
                return null;
            }
            JsonObject json = readJsonFromClasspath(id.getNamespace(),
                    "dimension_type/" + id.getPath() + ".json");
            if (json == null) {
                return null;
            }
            int minY = json.has("min_y") ? json.get("min_y").getAsInt() : 0;
            int height = json.has("height") ? json.get("height").getAsInt() : 256;
            return new int[]{minY, height};
        } catch (Throwable t) {
            return null;
        }
    }

    private static Tag toNbt(JsonElement element) throws IOException {
        if (element == null || element.isJsonNull()) {
            return StringTag.valueOf("");
        }
        if (element.isJsonObject()) {
            CompoundTag compound = new CompoundTag();
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                compound.put(entry.getKey(), toNbt(entry.getValue()));
            }
            return compound;
        }
        if (element.isJsonArray()) {
            ListTag list = new ListTag();
            for (JsonElement item : element.getAsJsonArray()) {
                list.add(toNbt(item));
            }
            return list;
        }
        if (element.getAsJsonPrimitive().isBoolean()) {
            return ByteTag.valueOf(element.getAsBoolean());
        }
        if (element.getAsJsonPrimitive().isNumber()) {
            double value = element.getAsDouble();
            if (value == Math.rint(value) && Math.abs(value) < 2_147_483_647.0) {
                return IntTag.valueOf((int) value);
            }
            return DoubleTag.valueOf(value);
        }
        return StringTag.valueOf(element.getAsString());
    }
}
