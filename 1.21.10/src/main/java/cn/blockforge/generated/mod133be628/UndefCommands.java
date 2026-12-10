package cn.blockforge.generated.mod133be628;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.CommandSource;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/** 管理员命令： */
public final class UndefCommands {
    private UndefCommands() {
    }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(CommandManager.literal("undefchunk")
                    .requires(UndefAccess::isAdmin)
                    // 不带参数 = 用这个存档的真实种子 + 默认世界类型 + 自动群系
                    .executes(context -> generate(context, "", UndefTerrainOptions.WorldKind.OVERWORLD.id(),
                            UndefTerrainOptions.AUTO_BIOME))
                    // 后处理：在已生成的地形上补遗迹 / 重生成某一类 feature
                    .then(CommandManager.literal("structure")
                            .executes(context -> UndefPostGen.generateStructures(context.getSource(),
                                    UndefPostGen.StructureMode.SMALL))
                            .then(CommandManager.literal("small")
                                    .executes(context -> UndefPostGen.generateStructures(context.getSource(),
                                            UndefPostGen.StructureMode.SMALL)))
                            .then(CommandManager.literal("all")
                                    .executes(context -> UndefPostGen.generateStructures(context.getSource(),
                                            UndefPostGen.StructureMode.ALL))))
                    .then(CommandManager.literal("regen")
                            .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                    UndefPostGen.RegenMode.VEGETAL))
                            .then(CommandManager.literal("vegetal")
                                    .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                            UndefPostGen.RegenMode.VEGETAL)))
                            .then(CommandManager.literal("ores")
                                    .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                            UndefPostGen.RegenMode.ORES)))
                            .then(CommandManager.literal("lakes")
                                    .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                            UndefPostGen.RegenMode.LAKES))))
                    .then(CommandManager.argument("seed", StringArgumentType.word())
                            .executes(context -> generate(context, StringArgumentType.getString(context, "seed"),
                                    UndefTerrainOptions.WorldKind.OVERWORLD.id(),
                                    UndefTerrainOptions.AUTO_BIOME))
                            .then(CommandManager.argument("world", StringArgumentType.word())
                                    .suggests(UndefCommands::suggestWorlds)
                                    .executes(context -> generate(context,
                                            StringArgumentType.getString(context, "seed"),
                                            StringArgumentType.getString(context, "world"),
                                            UndefTerrainOptions.AUTO_BIOME))
                                    .then(CommandManager.argument("biome", StringArgumentType.word())
                                            .suggests(UndefCommands::suggestBiomes)
                                            .executes(context -> generate(context,
                                                    StringArgumentType.getString(context, "seed"),
                                                    StringArgumentType.getString(context, "world"),
                                                    StringArgumentType.getString(context, "biome")))
                                            .then(CommandManager.argument("detail", StringArgumentType.word())
                                                    .suggests(UndefCommands::suggestDetails)
                                                    .executes(context -> generate(context,
                                                            StringArgumentType.getString(context, "seed"),
                                                            StringArgumentType.getString(context, "world"),
                                                            StringArgumentType.getString(context, "biome"),
                                                            StringArgumentType.getString(context, "detail"))))))));

            dispatcher.register(CommandManager.literal("undef")
                    .requires(UndefAccess::isAdmin)
                    .executes(context -> status(context.getSource()))
                    .then(CommandManager.literal("status")
                            .executes(context -> status(context.getSource())))
                    .then(CommandManager.literal("gravity")
                            .then(CommandManager.argument("value", FloatArgumentType.floatArg(0.0f, 1.0f))
                                    .executes(context -> setGravity(context.getSource(),
                                            FloatArgumentType.getFloat(context, "value")))))
                    .then(CommandManager.literal("spawn")
                            .then(CommandManager.argument("enabled", BoolArgumentType.bool())
                                    .executes(context -> setSpawn(context.getSource(),
                                            BoolArgumentType.getBool(context, "enabled")))))
                    .then(CommandManager.literal("fly")
                            .executes(context -> status(context.getSource()))
                            .then(CommandManager.literal("on")
                                    .executes(context -> setFly(context.getSource(), true)))
                            .then(CommandManager.literal("off")
                                    .executes(context -> setFly(context.getSource(), false))))
                    .then(CommandManager.literal("unlock")
                            .executes(context -> setUnlocked(context.getSource(), true)))
                    .then(CommandManager.literal("lock")
                            .executes(context -> setUnlocked(context.getSource(), false))));
        });
    }

    /** 命令入口：玩家敲的按玩家位置算，命令方块/控制台按命令源的位置算 */
    private static int generate(CommandContext<ServerCommandSource> context, String seed, String world, String biome) {
        return generate(context, seed, world, biome, UndefTerrainOptions.Detail.FULL.id());
    }

    private static int generate(CommandContext<ServerCommandSource> context, String seed, String world,
                                String biome, String detail) {
        if (UndefTerrainOptions.WorldKind.byId(world) == null) {
            context.getSource().sendError(Text.translatable("message.mod_133be628.world_unknown", world));
            return 0;
        }
        String biomeId = "auto".equalsIgnoreCase(biome) ? UndefTerrainOptions.AUTO_BIOME : biome;
        return UndefChunks.generate(context.getSource(), seed, world, biomeId, detail);
    }

    private static CompletableFuture<Suggestions> suggestWorlds(CommandContext<ServerCommandSource> context,
                                                                SuggestionsBuilder builder) {
        List<String> ids = new ArrayList<>();
        for (UndefTerrainOptions.WorldKind kind : UndefTerrainOptions.WorldKind.values()) {
            ids.add(kind.id());
        }
        return CommandSource.suggestMatching(ids, builder);
    }

    private static CompletableFuture<Suggestions> suggestDetails(CommandContext<ServerCommandSource> context,
                                                                 SuggestionsBuilder builder) {
        List<String> ids = new ArrayList<>();
        for (UndefTerrainOptions.Detail detail : UndefTerrainOptions.Detail.values()) {
            ids.add(detail.id());
        }
        return CommandSource.suggestMatching(ids, builder);
    }

    private static CompletableFuture<Suggestions> suggestBiomes(CommandContext<ServerCommandSource> context,
                                                                SuggestionsBuilder builder) {
        List<String> ids = new ArrayList<>();
        ids.add("auto");
        try {
            Registry<Biome> biomes = context.getSource().getServer().getRegistryManager()
                    .getOrThrow(RegistryKeys.BIOME);
            for (RegistryKey<Biome> key : biomes.getKeys()) {
                ids.add(key.getValue().toString());
            }
        } catch (Throwable ignored) {
            // 拿不到群系表就不给建议，不影响命令本身。
        }
        return CommandSource.suggestMatching(ids, builder);
    }

    private static int status(ServerCommandSource source) {
        if (!UndefRules.isUndefinedWorld(source.getWorld())) {
            source.sendError(Text.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        source.sendFeedback(() -> Text.translatable("message.mod_133be628.status",
                String.format(Locale.ROOT, "%.2f", UndefSettings.gravity()),
                spawnText(UndefSettings.spawnEnabled()),
                spawnText(UndefSettings.flyEnabled())), false);
        return 1;
    }

    private static int setGravity(ServerCommandSource source, float value) {
        if (!UndefRules.isUndefinedWorld(source.getWorld())) {
            source.sendError(Text.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        UndefSettings.setGravity(value);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        source.sendFeedback(() -> Text.translatable("message.mod_133be628.gravity_set",
                String.format(Locale.ROOT, "%.2f", UndefSettings.gravity())), true);
        return 1;
    }

    private static int setSpawn(ServerCommandSource source, boolean enabled) {
        if (!UndefRules.isUndefinedWorld(source.getWorld())) {
            source.sendError(Text.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        UndefSettings.setSpawnEnabled(enabled);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        source.sendFeedback(() -> Text.translatable("message.mod_133be628.spawn_set", spawnText(enabled)), true);
        return 1;
    }

    private static int setFly(ServerCommandSource source, boolean enabled) {
        if (!UndefRules.isUndefinedWorld(source.getWorld())) {
            source.sendError(Text.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        UndefSettings.setFlyEnabled(enabled);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        // 现在就按新设置把这个世界里的人调一遍，不用等下一 tick。
        for (ServerPlayerEntity player : source.getWorld().getPlayers()) {
            UndefRules.applyFlightRule(player, enabled);
        }
        source.sendFeedback(() -> Text.translatable("message.mod_133be628.fly_set", spawnText(enabled)), true);
        return 1;
    }

    /** 只有真开着作弊的人能改这个开关，普通单人档的主人也不行 */
    private static int setUnlocked(ServerCommandSource source, boolean unlocked) {
        if (!UndefAccess.hasCheats(source)) {
            source.sendError(Text.translatable("message.mod_133be628.need_cheats"));
            return 0;
        }
        UndefSettings.setUnlocked(unlocked);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        source.sendFeedback(() -> Text.translatable("message.mod_133be628.unlock_set",
                spawnText(unlocked)), true);
        return 1;
    }

    private static Text spawnText(boolean enabled) {
        return Text.translatable(enabled ? "message.mod_133be628.on" : "message.mod_133be628.off");
    }
}
