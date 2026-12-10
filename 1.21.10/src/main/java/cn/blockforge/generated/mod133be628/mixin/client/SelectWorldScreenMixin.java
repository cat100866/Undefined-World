package cn.blockforge.generated.mod133be628.mixin.client;

import cn.blockforge.generated.mod133be628.UndefConvert;
import cn.blockforge.generated.mod133be628.UndefConvertScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.world.WorldListWidget;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.GridWidget;
import net.minecraft.text.Text;
import net.minecraft.world.level.storage.LevelSummary;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/** 在「选择世界」界面底下加一个「转换世界」按钮 */
@Mixin(SelectWorldScreen.class)
public abstract class SelectWorldScreenMixin {
    @Shadow
    @Final
    protected Screen parent;

    @Unique
    private ButtonWidget undef$convertButton;

    @Unique
    private GridWidget.Adder undef$footerAdder;

    @Unique
    private LevelSummary undef$selected;

    @Redirect(method = "addButtons",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/widget/GridWidget;createAdder(I)Lnet/minecraft/client/gui/widget/GridWidget$Adder;"))
    private GridWidget.Adder undef$captureAdder(GridWidget grid, int columns) {
        GridWidget.Adder adder = grid.createAdder(columns);
        this.undef$footerAdder = adder;
        return adder;
    }

    @Inject(method = "addButtons", at = @At("TAIL"))
    private void undef$addConvertButton(Consumer<WorldListWidget.WorldEntry> selectAction,
                                        WorldListWidget list, CallbackInfo info) {
        ButtonWidget button = ButtonWidget.builder(
                        Text.translatable("screen.mod_133be628.convert_world"), widget -> this.undef$open())
                .width(150).build();
        // 默认藏起来：只有选中的存档是「无定义」世界时才出现。
        button.visible = false;
        button.active = false;
        this.undef$convertButton = button;
        if (this.undef$footerAdder != null) {
            // 占满一整行，居中显示。
            this.undef$footerAdder.add(button, 4);
        } else {
            MinecraftClient client = MinecraftClient.getInstance();
            button.setPosition((client.getWindow().getScaledWidth() - 150) / 2,
                    client.getWindow().getScaledHeight() - 60);
        }
    }

    /** 原版的「选中了哪个存档」回调：顺手把按钮的显示/可用状态更新一下 */
    @Inject(method = "worldSelected", at = @At("TAIL"))
    private void undef$onWorldSelected(LevelSummary summary, CallbackInfo info) {
        this.undef$selected = summary;
        if (this.undef$convertButton != null) {
            boolean undefined = summary != null && UndefConvert.isUndefinedSave(summary.getName());
            this.undef$convertButton.visible = undefined;
            this.undef$convertButton.active = undefined;
        }
    }

    @Unique
    private void undef$open() {
        LevelSummary summary = this.undef$selected;
        if (summary == null || !UndefConvert.isUndefinedSave(summary.getName())) {
            return;
        }
        MinecraftClient.getInstance().setScreen(new UndefConvertScreen(this.parent, summary.getName()));
    }
}
