package cn.blockforge.generated.mod133be628.mixin.client;

import cn.blockforge.generated.mod133be628.UndefConvert;
import cn.blockforge.generated.mod133be628.UndefConvertScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldSelectionList;
import net.minecraft.network.chat.Component;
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
    protected Screen lastScreen;

    @Unique
    private Button undef$convertButton;

    @Unique
    private GridLayout.RowHelper undef$footerRow;

    @Unique
    private LevelSummary undef$selected;

    @Redirect(method = "createFooterButtons",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/layouts/GridLayout;createRowHelper(I)Lnet/minecraft/client/gui/layouts/GridLayout$RowHelper;"))
    private GridLayout.RowHelper undef$captureRow(GridLayout grid, int columns) {
        GridLayout.RowHelper row = grid.createRowHelper(columns);
        this.undef$footerRow = row;
        return row;
    }

    @Inject(method = "createFooterButtons", at = @At("TAIL"))
    private void undef$addConvertButton(Consumer<WorldSelectionList.WorldListEntry> joinWorld,
                                        WorldSelectionList list, CallbackInfo info) {
        Button button = Button.builder(
                        Component.translatable("screen.mod_133be628.convert_world"), widget -> this.undef$open())
                .width(150).build();
        // 默认藏起来：只有选中的存档是「无定义」世界时才出现。
        button.visible = false;
        button.active = false;
        this.undef$convertButton = button;
        if (this.undef$footerRow != null) {
            // 占满一整行（原版这一行是 4 列），居中显示。
            this.undef$footerRow.addChild(button, 4);
        } else {
            Minecraft client = Minecraft.getInstance();
            button.setPosition((client.getWindow().getGuiScaledWidth() - 150) / 2,
                    client.getWindow().getGuiScaledHeight() - 60);
        }
    }

    /** 原版的「选中了哪个存档」回调：顺手把按钮的显示/可用状态更新一下 */
    @Inject(method = "updateButtonStatus", at = @At("TAIL"))
    private void undef$onWorldSelected(LevelSummary summary, CallbackInfo info) {
        this.undef$selected = summary;
        if (this.undef$convertButton != null) {
            boolean undefined = summary != null && UndefConvert.isUndefinedSave(summary.getLevelId());
            this.undef$convertButton.visible = undefined;
            this.undef$convertButton.active = undefined;
        }
    }

    @Unique
    private void undef$open() {
        LevelSummary summary = this.undef$selected;
        if (summary == null || !UndefConvert.isUndefinedSave(summary.getLevelId())) {
            return;
        }
        Minecraft.getInstance().setScreen(new UndefConvertScreen(this.lastScreen, summary.getLevelId()));
    }
}
