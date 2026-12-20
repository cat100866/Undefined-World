package cn.blockforge.generated.mod133be628;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.storage.RegionFile;
import net.minecraft.world.level.chunk.storage.RegionStorageInfo;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class UndefChunkFix {
    private static final Pattern REGION_NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    private static final int COLUMNS = 256;

    record Outcome(int chunks, Integer surfaceY) {
        static final Outcome NONE = new Outcome(0, null);
    }

    private UndefChunkFix() {
    }

    static Outcome rewrite(Path saveDir, int oldMinY, int oldHeight, int newMinY, int newHeight,
                           int playerX, int playerZ, IntConsumer progress) throws IOException {
        if (oldMinY == Integer.MIN_VALUE || newMinY == Integer.MIN_VALUE) {
            return Outcome.NONE;
        }
        if (oldMinY == newMinY && oldHeight == newHeight) {
            // 高度范围一样，原样就是对的，不用动。
            return Outcome.NONE;
        }
        Path regionDir = saveDir.resolve("dimensions/minecraft/overworld/region");
        if (!Files.isDirectory(regionDir)) {
            regionDir = saveDir.resolve("region");
        }
        if (!Files.isDirectory(regionDir)) {
            return Outcome.NONE;
        }

        List<Path> files = new ArrayList<>();
        try (Stream<Path> list = Files.list(regionDir)) {
            list.filter(Files::isRegularFile)
                    .filter(path -> REGION_NAME.matcher(path.getFileName().toString()).matches())
                    .forEach(files::add);
        }
        files.sort(Comparator.comparing(path -> path.getFileName().toString()));
        if (files.isEmpty()) {
            return Outcome.NONE;
        }

        Path fileName = saveDir.getFileName();
        String levelName = fileName == null ? "converted" : fileName.toString();
        RegionStorageInfo key = new RegionStorageInfo(levelName, Level.OVERWORLD, "chunk");

        int total = 0;
        int cleared = 0;
        Integer surfaceY = null;
        for (int index = 0; index < files.size(); index++) {
            Path file = files.get(index);
            Matcher matcher = REGION_NAME.matcher(file.getFileName().toString());
            if (!matcher.matches()) {
                continue;
            }
            int regionX = Integer.parseInt(matcher.group(1));
            int regionZ = Integer.parseInt(matcher.group(2));
            int fixed = 0;
            try (RegionFile region = new RegionFile(key, file, regionDir, false)) {
                for (int dz = 0; dz < 32; dz++) {
                    for (int dx = 0; dx < 32; dx++) {
                        ChunkPos pos = new ChunkPos(regionX * 32 + dx, regionZ * 32 + dz);
                        if (!region.hasChunk(pos)) {
                            continue;
                        }
                        CompoundTag chunk = read(region, pos);
                        if (chunk == null) {
                            continue;
                        }
                        // 空区块留在盘上，新世界就不会去生成那块地形，玩家看到的是个洞。
                        // 玩家脚下那块留着，不然出生点的高度就得靠猜。
                        if (isEmpty(chunk, newMinY, newHeight)
                                && !(pos.x() == (playerX >> 4) && pos.z() == (playerZ >> 4))) {
                            region.clear(pos);
                            cleared++;
                            continue;
                        }
                        Integer surface;
                        try {
                            surface = convertChunk(chunk, oldMinY, oldHeight, newMinY, newHeight, playerX, playerZ);
                        } catch (RuntimeException e) {
                            UndefMod.LOGGER.warn("转换区块 {} 失败，跳过（进游戏后这块会重新生成）：{}",
                                    pos, e.toString());
                            continue;
                        }
                        if (surface != null) {
                            surfaceY = surface;
                        }
                        try (DataOutputStream out = region.getChunkDataOutputStream(pos)) {
                            NbtIo.write(chunk, out);
                        }
                        fixed++;
                    }
                }
                region.flush();
            } catch (IOException e) {
                // 一整个 region 文件读不了，不影响别的文件：记一笔接着来。
                UndefMod.LOGGER.warn("转换区块文件 {} 失败（跳过）：{}", file.getFileName(), e.toString());
            }
            total += fixed;
            progress.accept(55 + (int) (30.0 * (index + 1) / files.size()));
        }
        if (cleared > 0) {
            UndefMod.LOGGER.info("转换时删掉 {} 个空区块，这些位置会按新世界重新生成", cleared);
        }
        return new Outcome(total, surfaceY);
    }

    private static boolean isEmpty(CompoundTag root, int newMinY, int newHeight) {
        CompoundTag data = root.getCompound("Level").orElse(root);
        int maxY = newMinY + newHeight - 1;
        int bottom = Math.floorDiv(newMinY, 16);
        int top = Math.floorDiv(maxY, 16);
        for (Tag element : data.getListOrEmpty("sections")) {
            if (!(element instanceof CompoundTag section)) {
                continue;
            }
            int y = section.getByteOr("Y", (byte) 0);
            if (y < bottom || y > top) {
                continue;
            }
            ListTag palette = section.getCompoundOrEmpty("block_states").getListOrEmpty("palette");
            if (palette.isEmpty()) {
                continue;
            }
            if (palette.size() > 1 || !isAir(palette.getCompoundOrEmpty(0))) {
                return false;
            }
        }
        return !anyAt(data.getListOrEmpty("block_entities"), newMinY, maxY)
                && !anyAt(data.getListOrEmpty("block_ticks"), newMinY, maxY)
                && !anyAt(data.getListOrEmpty("fluid_ticks"), newMinY, maxY)
                && !anyEntityAt(data.getListOrEmpty("entities"), newMinY, maxY);
    }

    private static boolean anyAt(ListTag list, int minY, int maxY) {
        for (Tag element : list) {
            if (element instanceof CompoundTag entry) {
                int y = entry.getIntOr("y", 0);
                if (y >= minY && y <= maxY) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean anyEntityAt(ListTag list, int minY, int maxY) {
        for (Tag element : list) {
            if (!(element instanceof CompoundTag entry)) {
                continue;
            }
            ListTag pos = entry.getListOrEmpty("Pos");
            double y = pos.size() >= 3 ? pos.getDoubleOr(1, 0.0) : 0.0;
            if (y >= minY && y <= maxY) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAir(CompoundTag entry) {
        return "minecraft:air".equals(entry.getStringOr("Name", ""));
    }

    private static CompoundTag read(RegionFile region, ChunkPos pos) {
        try {
            DataInputStream in = region.getChunkDataInputStream(pos);
            if (in == null) {
                return null;
            }
            try (DataInputStream stream = in) {
                return NbtIo.read(stream, NbtAccounter.unlimitedHeap());
            }
        } catch (IOException | RuntimeException e) {
            UndefMod.LOGGER.warn("读取区块 {} 失败（跳过）：{}", pos, e.toString());
            return null;
        }
    }

    private static Integer convertChunk(CompoundTag root, int oldMinY, int oldHeight,
                                        int newMinY, int newHeight, int playerX, int playerZ) {
        CompoundTag data = root.getCompound("Level").orElse(root);

        int oldBottom = Math.floorDiv(oldMinY, 16);
        int newBottom = Math.floorDiv(newMinY, 16);
        int newTop = Math.floorDiv(newMinY + newHeight - 1, 16);
        int newMaxY = newMinY + newHeight - 1;

        ListTag sections = data.getListOrEmpty("sections");
        ListTag keptSections = new ListTag();
        for (Tag element : sections) {
            if (!(element instanceof CompoundTag section)) {
                continue;
            }
            int y = section.getByteOr("Y", (byte) 0);
            if (y >= newBottom && y <= newTop) {
                keptSections.add(section);
            }
        }
        data.put("sections", keptSections);

        // 2）高度图：同一个地表，底不一样了，存的值要跟着平移。
        long[] surface = shiftHeightmaps(data, oldMinY, oldHeight, newMinY, newHeight);

        // 3）后处理表：按「第几段」编号，段号整体平移。
        shiftPostProcessing(data, oldBottom, newBottom, newTop);

        // 4）方块实体、计划刻、实体：y 跑出新世界的就不要了。
        filterByY(data, "block_entities", newMinY, newMaxY);
        filterByY(data, "block_ticks", newMinY, newMaxY);
        filterByY(data, "fluid_ticks", newMinY, newMaxY);
        filterEntities(data, newMinY, newMaxY);

        data.remove("blending_data");
        data.remove("below_zero_retrogen");
        data.remove("carving_mask");
        data.putInt("yPos", newBottom);

        // 6）顺手记下玩家脚下那块的地表，出生点要用。
        if (data.getIntOr("xPos", Integer.MIN_VALUE) == (playerX >> 4)
                && data.getIntOr("zPos", Integer.MIN_VALUE) == (playerZ >> 4)
                && surface != null) {
            int bits = bitsFor(newHeight);
            int index = (playerX & 15) + (playerZ & 15) * 16;
            int value = readBits(surface, bits, index);
            if (value > 0) {
                return Math.min(value + newMinY, newMaxY - 1);
            }
        }
        return null;
    }

    private static long[] shiftHeightmaps(CompoundTag data, int oldMinY, int oldHeight,
                                          int newMinY, int newHeight) {
        Optional<CompoundTag> optional = data.getCompound("Heightmaps");
        if (optional.isEmpty()) {
            return null;
        }
        CompoundTag heightmaps = optional.get();
        int oldBits = bitsFor(oldHeight);
        int newBits = bitsFor(newHeight);
        long[] result = null;
        for (String key : new ArrayList<>(heightmaps.keySet())) {
            Optional<long[]> stored = heightmaps.getLongArray(key);
            if (stored.isEmpty()) {
                continue;
            }
            long[] raw = stored.get();
            if (raw.length != wordsFor(oldBits)) {
                heightmaps.remove(key);
                continue;
            }
            int shift = oldMinY - newMinY;
            int max = newHeight;
            long[] fixed = new long[wordsFor(newBits)];
            for (int i = 0; i < COLUMNS; i++) {
                int value = readBits(raw, oldBits, i) + shift;
                if (value < 0) {
                    value = 0;
                } else if (value > max) {
                    value = max;
                }
                writeBits(fixed, newBits, i, value);
            }
            heightmaps.putLongArray(key, fixed);
            if ("WORLD_SURFACE".equals(key)) {
                result = fixed;
            }
        }
        return result;
    }

    private static void shiftPostProcessing(CompoundTag data, int oldBottom, int newBottom, int newTop) {
        ListTag old = data.getListOrEmpty("PostProcessing");
        if (old.isEmpty()) {
            return;
        }
        int count = newTop - newBottom + 1;
        int shift = newBottom - oldBottom;
        ListTag fixed = new ListTag();
        for (int i = 0; i < count; i++) {
            int from = i + shift;
            fixed.add(from >= 0 && from < old.size() ? old.getListOrEmpty(from) : new ListTag());
        }
        data.put("PostProcessing", fixed);
    }

    private static void filterByY(CompoundTag data, String key, int minY, int maxY) {
        Optional<ListTag> optional = data.getList(key);
        if (optional.isEmpty()) {
            return;
        }
        ListTag fixed = new ListTag();
        for (Tag element : optional.get()) {
            if (!(element instanceof CompoundTag entry)) {
                continue;
            }
            int y = entry.getIntOr("y", 0);
            if (y >= minY && y <= maxY) {
                fixed.add(entry);
            }
        }
        data.put(key, fixed);
    }

    private static void filterEntities(CompoundTag data, int minY, int maxY) {
        Optional<ListTag> optional = data.getList("entities");
        if (optional.isEmpty()) {
            return;
        }
        ListTag fixed = new ListTag();
        for (Tag element : optional.get()) {
            if (!(element instanceof CompoundTag entry)) {
                continue;
            }
            Optional<ListTag> pos = entry.getList("Pos");
            if (pos.isEmpty() || pos.get().size() < 3) {
                continue;
            }
            double y = pos.get().getDoubleOr(1, 0.0);
            if (y >= minY && y <= maxY + 1) {
                fixed.add(entry);
            }
        }
        data.put("entities", fixed);
    }

    private static int bitsFor(int height) {
        int bits = 0;
        while ((1 << bits) <= height) {
            bits++;
        }
        return bits;
    }

    private static int wordsFor(int bits) {
        int perLong = 64 / bits;
        return (COLUMNS + perLong - 1) / perLong;
    }

    private static int readBits(long[] words, int bits, int index) {
        int perLong = 64 / bits;
        int word = index / perLong;
        if (word < 0 || word >= words.length) {
            return 0;
        }
        int offset = (index % perLong) * bits;
        long mask = (1L << bits) - 1L;
        return (int) ((words[word] >>> offset) & mask);
    }

    private static void writeBits(long[] words, int bits, int index, int value) {
        int perLong = 64 / bits;
        int word = index / perLong;
        if (word < 0 || word >= words.length) {
            return;
        }
        int offset = (index % perLong) * bits;
        long mask = (1L << bits) - 1L;
        words[word] = (words[word] & ~(mask << offset)) | (((long) value & mask) << offset);
    }
}
