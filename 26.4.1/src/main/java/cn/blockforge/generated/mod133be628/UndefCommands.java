package cn.blockforge.generated.mod133be628;

import net.minecraft.core.HolderLookup;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.ResourceArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.commands.Commands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;

public final class UndefCommands {
    private UndefCommands() {
    }

    @SuppressWarnings("rawtypes")
    private static Predicate<CommandSourceStack> adminOnly() {
        return (Predicate) PermissionPredicates.custom(
                context -> UndefAccess.isAdmin(context.get(PermissionContext.COMMAND_SOURCE_STACK)), false);
    }

    public static void init() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(Commands.literal("undefchunk")
                    .requires(adminOnly())
                    // 不带参数 = 用这个存档的真实种子 + 默认世界类型 + 自动群系
                    .executes(context -> generate(context, "", UndefTerrainOptions.WorldKind.OVERWORLD.id(),
                            UndefTerrainOptions.AUTO_BIOME))
                    // 后处理：在已生成的地形上补遗迹 / 重生成某一类 feature
                    .then(Commands.literal("structure")
                            .executes(context -> UndefPostGen.generateStructures(context.getSource(),
                                    UndefPostGen.StructureMode.SMALL))
                            .then(Commands.literal("small")
                                    .executes(context -> UndefPostGen.generateStructures(context.getSource(),
                                            UndefPostGen.StructureMode.SMALL)))
                            .then(Commands.literal("all")
                                    .executes(context -> UndefPostGen.generateStructures(context.getSource(),
                                            UndefPostGen.StructureMode.ALL))))
                    .then(Commands.literal("regen")
                            .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                    UndefPostGen.RegenMode.VEGETAL))
                            .then(Commands.literal("vegetal")
                                    .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                            UndefPostGen.RegenMode.VEGETAL)))
                            .then(Commands.literal("ores")
                                    .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                            UndefPostGen.RegenMode.ORES)))
                            .then(Commands.literal("lakes")
                                    .executes(context -> UndefPostGen.regenerate(context.getSource(),
                                            UndefPostGen.RegenMode.LAKES))))
                    .then(Commands.argument("seed", StringArgument.word())
                            .executes(context -> generate(context, StringArgument.getString(context, "seed"),
                                    UndefTerrainOptions.WorldKind.OVERWORLD.id(),
                                    UndefTerrainOptions.AUTO_BIOME))
                            .then(Commands.argument("world", StringArgument.word())
                                    .suggests(suggestWorlds())
                                    .executes(context -> generate(context,
                                            StringArgument.getString(context, "seed"),
                                            StringArgument.getString(context, "world"),
                                            UndefTerrainOptions.AUTO_BIOME))
                                    // auto 要写成字面量：内部常量是空串，玩家敲的一直是 auto。
                                    .then(Commands.literal("auto")
                                            .executes(context -> generate(context,
                                                    StringArgument.getString(context, "seed"),
                                                    StringArgument.getString(context, "world"),
                                                    UndefTerrainOptions.AUTO_BIOME))
                                            .then(detailBranch(context -> UndefTerrainOptions.AUTO_BIOME)))

                                    // 用 ResourceArgument：word()/string() 不收冒号，补全出的
                                    // minecraft:xxx 反而敲不进去。
                                    .then(Commands.argument("biome",
                                                    ResourceArgument.resource(Registries.BIOME))
                                            .suggests(suggestBiomes())
                                            .executes(context -> generate(context,
                                                    StringArgument.getString(context, "seed"),
                                                    StringArgument.getString(context, "world"),
                                                    biomeId(context)))
                                            .then(detailBranch(UndefCommands::biomeId))))));

            dispatcher.register(Commands.literal("undef")
                    .requires(adminOnly())
                    .executes(context -> status(context.getSource()))
                    .then(Commands.literal("status")
                            .executes(context -> status(context.getSource())))
                    .then(Commands.literal("gravity")
                            .then(Commands.argument("value", FloatArgument.floatArg(0.0f, 1.0f))
                                    .executes(context -> setGravity(context.getSource(),
                                            FloatArgument.getFloat(context, "value")))))
                    .then(Commands.literal("spawn")
                            .then(Commands.argument("enabled", BooleanArgument.bool())
                                    .executes(context -> setSpawn(context.getSource(),
                                            BooleanArgument.getBool(context, "enabled")))))
                    .then(Commands.literal("fly")
                            .executes(context -> status(context.getSource()))
                            .then(Commands.literal("on")
                                    .executes(context -> setFly(context.getSource(), true)))
                            .then(Commands.literal("off")
                                    .executes(context -> setFly(context.getSource(), false))))
                    .then(Commands.literal("unlock")
                            .executes(context -> setUnlocked(context.getSource(), true)))
                    .then(Commands.literal("lock")
                            .executes(context -> setUnlocked(context.getSource(), false))));
        });
    }

    private static int generate(CommandContext<CommandSourceStack> context, String seed, String world, String biome) {
        return generate(context, seed, world, biome, UndefTerrainOptions.Detail.FULL.id());
    }

    private static int generate(CommandContext<CommandSourceStack> context, String seed, String world,
                                String biome, String detail) {
        if (UndefTerrainOptions.WorldKind.byId(world) == null) {
            context.getSource().sendFailure(Component.translatable("message.mod_133be628.world_unknown", world));
            return 0;
        }
        String biomeId = "auto".equalsIgnoreCase(biome) ? UndefTerrainOptions.AUTO_BIOME : biome;
        return UndefChunks.generate(context.getSource(), seed, world, biomeId, detail);
    }

    private static SuggestionProvider<CommandSourceStack> suggestWorlds() {
        ServerOnlyCustomSuggestion suggestion = (server, context, builder) -> {
            List<String> ids = new ArrayList<>();
            for (UndefTerrainOptions.WorldKind kind : UndefTerrainOptions.WorldKind.values()) {
                ids.add(kind.id());
            }
            return suggest(ids, builder);
        };
        return suggestion.toBrigadier();
    }

    private static SuggestionProvider<CommandSourceStack> suggestDetails() {
        ServerOnlyCustomSuggestion suggestion = (server, context, builder) -> {
            List<String> ids = new ArrayList<>();
            for (UndefTerrainOptions.Detail detail : UndefTerrainOptions.Detail.values()) {
                ids.add(detail.id());
            }
            return suggest(ids, builder);
        };
        return suggestion.toBrigadier();
    }

    private static SuggestionProvider<CommandSourceStack> suggestBiomes() {
        ServerOnlyCustomSuggestion suggestion = (server, context, builder) -> {
            List<String> ids = new ArrayList<>();
            try {
                HolderLookup.RegistryLookup<Biome> biomes = server.registryAccess()
                        .lookupOrThrow(Registries.BIOME);
                biomes.listElementIds().forEach(key -> ids.add(key.identifier().toString()));
            } catch (Throwable ignored) {
                // 拿不到群系表就不给建议，不影响命令本身。
            }
            return suggest(ids, builder);
        };
        return suggestion.toBrigadier();
    }

    private static CompletableFuture<Suggestions> suggest(List<String> ids, SuggestionsBuilder builder) {
        for (String id : ids) {
            builder.suggest(id);
        }
        return builder.buildFuture();
    }

    private static ArgumentBuilder<CommandSourceStack, ?> detailBranch(
            Function<CommandContext<CommandSourceStack>, String> biome) {
        return Commands.argument("detail", StringArgument.word())
                .suggests(suggestDetails())
                .executes(context -> generate(context,
                        StringArgument.getString(context, "seed"),
                        StringArgument.getString(context, "world"),
                        biome.apply(context),
                        StringArgument.getString(context, "detail")));
    }

    private static String biomeId(CommandContext<CommandSourceStack> context) {
        try {
            return ResourceArgument.getResource(context, "biome", Registries.BIOME)
                    .key().identifier().toString();
        } catch (Throwable ignored) {
            return UndefTerrainOptions.AUTO_BIOME;
        }
    }

    private static int status(CommandSourceStack source) {
        if (!UndefRules.isUndefinedWorld(source.getLevel())) {
            source.sendFailure(Component.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("message.mod_133be628.status",
                String.format(Locale.ROOT, "%.2f", UndefSettings.gravity()),
                spawnText(UndefSettings.spawnEnabled()),
                spawnText(UndefSettings.flyEnabled())), false);
        return 1;
    }

    private static int setGravity(CommandSourceStack source, float value) {
        if (!UndefRules.isUndefinedWorld(source.getLevel())) {
            source.sendFailure(Component.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        UndefSettings.setGravity(value);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        source.sendSuccess(() -> Component.translatable("message.mod_133be628.gravity_set",
                String.format(Locale.ROOT, "%.2f", UndefSettings.gravity())), true);
        return 1;
    }

    private static int setSpawn(CommandSourceStack source, boolean enabled) {
        if (!UndefRules.isUndefinedWorld(source.getLevel())) {
            source.sendFailure(Component.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        UndefSettings.setSpawnEnabled(enabled);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        source.sendSuccess(() -> Component.translatable("message.mod_133be628.spawn_set", spawnText(enabled)), true);
        return 1;
    }

    private static int setFly(CommandSourceStack source, boolean enabled) {
        if (!UndefRules.isUndefinedWorld(source.getLevel())) {
            source.sendFailure(Component.translatable("message.mod_133be628.not_undefined"));
            return 0;
        }
        UndefSettings.setFlyEnabled(enabled);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        // 现在就按新设置把这个世界里的人调一遍，不用等下一 tick。
        for (ServerPlayer player : source.getLevel().players()) {
            UndefRules.applyFlightRule(player, enabled);
        }
        source.sendSuccess(() -> Component.translatable("message.mod_133be628.fly_set", spawnText(enabled)), true);
        return 1;
    }

    private static int setUnlocked(CommandSourceStack source, boolean unlocked) {
        if (!UndefAccess.hasCheats(source)) {
            source.sendFailure(Component.translatable("message.mod_133be628.need_cheats"));
            return 0;
        }
        UndefSettings.setUnlocked(unlocked);
        UndefSettings.save();
        UndefNetworking.broadcast(source.getServer());
        source.sendSuccess(() -> Component.translatable("message.mod_133be628.unlock_set",
                spawnText(unlocked)), true);
        return 1;
    }

    private static Component spawnText(boolean enabled) {        return Component.translatable(enabled ? "message.mod_133be628.on" : "message.mod_133be628.off");
    }
}
