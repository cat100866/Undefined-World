package cn.blockforge.generated.mod133be628;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** 「地形生成」弹窗里的两个下拉框共用的选项表：世界类型和生物群系 */
public final class UndefTerrainOptions {
    /** 不指定生物群系时，按种子自己长（原版多噪声群系） */
    public static final String AUTO_BIOME = "";

    private UndefTerrainOptions() {
    }

    /** 可以「切一块」的世界类型 */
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

        /** 网络包和命令里用的名字，比如 overworld */
        public String id() {
            return id;
        }

        /** 本地化键，界面上显示成「主世界（默认）」这类名字 */
        public String translationKey() {
            return "world.mod_133be628." + id;
        }

        /** 这种世界是不是用原版噪声地形（要跑真正的区块生成流程） */
        public boolean noiseTerrain() {
            return this == OVERWORLD || this == AMPLIFIED || this == FLOATING || this == CAVES;
        }

        /** 找不到就返回 null，调用方自己决定用默认值 */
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

    /** 生成内容：完整版跑完地形、群系、地表、洞穴，再原版跑一遍装饰（植被、矿物、湖泊）； */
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

        /** 精简版：不跑装饰，所以不长植被、不生成矿物和湖泊 */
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
