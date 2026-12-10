package cn.blockforge.generated.mod133be628;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.nio.file.Files;
import java.nio.file.Path;

public final class UndefSettings {
    public static final int SPAWN_Y = 96;

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String FILE_NAME = "undefined_world.json";

    private static float gravity = 0.0f;
    private static boolean spawnEnabled = false;
    private static boolean flyEnabled = true;
    private static boolean unlocked = false;
    private static Path file;

    private UndefSettings() {
    }

    public static void load(MinecraftServer server) {
        gravity = 0.0f;
        spawnEnabled = false;
        flyEnabled = true;
        unlocked = false;
        try {
            Path dir = server.getWorldPath(LevelResource.ROOT);
            file = dir.resolve(FILE_NAME);
            if (Files.exists(file)) {
                JsonObject root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (root.has("gravity")) {
                    gravity = clamp(root.get("gravity").getAsFloat());
                }
                if (root.has("spawn_enabled")) {
                    spawnEnabled = root.get("spawn_enabled").getAsBoolean();
                }
                if (root.has("fly_enabled")) {
                    flyEnabled = root.get("fly_enabled").getAsBoolean();
                }
                if (root.has("unlocked")) {
                    unlocked = root.get("unlocked").getAsBoolean();
                }
            }
        } catch (Exception e) {
            UndefMod.LOGGER.warn("读取无定义世界设置失败，使用默认值", e);
            gravity = 0.0f;
            spawnEnabled = false;
            flyEnabled = true;
            unlocked = false;
        }
    }

    public static void save() {
        if (file == null) {
            return;
        }
        try {
            JsonObject root = new JsonObject();
            root.addProperty("gravity", gravity);
            root.addProperty("spawn_enabled", spawnEnabled);
            root.addProperty("fly_enabled", flyEnabled);
            root.addProperty("unlocked", unlocked);
            Files.writeString(file, GSON.toJson(root));
        } catch (Exception e) {
            UndefMod.LOGGER.warn("保存无定义世界设置失败", e);
        }
    }

    public static float gravity() {
        return gravity;
    }

    public static void setGravity(float value) {
        gravity = clamp(value);
    }

    public static boolean spawnEnabled() {
        return spawnEnabled;
    }

    public static void setSpawnEnabled(boolean value) {
        spawnEnabled = value;
    }

    public static boolean flyEnabled() {
        return flyEnabled;
    }

    public static void setFlyEnabled(boolean value) {
        flyEnabled = value;
    }

    public static boolean unlocked() {
        return unlocked;
    }

    public static void setUnlocked(boolean value) {
        unlocked = value;
    }

    private static float clamp(float value) {
        if (Float.isNaN(value)) {
            return 0.0f;
        }
        return Math.max(0.0f, Math.min(1.0f, value));
    }
}
