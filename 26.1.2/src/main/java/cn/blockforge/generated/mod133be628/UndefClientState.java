package cn.blockforge.generated.mod133be628;

/** 客户端保存服务器同步下来的设置，供重力 mixin 和热键判断使用 */
public final class UndefClientState {
    private static float gravity = 0.0f;
    private static boolean spawnEnabled = false;
    private static boolean flyEnabled = true;
    private static boolean unlocked = false;

    private UndefClientState() {
    }

    public static void set(float gravity, boolean spawnEnabled, boolean flyEnabled, boolean unlocked) {
        UndefClientState.gravity = Math.max(0.0f, Math.min(1.0f, gravity));
        UndefClientState.spawnEnabled = spawnEnabled;
        UndefClientState.flyEnabled = flyEnabled;
        UndefClientState.unlocked = unlocked;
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

    public static boolean unlocked() {
        return unlocked;
    }
}
