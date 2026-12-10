package cn.blockforge.generated.mod133be628;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/** 通用的「一页一页的选项列表」，世界类型和生物群系都用它挑 */
public final class UndefPickerScreen extends Screen {
    /** 一个选项：id 是发给服务器的值，label 是界面上显示的名字 */
    public record Option(String id, Component label) {
    }

    private static final int COLUMNS = 2;
    private static final int ROWS = 4;
    private static final int PER_PAGE = COLUMNS * ROWS;
    private static final int CELL_HEIGHT = 22;
    private static final int GAP = 4;

    private static final int TEXT_WHITE = 0xFFFFFFFF;
    private static final int TEXT_GRAY = 0xFFB0B0B0;

    private final Screen parent;
    private final List<Option> options;
    private final String currentId;
    private final Consumer<String> onPick;
    private int page;

    public UndefPickerScreen(Screen parent, Component title, List<Option> options, String currentId,
                             Consumer<String> onPick) {
        super(title);
        this.parent = parent;
        this.options = List.copyOf(options);
        this.currentId = currentId == null ? "" : currentId;
        this.onPick = onPick;
    }

    private int pageCount() {
        return Math.max(1, (this.options.size() + PER_PAGE - 1) / PER_PAGE);
    }

    private void changePage(int delta) {
        int next = Math.max(0, Math.min(pageCount() - 1, this.page + delta));
        if (next != this.page) {
            this.page = next;
            this.rebuildWidgets();
        }
    }

    @Override
    protected void init() {
        int totalWidth = Math.min(this.width - 40, 320);
        int cellWidth = (totalWidth - GAP * (COLUMNS - 1)) / COLUMNS;
        int gridWidth = cellWidth * COLUMNS + GAP * (COLUMNS - 1);
        int left = this.width / 2 - gridWidth / 2;
        int top = this.height / 2 - (ROWS * CELL_HEIGHT) / 2 + 2;

        int start = this.page * PER_PAGE;
        for (int i = 0; i < PER_PAGE; i++) {
            int index = start + i;
            if (index >= this.options.size()) {
                break;
            }
            Option option = this.options.get(index);
            int column = i % COLUMNS;
            int row = i / COLUMNS;
            int x = left + column * (cellWidth + GAP);
            int y = top + row * CELL_HEIGHT;
            Component label = option.id().equals(this.currentId)
                    ? Component.literal("> ").append(option.label())
                    : option.label();
            this.addRenderableWidget(Button.builder(label, button -> {
                this.onPick.accept(option.id());
                if (this.minecraft != null) {
                    this.minecraft.setScreen(this.parent);
                }
            }).bounds(x, y, cellWidth, 20).build());
        }

        int navY = top + ROWS * CELL_HEIGHT + 8;
        int navWidth = 64;
        int center = this.width / 2;
        int leftX = center - navWidth - GAP - 24;
        int rightX = center + 24 + GAP;
        this.addRenderableWidget(Button.builder(Component.literal("<"),
                button -> changePage(-1)).bounds(leftX, navY, 24, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal(">"),
                button -> changePage(1)).bounds(rightX, navY, 24, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.back"),
                button -> this.onClose()).bounds(center - navWidth / 2, navY, navWidth, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int titleY = this.height / 2 - (ROWS * CELL_HEIGHT) / 2 - 24;
        context.centeredText(this.font, this.title, this.width / 2, titleY, TEXT_WHITE);
        context.centeredText(this.font,
                Component.translatable("screen.mod_133be628.page_info", this.page + 1, pageCount(), this.options.size()),
                this.width / 2, titleY + 13, TEXT_GRAY);
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** 关掉这一屏时回到父界面，而不是直接回到游戏 */
    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(this.parent);
        }
    }
}
