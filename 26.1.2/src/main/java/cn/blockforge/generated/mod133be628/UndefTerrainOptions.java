package cn.blockforge.generated.mod133be628;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class UndefTerrainOptions {
    public static final String AUTO_BIOME = "";

    private UndefTerrainOptions() {
    }

    public enum WorldKind {
        OVERWORLD("overworld"),
        AMPLIFIED("amplified"),
        FLAT("flat"),
        FLOATING("floating"),
        CAVES("caves"),
        UNDEFINED("undefined");

        private final String id;

        WorldKind(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public String translationKey() {
            return "world.mod_133be628." + id;
        }

        public boolean noiseTerrain() {
            return this == OVERWORLD || this == AMPLIFIED || this == FLOATING || this == CAVES;
        }

        public static WorldKind byId(String id) {
            if (id != null) {
                for (WorldKind kind : values()) {
                    if (kind.id.equals(id)) {
                        return kind;
                    }
                }
            }
            return null;
        }
    }

    public enum Detail {
        FULL("full"),
        LITE("lite");

        private final String id;

        Detail(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        public String translationKey() {
            return "screen.mod_133be628.detail_" + id;
        }

        public boolean skipsDecoration() {
            return this == LITE;
        }

        public static Detail byId(String id) {
            if (id != null) {
                for (Detail detail : values()) {
                    if (detail.id.equals(id)) {
                        return detail;
                    }
                }
            }
            return FULL;
        }
    }

    public static Component biomeName(String biomeId) {
        Identifier id = Identifier.tryParse(biomeId);
        if (id == null) {
            return Component.literal(biomeId);
        }
        return Component.translatableWithFallback(
                "biome." + id.getNamespace() + "." + id.getPath(),
                id.getPath().replace('_', ' '));
    }
}
