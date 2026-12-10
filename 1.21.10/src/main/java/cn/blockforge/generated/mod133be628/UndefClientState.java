package cn.blockforge.generated.mod133be628;

/** 客户端保存服务器同步下来的设置，供重力 mixin 使用 */
public final class UndefClientState {
    private static float gravity = 0.0f;
    private static boolean spawnEnabled = false;
    private static boolean flyEnabled = true;

    private UndefClientState() {
    }

    public static void set(float gravity, boolean spawnEnabled, boolean flyEnabled) {
        UndefClientState.gravity = Math.max(0.0f, Math.min(1.0f, gravity));
        UndefClientState.spawnEnabled = spawnEnabled;
        UndefClientState.flyEnabled = flyEnabled;
    }

    public static float gravity() {
        return gravity;
    }

    public static boolean spawnEnabled() {
        return spawnEnabled;
    }

    public static boolean flyEnabled() {
        return flyEnabled;
    }
}
