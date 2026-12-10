package cn.blockforge.generated.mod133be628;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.MinecraftClient;
import net.minecraft.nbt.NbtByte;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtInt;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.nbt.NbtString;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldProperties;
import net.minecraft.world.gen.WorldPresets;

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

/** 「转换世界」：把一个「无定义」存档复制成一个普通的原版存档 */
public final class UndefConvert {
    /** 本模组的「无定义」维度类型 id，level.dat 里就是靠它认出这个存档的 */
    public static final String DIMENSION_TYPE_ID = "mod_133be628:undefined";

    private UndefConvert() {
    }

    /** 能转换成的原版世界类型 */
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

    /** 转换结果：新存档的文件夹名，以及新旧两个世界的高度范围（用来告诉玩家哪里被截断了） */
    public record Result(String folder, int oldMinY, int oldHeight, int newMinY, int newHeight) {
        public boolean truncated() {
            if (this.oldMinY == Integer.MIN_VALUE || this.newMinY == Integer.MIN_VALUE) {
                return false;
            }
            return this.oldMinY < this.newMinY || this.oldMinY + this.oldHeight > this.newMinY + this.newHeight;
        }
    }

    /** 存档目录：客户端里就是 &lt;游戏目录&gt;/saves */
    public static Path savesDirectory() {
        return MinecraftClient.getInstance().getLevelStorage().getSavesDirectory();
    }

    public static boolean isUndefinedSave(String saveName) {
        if (saveName == null || saveName.isBlank()) {
            return false;
        }
        try {
            Path levelDat = savesDirectory().resolve(saveName).resolve("level.dat");
            if (!Files.isRegularFile(levelDat)) {
                return false;
            }
            return DIMENSION_TYPE_ID.equals(overworldType(readLevel(levelDat)));
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("读取存档「{}」的世界类型失败：{}", saveName, t.toString());
            return false;
        }
    }

    /** 开始转换。这个方法会做文件读写，别放在主线程上跑 */
    public static Result convert(String saveName, Target target, String suffix, IntConsumer progress)
            throws IOException {
        Path saves = savesDirectory();
        Path src = saves.resolve(saveName).normalize();
        if (!src.startsWith(saves) || !Files.isDirectory(src)) {
            throw new IOException("找不到存档文件夹：" + saveName);
        }
        NbtCompound original = readLevel(src.resolve("level.dat"));
        String oldType = overworldType(original);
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
            sanitizePlayerData(dst.resolve("playerdata"), newRange, chunks.surfaceY());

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

    /** 删掉一棵目录树（只在转换失败、清理自己的半截副本时用） */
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

    private static NbtCompound readLevel(Path levelDat) throws IOException {
        return NbtIo.readCompressed(levelDat, NbtSizeTracker.ofUnlimitedBytes());
    }

    private static String overworldType(NbtCompound root) {
        NbtCompound data = root.getCompoundOrEmpty("Data");
        NbtCompound settings = data.getCompoundOrEmpty("WorldGenSettings");
        NbtCompound dimensions = settings.getCompoundOrEmpty("dimensions");
        NbtCompound overworld = dimensions.getCompoundOrEmpty("minecraft:overworld");
        return overworld.getString("type", "");
    }

    /** 整个存档复制一份，跳过原版自己也跳的那几个临时文件 */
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

    /** 新存档的文件夹名：原来的名字 + 世界类型，重名就加编号 */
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

    /** 把新存档的 level.dat 改成原版世界类型 */
    private static void rewriteLevel(Path dst, Target target, String suffix, int[] newRange,
                                     Integer surfaceY) throws IOException {
        Path levelDat = dst.resolve("level.dat");
        NbtCompound root = readLevel(levelDat);
        NbtCompound data = root.getCompound("Data")
                .orElseThrow(() -> new IOException("level.dat 里没有 Data"));
        NbtCompound oldSettings = data.getCompound("WorldGenSettings")
                .orElseThrow(() -> new IOException("level.dat 里没有世界生成设置"));

        NbtCompound settings = new NbtCompound();
        settings.putLong("seed", oldSettings.getLong("seed", 0L));
        settings.putBoolean("generate_features", oldSettings.getBoolean("generate_features", true));
        settings.putBoolean("bonus_chest", oldSettings.getBoolean("bonus_chest", false));
        settings.put("dimensions", presetDimensions(target));
        checkSettings(settings);
        data.put("WorldGenSettings", settings);

        // 名字改一下，存档列表里能分出哪个是转换出来的。
        String oldName = data.getString("LevelName", "");
        String newName = oldName == null || oldName.isBlank()
                ? (suffix == null || suffix.isBlank() ? "转换世界" : suffix)
                : oldName + " · " + (suffix == null ? "" : suffix);
        data.putString("LevelName", newName.trim());

        // 刷怪打开。
        NbtCompound rules = data.getCompoundOrEmpty("GameRules");
        rules.putString("doMobSpawning", "true");
        data.put("GameRules", rules);

        // 再把「永久飞行」收回去。
        Optional<NbtCompound> player = data.getCompound("Player");
        if (player.isPresent()) {
            NbtCompound playerData = player.get();
            moveSpawnToPlayer(data, playerData, newRange, surfaceY);
            sanitizeAbilities(playerData);
            data.put("Player", playerData);
        } else if (newRange != null) {
            fixSpawnPoint(data, newRange, surfaceY);
        }

        root.put("Data", data);
        NbtIo.writeCompressed(root, levelDat);

        String check = overworldType(readLevel(levelDat));
        if (check.isBlank() || check.startsWith("mod_133be628:")) {
            throw new IOException("写好的存档里主世界类型还是 " + check);
        }
    }

    /** 写回去之前先自己检查一遍：种子在、三个维度都在、每个维度都有类型和生成器 */
    private static void checkSettings(NbtCompound settings) throws IOException {
        if (!settings.contains("seed")) {
            throw new IOException("新世界设置里没有种子");
        }
        NbtCompound dimensions = settings.getCompound("dimensions")
                .orElseThrow(() -> new IOException("新世界设置里没有维度"));
        for (String key : new String[]{"minecraft:overworld", "minecraft:the_nether", "minecraft:the_end"}) {
            NbtCompound dimension = dimensions.getCompound(key)
                    .orElseThrow(() -> new IOException("新世界设置里少了 " + key));
            if (dimension.getString("type", "").isBlank()) {
                throw new IOException(key + " 没有维度类型");
            }
            if (!dimension.contains("generator")) {
                throw new IOException(key + " 没有地形生成器");
            }
        }
    }

    /** 把世界出生点挪到玩家存档里的位置：他原来站的地方肯定是实的 */
    private static void moveSpawnToPlayer(NbtCompound data, NbtCompound player, int[] newRange,
                                          Integer surfaceY) {
        try {
            NbtList pos = player.getList("Pos").orElse(null);
            if (pos == null || pos.size() < 3) {
                return;
            }
            double x = pos.getDouble(0, 0.0);
            double y = pos.getDouble(1, 0.0);
            double z = pos.getDouble(2, 0.0);
            if (newRange != null) {
                double stand = standY(newRange[0], newRange[1], y, surfaceY);
                if (stand != y) {
                    // 玩家自己也挪到新的地面上，不然一进游戏还在世界底部往下掉。
                    y = stand;
                    NbtList moved = new NbtList();
                    moved.add(NbtDouble.of(x));
                    moved.add(NbtDouble.of(y));
                    moved.add(NbtDouble.of(z));
                    player.put("Pos", moved);
                }
            }
            BlockPos spawn = BlockPos.ofFloored(x, y, z);
            data.put("spawn", WorldProperties.SpawnPoint.CODEC,
                    WorldProperties.SpawnPoint.create(World.OVERWORLD, spawn, 0.0f, 0.0f));
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("挪动转换后存档的出生点失败（不影响打开）：{}", t.toString());
        }
    }

    /** 玩家该站的高度：在新世界范围内就不动，太低就抬到脚下那列地表，没数据就放世界顶上。 */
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

    /** 世界出生点也可能落在世界底部（无定义的底在 -2032），原版世界里没这个高度，复活会掉虚空。 */
    private static void fixSpawnPoint(NbtCompound data, int[] newRange, Integer surfaceY) {
        try {
            Optional<WorldProperties.SpawnPoint> spawn =
                    data.get("spawn", WorldProperties.SpawnPoint.CODEC);
            if (spawn.isEmpty()) {
                return;
            }
            BlockPos pos = spawn.get().getPos();
            double stand = standY(newRange[0], newRange[1], pos.getY(), surfaceY);
            if (stand == pos.getY()) {
                return;
            }
            data.put("spawn", WorldProperties.SpawnPoint.CODEC,
                    WorldProperties.SpawnPoint.create(World.OVERWORLD,
                            BlockPos.ofFloored(pos.getX(), stand, pos.getZ()), 0.0f, 0.0f));
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("修正转换后存档的出生点失败（不影响打开）：{}", t.toString());
        }
    }

    /** 收回「永久飞行」：生存/冒险模式的玩家飞行能力关掉，创造和旁观本来就该能飞 */
    private static void sanitizeAbilities(NbtCompound playerData) {
        int gameMode = playerData.getInt("playerGameType", 0);
        if (gameMode == 1 || gameMode == 3) {
            return;
        }
        NbtCompound abilities = playerData.getCompoundOrEmpty("abilities");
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
                NbtCompound root = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
                NbtCompound data = root.getCompoundOrEmpty("Data");
                if (data.isEmpty()) {
                    continue;
                }
                sanitizeAbilities(data);
                if (newRange != null) {
                    liftPlayer(data, newRange, surfaceY);
                }
                root.put("Data", data);
                NbtIo.writeCompressed(root, file);
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("改写玩家数据 {} 失败（不影响打开）：{}",
                        file.getFileName(), t.toString());
            }
        }
    }

    /** 玩家数据里的 Pos：出了新世界高度范围就抬到地面上 */
    private static void liftPlayer(NbtCompound data, int[] newRange, Integer surfaceY) {
        try {
            NbtList pos = data.getList("Pos").orElse(null);
            if (pos == null || pos.size() < 3) {
                return;
            }
            double x = pos.getDouble(0, 0.0);
            double y = pos.getDouble(1, 0.0);
            double z = pos.getDouble(2, 0.0);
            double stand = standY(newRange[0], newRange[1], y, surfaceY);
            if (stand == y) {
                return;
            }
            NbtList moved = new NbtList();
            moved.add(NbtDouble.of(x));
            moved.add(NbtDouble.of(stand));
            moved.add(NbtDouble.of(z));
            data.put("Pos", moved);
        } catch (Throwable t) {
            UndefMod.LOGGER.warn("挪动玩家位置失败（不影响打开）：{}", t.toString());
        }
    }

    private static BlockPos hostPlayerPos(NbtCompound level) {
        NbtCompound data = level.getCompoundOrEmpty("Data");
        NbtList pos = data.getCompoundOrEmpty("Player").getListOrEmpty("Pos");
        if (pos.size() >= 3) {
            return BlockPos.ofFloored(pos.getDouble(0, 0.0), pos.getDouble(1, 0.0), pos.getDouble(2, 0.0));
        }
        return data.get("spawn", WorldProperties.SpawnPoint.CODEC)
                .map(WorldProperties.SpawnPoint::getPos)
                .orElse(BlockPos.ORIGIN);
    }

    private static NbtElement presetDimensions(Target target) throws IOException {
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
            Optional<net.minecraft.resource.Resource> resource =
                    MinecraftClient.getInstance().getResourceManager().getResource(Identifier.of("minecraft", path));
            if (resource.isEmpty()) {
                return null;
            }
            try (InputStream in = resource.get().getInputStream()) {
                return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8))
                        .getAsJsonObject();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** 直接从游戏自带的数据文件读 json */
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

    /** 读某个维度类型的高度范围：[min_y, height]，读不到返回 null */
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

    /** JSON 转 NBT：世界预设里只有对象、数组、字符串、数字和布尔，够用 */
    private static NbtElement toNbt(JsonElement element) throws IOException {
        if (element == null || element.isJsonNull()) {
            return NbtString.of("");
        }
        if (element.isJsonObject()) {
            NbtCompound compound = new NbtCompound();
            for (Map.Entry<String, JsonElement> entry : element.getAsJsonObject().entrySet()) {
                compound.put(entry.getKey(), toNbt(entry.getValue()));
            }
            return compound;
        }
        if (element.isJsonArray()) {
            NbtList list = new NbtList();
            for (JsonElement item : element.getAsJsonArray()) {
                list.add(toNbt(item));
            }
            return list;
        }
        if (element.getAsJsonPrimitive().isBoolean()) {
            return NbtByte.of(element.getAsBoolean());
        }
        if (element.getAsJsonPrimitive().isNumber()) {
            double value = element.getAsDouble();
            if (value == Math.rint(value) && Math.abs(value) < 2_147_483_647.0) {
                return NbtInt.of((int) value);
            }
            return NbtDouble.of(value);
        }
        return NbtString.of(element.getAsString());
    }
}
