package cn.blockforge.generated.mod133be628;

import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.dimension.DimensionType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 无定义世界：一个纯虚空、永久飞行、零重力的主世界类型 */
public final class UndefMod implements ModInitializer {
    public static final String MOD_ID = "mod_133be628";
    public static final Logger LOGGER = LoggerFactory.getLogger("UndefWorld");

    public static final ResourceKey<DimensionType> DIMENSION_TYPE_KEY =
            ResourceKey.create(Registries.DIMENSION_TYPE, Identifier.fromNamespaceAndPath(MOD_ID, "undefined"));

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        UndefNetworking.init();
        UndefCommands.init();
        UndefRules.init();
        UndefChunks.init();
        UndefPostGen.init();
        LOGGER.info("无定义世界类型已加载");
    }
}
