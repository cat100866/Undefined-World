package cn.blockforge.generated.mod133be628;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** 「转换世界」面板：选一个原版世界类型，把这个「无定义」存档复制成普通存档 */
public final class UndefConvertScreen extends Screen {
    private static final int TEXT_WHITE = 0xFFFFFFFF;
    private static final int TEXT_GRAY = 0xFFB0B0B0;
    private static final int TEXT_RED = 0xFFFF7070;
    private static final int TEXT_GREEN = 0xFF8CFF8C;

    /** 「选择世界」界面的上一层（返回时要用） */
    private final Screen parent;
    /** 存档文件夹名 */
    private final String saveName;

    private UndefConvert.Target target = UndefConvert.Target.NORMAL;
    private Button typeButton;
    private Button mainButton;
    private Button cancelButton;

    private Thread worker;
    private volatile boolean running;
    private volatile boolean finished;
    private volatile int percent;
    private volatile String error;
    private volatile UndefConvert.Result result;

    public UndefConvertScreen(Screen parent, String saveName) {
        super(Component.translatable("screen.mod_133be628.convert_title"));
        this.parent = parent;
        this.saveName = saveName;
    }

    private int fieldWidth() {
        return Math.min(260, this.width - 40);
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int top = this.height / 2 - 46;
        int width = fieldWidth();

        typeButton = Button.builder(typeLabel(), button -> openTypePicker())
                .bounds(centerX - width / 2, top, width, 20).build();
        this.addRenderableWidget(typeButton);

        mainButton = Button.builder(mainLabel(), button -> onMainPressed())
                .bounds(centerX - width / 2, top + 48, width, 20).build();
        this.addRenderableWidget(mainButton);

        cancelButton = Button.builder(Component.translatable("gui.cancel"), button -> back())
                .bounds(centerX - width / 2, top + 72, width, 20).build();
        this.addRenderableWidget(cancelButton);
    }

    private Component typeLabel() {
        return Component.translatable("screen.mod_133be628.convert_type_option",
                Component.translatable(this.target.translationKey()));
    }

    private Component mainLabel() {
        if (this.running) {
            return Component.translatable("screen.mod_133be628.convert_running", this.percent);
        }
        if (this.finished) {
            return Component.translatable("screen.mod_133be628.convert_back");
        }
        return Component.translatable("screen.mod_133be628.convert_start");
    }

    private void openTypePicker() {
        if (this.minecraft == null || this.running) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefConvert.Target value : UndefConvert.Target.values()) {
            options.add(new UndefPickerScreen.Option(value.id(), Component.translatable(value.translationKey())));
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_convert_type"), options, this.target.id(), id -> {
            UndefConvert.Target picked = UndefConvert.Target.byId(id);
            if (picked != null) {
                this.target = picked;
                if (this.typeButton != null) {
                    this.typeButton.setMessage(typeLabel());
                }
            }
        }));
    }

    private void onMainPressed() {
        if (this.running) {
            return;
        }
        if (this.finished) {
            back();
            return;
        }
        start();
    }

    private void start() {
        if (this.running) {
            return;
        }
        this.running = true;
        this.finished = false;
        this.percent = 0;
        this.error = null;
        this.result = null;
        this.typeButton.active = false;
        if (this.mainButton != null) {
            this.mainButton.active = false;
        }
        String suffix = Component.translatable(this.target.translationKey()).getString();
        UndefConvert.Target chosen = this.target;
        String name = this.saveName;
        this.worker = new Thread(() -> {
            try {
                UndefConvert.Result converted = UndefConvert.convert(name, chosen, suffix, value -> this.percent = value);
                this.result = converted;
            } catch (Throwable t) {
                UndefMod.LOGGER.error("转换世界失败（存档 {}，目标 {}）", name, chosen.id(), t);
                String message = t.getMessage() == null ? t.toString() : t.getMessage();
                // 太长的报错在界面上会跑出屏幕，截一下。
                this.error = message.length() > 60 ? message.substring(0, 60) + "…" : message;
            } finally {
                this.percent = 100;
                this.running = false;
                this.finished = this.error == null && this.result != null;
                this.worker = null;
            }
        }, "Undef-Convert");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    private void back() {
        if (this.minecraft == null) {
            return;
        }
        this.minecraft.setScreen(new SelectWorldScreen(this.parent));
    }

    @Override
    public void tick() {
        if (this.mainButton != null) {
            this.mainButton.setMessage(mainLabel());
            this.mainButton.active = !this.running;
        }
        if (this.typeButton != null) {
            this.typeButton.active = !this.running;
        }
        if (this.cancelButton != null) {
            // 复制到一半就退出会留下一个半截的存档文件夹，所以转换中先不给关。
            this.cancelButton.active = !this.running;
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int centerX = this.width / 2;
        int top = this.height / 2 - 46;
        context.centeredText(this.font, this.title, centerX, top - 46, TEXT_WHITE);
        context.centeredText(this.font,
                Component.translatable("screen.mod_133be628.convert_save", this.saveName),
                centerX, top - 32, TEXT_GRAY);
        context.centeredText(this.font,
                Component.translatable("screen.mod_133be628.convert_note"), centerX, top - 20, TEXT_GRAY);

        if (this.running) {
            context.centeredText(this.font,
                    Component.translatable("screen.mod_133be628.convert_progress", this.percent),
                    centerX, top + 26, TEXT_WHITE);
        } else if (this.error != null) {
            context.centeredText(this.font,
                    Component.translatable("screen.mod_133be628.convert_failed", this.error),
                    centerX, top + 26, TEXT_RED);
        } else if (this.result != null) {
            context.centeredText(this.font,
                    Component.translatable("screen.mod_133be628.convert_done", this.result.folder()),
                    centerX, top + 26, TEXT_GREEN);
            if (this.result.truncated()) {
                context.centeredText(this.font,
                        Component.translatable("screen.mod_133be628.convert_truncated",
                                this.result.newMinY(),
                                this.result.newMinY() + this.result.newHeight() - 1),
                        centerX, top + 38, TEXT_GRAY);
            }
        }
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 转换中不让直接关掉，免得玩家以为没在干活 */
    @Override
    public void onClose() {
        if (this.running) {
            return;
        }
        back();
    }

    @Override
    public void removed() {
        // 玩家切走了界面，后台线程照旧把文件写完，不打断。
        super.removed();
    }
}
