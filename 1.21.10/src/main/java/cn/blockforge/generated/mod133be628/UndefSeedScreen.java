package cn.blockforge.generated.mod133be628;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.text.Text;
import net.minecraft.world.biome.Biome;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** 按 L 弹出的地形生成窗口：种子、世界类型、群系、范围、坐标。 */
public final class UndefSeedScreen extends Screen {
    private static final int TEXT_WHITE = argb(0xFFFFFF);
    private static final int TEXT_GRAY = argb(0xB0B0B0);

    /** 把 6 位的 RRGGBB 补成不透明的 ARGB（自动加上 FF 透明度） */
    private static int argb(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }

    private TextFieldWidget seedField;
    private ButtonWidget worldButton;
    private ButtonWidget biomeButton;
    private ButtonWidget rangeButton;
    private ButtonWidget coordButton;
    private ButtonWidget detailButton;
    private ButtonWidget structureModeButton;
    private ButtonWidget regenModeButton;
    private String worldId = UndefTerrainOptions.WorldKind.OVERWORLD.id();
    private String biomeId = UndefTerrainOptions.AUTO_BIOME;
    /** 生成范围：1 = 1×1，3 = 3×3，9 = 9×9（一块一块地生成） */
    private String rangeId = "1";

    private String coordId = "vanilla";
    /** 生成内容：完整版（连植被、矿物、湖泊）/ 精简版（只要地形和群系） */
    private UndefTerrainOptions.Detail detail = UndefTerrainOptions.Detail.FULL;
    /** 结构范围：小型结构 / 所有结构 */
    private UndefPostGen.StructureMode structureMode = UndefPostGen.StructureMode.SMALL;
    /** 重生成内容：植被 / 矿物 / 湖泊 */
    private UndefPostGen.RegenMode regenMode = UndefPostGen.RegenMode.VEGETAL;
    /** 记住已经输入的种子：去挑世界/群系再回来时，输入框会被重建，得把字补回去 */
    private String seedText = "";

    public UndefSeedScreen() {
        super(Text.translatable("screen.mod_133be628.seed_title"));
    }

    /** 这个世界类型用不用得上种子：无定义（虚空）只有一层基岩，用不上 */
    private boolean needsSeed() {
        return !UndefTerrainOptions.WorldKind.UNDEFINED.id().equals(worldId);
    }

    /** 界面一共九行；屏幕矮的时候把行距收紧，最后一行也不会掉出屏幕 */
    private static final int ROWS = 9;

    private int rowHeight() {
        return this.height >= ROWS * 22 + 34 ? 22 : 18;
    }

    /** 第一行的纵坐标：整块内容竖直居中，上面留出标题的位置 */
    private int layoutTop() {
        return Math.max(6, this.height / 2 - ROWS * rowHeight() / 2 + 10);
    }

    @Override
    protected void init() {
        int centerX = this.width / 2;
        int fieldWidth = Math.min(240, this.width - 40);
        int left = centerX - fieldWidth / 2;
        int half = fieldWidth / 2 - 2;
        int rowH = rowHeight();
        int boxH = Math.min(20, rowH - 1);
        boolean needsSeed = needsSeed();
        int y = layoutTop();

        seedField = new TextFieldWidget(this.textRenderer, left, y, fieldWidth, boxH,
                Text.translatable("screen.mod_133be628.seed_field"));
        seedField.setMaxLength(64);
        seedField.setPlaceholder(Text.translatable(needsSeed
                ? "screen.mod_133be628.seed_placeholder"
                : "screen.mod_133be628.seed_unused"));
        seedField.setChangedListener(text -> seedText = text);
        if (!seedText.isEmpty()) {
            seedField.setText(seedText);
        }
        // 无定义（虚空）：种子和群系都用不上，两个选项直接灰掉，按了也没反应。
        seedField.setEditable(needsSeed);
        seedField.active = needsSeed;
        this.addDrawableChild(seedField);
        if (needsSeed) {
            this.setInitialFocus(seedField);
        }
        y += rowH;

        worldButton = ButtonWidget.builder(worldLabel(), button -> openWorldPicker())
                .dimensions(left, y, fieldWidth, boxH).build();
        this.addDrawableChild(worldButton);
        y += rowH;

        biomeButton = ButtonWidget.builder(biomeLabel(), button -> openBiomePicker())
                .dimensions(left, y, fieldWidth, boxH).build();
        biomeButton.active = needsSeed;
        this.addDrawableChild(biomeButton);
        y += rowH;

        // 完整版 / 精简版：精简版只出地形和群系，不长植被、不出矿物和湖泊。
        detailButton = ButtonWidget.builder(detailLabel(), button -> openDetailPicker())
                .dimensions(left, y, fieldWidth, boxH).build();
        this.addDrawableChild(detailButton);
        y += rowH;

        rangeButton = ButtonWidget.builder(rangeLabel(), button -> openRangePicker())
                .dimensions(left, y, fieldWidth, boxH).build();
        this.addDrawableChild(rangeButton);
        y += rowH;

        coordButton = ButtonWidget.builder(coordLabel(), button -> openCoordPicker())
                .dimensions(left, y, fieldWidth, boxH).build();
        this.addDrawableChild(coordButton);
        y += rowH;

        this.addDrawableChild(ButtonWidget.builder(Text.translatable("screen.mod_133be628.generate"),
                        button -> submit())
                .dimensions(left, y, half, boxH).build());
        this.addDrawableChild(ButtonWidget.builder(Text.translatable("gui.cancel"), button -> this.close())
                .dimensions(centerX + 2, y, half, boxH).build());
        y += rowH;

        // 后处理两行：左边是模式切换，右边是执行按钮。
        structureModeButton = ButtonWidget.builder(structureModeLabel(), button -> openStructureModePicker())
                .dimensions(left, y, half, boxH).build();
        this.addDrawableChild(structureModeButton);
        this.addDrawableChild(ButtonWidget.builder(
                        Text.translatable("screen.mod_133be628.generate_structures"), button -> submitStructures())
                .dimensions(centerX + 2, y, half, boxH).build());
        y += rowH;

        regenModeButton = ButtonWidget.builder(regenModeLabel(), button -> openRegenModePicker())
                .dimensions(left, y, half, boxH).build();
        this.addDrawableChild(regenModeButton);
        this.addDrawableChild(ButtonWidget.builder(
                        Text.translatable("screen.mod_133be628.regenerate"), button -> submitRegen())
                .dimensions(centerX + 2, y, half, boxH).build());
    }

    private Text worldLabel() {
        UndefTerrainOptions.WorldKind kind = UndefTerrainOptions.WorldKind.byId(worldId);
        Text name = Text.translatable(kind == null
                ? UndefTerrainOptions.WorldKind.OVERWORLD.translationKey()
                : kind.translationKey());
        return Text.translatable("screen.mod_133be628.world_option", name);
    }

    private Text biomeLabel() {
        if (!needsSeed()) {
            return Text.translatable("screen.mod_133be628.biome_unused");
        }
        Text name = biomeId.isEmpty()
                ? Text.translatable("screen.mod_133be628.biome_auto")
                : UndefTerrainOptions.biomeName(biomeId);
        return Text.translatable("screen.mod_133be628.biome_option", name);
    }

    private Text detailLabel() {
        return Text.translatable("screen.mod_133be628.detail_option",
                Text.translatable(detail.translationKey()));
    }

    private Text rangeLabel() {
        return Text.translatable("screen.mod_133be628.range_option", rangeName(rangeId));
    }

    private Text coordLabel() {
        return Text.translatable("screen.mod_133be628.coord_option",
                Text.translatable("vanilla".equals(coordId)
                        ? "screen.mod_133be628.coord_vanilla"
                        : "screen.mod_133be628.coord_relative"));
    }

    private Text structureModeLabel() {
        return Text.translatable("screen.mod_133be628.structure_mode",
                Text.translatable(structureMode.translationKey()));
    }

    private Text regenModeLabel() {
        return Text.translatable("screen.mod_133be628.regen_mode",
                Text.translatable(regenMode.translationKey()));
    }

    /** 1 / 3 / 9 换算成界面上的名字 */
    private static Text rangeName(String id) {
        return Text.literal("3".equals(id) ? "3×3" : "9".equals(id) ? "9×9" : "1×1");
    }

    private void openWorldPicker() {
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefTerrainOptions.WorldKind kind : UndefTerrainOptions.WorldKind.values()) {
            options.add(new UndefPickerScreen.Option(kind.id(), Text.translatable(kind.translationKey())));
        }
        if (this.client == null) {
            return;
        }
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_world"), options, worldId, id -> {
            worldId = id;
            if (worldButton != null) {
                worldButton.setMessage(worldLabel());
            }
        }));
    }

    private void openBiomePicker() {
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        options.add(new UndefPickerScreen.Option(UndefTerrainOptions.AUTO_BIOME,
                Text.translatable("screen.mod_133be628.biome_auto")));
        if (this.client != null && this.client.world != null) {
            try {
                Registry<Biome> registry = this.client.world.getRegistryManager().getOrThrow(RegistryKeys.BIOME);
                List<RegistryKey<Biome>> keys = new ArrayList<>(registry.getKeys());
                keys.sort(Comparator.comparing(key -> key.getValue().toString()));
                for (RegistryKey<Biome> key : keys) {
                    String id = key.getValue().toString();
                    options.add(new UndefPickerScreen.Option(id, UndefTerrainOptions.biomeName(id)));
                }
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("读取生物群系列表失败", t);
            }
        }
        if (this.client == null) {
            return;
        }
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_biome"), options, biomeId, id -> {
            biomeId = id;
            if (biomeButton != null) {
                biomeButton.setMessage(biomeLabel());
            }
        }));
    }

    private void openDetailPicker() {
        if (this.client == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefTerrainOptions.Detail value : UndefTerrainOptions.Detail.values()) {
            options.add(new UndefPickerScreen.Option(value.id(), Text.translatable(value.translationKey())));
        }
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_detail"), options, detail.id(), id -> {
            detail = UndefTerrainOptions.Detail.byId(id);
            if (detailButton != null) {
                detailButton.setMessage(detailLabel());
            }
        }));
    }

    private void openRangePicker() {
        if (this.client == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (String id : new String[]{"1", "3", "9"}) {
            options.add(new UndefPickerScreen.Option(id, rangeName(id)));
        }
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_range"), options, rangeId, id -> {
            rangeId = id;
            if (rangeButton != null) {
                rangeButton.setMessage(rangeLabel());
            }
        }));
    }

    private void openCoordPicker() {
        if (this.client == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        options.add(new UndefPickerScreen.Option("vanilla",
                Text.translatable("screen.mod_133be628.coord_vanilla")));
        options.add(new UndefPickerScreen.Option("relative",
                Text.translatable("screen.mod_133be628.coord_relative")));
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_coord"), options, coordId, id -> {
            coordId = id;
            if (coordButton != null) {
                coordButton.setMessage(coordLabel());
            }
        }));
    }

    private void openStructureModePicker() {
        if (this.client == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefPostGen.StructureMode mode : UndefPostGen.StructureMode.values()) {
            options.add(new UndefPickerScreen.Option(mode.id(), Text.translatable(mode.translationKey())));
        }
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_structure_mode"), options,
                structureMode.id(), id -> {
            structureMode = UndefPostGen.StructureMode.byId(id);
            if (structureModeButton != null) {
                structureModeButton.setMessage(structureModeLabel());
            }
        }));
    }

    private void openRegenModePicker() {
        if (this.client == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefPostGen.RegenMode mode : UndefPostGen.RegenMode.values()) {
            options.add(new UndefPickerScreen.Option(mode.id(), Text.translatable(mode.translationKey())));
        }
        this.client.setScreen(new UndefPickerScreen(this,
                Text.translatable("screen.mod_133be628.pick_regen_mode"), options,
                regenMode.id(), id -> {
            regenMode = UndefPostGen.RegenMode.byId(id);
            if (regenModeButton != null) {
                regenModeButton.setMessage(regenModeLabel());
            }
        }));
    }

    private void submit() {
        send("chunk", "");
    }

    private void submitStructures() {
        send("structures", structureMode.id());
    }

    private void submitRegen() {
        send("regen", regenMode.id());
    }

    /** 三个按钮共用这一个发送逻辑：action 决定服务器干什么 */
    private void send(String action, String mode) {
        if (this.client == null) {
            return;
        }
        // 无定义（虚空）用不到种子和群系，直接发空的，服务器那边也会忽略。
        boolean needsSeed = needsSeed();
        String seed = !needsSeed || seedField == null ? "" : seedField.getText().trim();
        if (!needsSeed) {
            biomeId = UndefTerrainOptions.AUTO_BIOME;
        }
        if (!ClientPlayNetworking.canSend(UndefSeedPayload.ID)) {
            this.close();
            return;
        }
        ClientPlayNetworking.send(new UndefSeedPayload(seed, worldId, biomeId, rangeId, coordId, action, mode,
                detail.id()));
        this.close();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int centerX = this.width / 2;
        // 标题和提示跟着整块内容走，屏幕矮的时候也不会和按钮压在一起。
        int titleY = Math.max(4, layoutTop() - 26);
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, centerX, titleY, TEXT_WHITE);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.translatable(needsSeed()
                        ? "screen.mod_133be628.seed_hint"
                        : "screen.mod_133be628.undefined_hint"),
                centerX, titleY + 13, TEXT_GRAY);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.isEnter()) {
            submit();
            return true;
        }
        return super.keyPressed(input);
    }
}
