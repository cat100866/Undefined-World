package cn.blockforge.generated.mod133be628;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;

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

    private EditBox seedField;
    private Button worldButton;
    private Button biomeButton;
    private Button rangeButton;
    private Button coordButton;
    private Button detailButton;
    private Button structureModeButton;
    private Button regenModeButton;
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
        super(Component.translatable("screen.mod_133be628.seed_title"));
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

        seedField = new EditBox(this.font, left, y, fieldWidth, boxH,
                Component.translatable("screen.mod_133be628.seed_field"));
        seedField.setMaxLength(64);
        seedField.setHint(Component.translatable(needsSeed
                ? "screen.mod_133be628.seed_placeholder"
                : "screen.mod_133be628.seed_unused"));
        seedField.setResponder(text -> seedText = text);
        if (!seedText.isEmpty()) {
            seedField.setValue(seedText);
        }
        // 无定义（虚空）：种子和群系都用不上，两个选项直接灰掉，按了也没反应。
        seedField.setEditable(needsSeed);
        seedField.active = needsSeed;
        this.addRenderableWidget(seedField);
        if (needsSeed) {
            this.setInitialFocus(seedField);
        }
        y += rowH;

        worldButton = Button.builder(worldLabel(), button -> openWorldPicker())
                .bounds(left, y, fieldWidth, boxH).build();
        this.addRenderableWidget(worldButton);
        y += rowH;

        biomeButton = Button.builder(biomeLabel(), button -> openBiomePicker())
                .bounds(left, y, fieldWidth, boxH).build();
        biomeButton.active = needsSeed;
        this.addRenderableWidget(biomeButton);
        y += rowH;

        // 完整版 / 精简版：精简版只出地形和群系，不长植被、不出矿物和湖泊。
        detailButton = Button.builder(detailLabel(), button -> openDetailPicker())
                .bounds(left, y, fieldWidth, boxH).build();
        this.addRenderableWidget(detailButton);
        y += rowH;

        rangeButton = Button.builder(rangeLabel(), button -> openRangePicker())
                .bounds(left, y, fieldWidth, boxH).build();
        this.addRenderableWidget(rangeButton);
        y += rowH;

        coordButton = Button.builder(coordLabel(), button -> openCoordPicker())
                .bounds(left, y, fieldWidth, boxH).build();
        this.addRenderableWidget(coordButton);
        y += rowH;

        this.addRenderableWidget(Button.builder(Component.translatable("screen.mod_133be628.generate"),
                        button -> submit())
                .bounds(left, y, half, boxH).build());
        this.addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> this.onClose())
                .bounds(centerX + 2, y, half, boxH).build());
        y += rowH;

        // 后处理两行：左边是模式切换，右边是执行按钮。
        structureModeButton = Button.builder(structureModeLabel(), button -> openStructureModePicker())
                .bounds(left, y, half, boxH).build();
        this.addRenderableWidget(structureModeButton);
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.mod_133be628.generate_structures"), button -> submitStructures())
                .bounds(centerX + 2, y, half, boxH).build());
        y += rowH;

        regenModeButton = Button.builder(regenModeLabel(), button -> openRegenModePicker())
                .bounds(left, y, half, boxH).build();
        this.addRenderableWidget(regenModeButton);
        this.addRenderableWidget(Button.builder(
                        Component.translatable("screen.mod_133be628.regenerate"), button -> submitRegen())
                .bounds(centerX + 2, y, half, boxH).build());
    }

    private Component worldLabel() {
        UndefTerrainOptions.WorldKind kind = UndefTerrainOptions.WorldKind.byId(worldId);
        Component name = Component.translatable(kind == null
                ? UndefTerrainOptions.WorldKind.OVERWORLD.translationKey()
                : kind.translationKey());
        return Component.translatable("screen.mod_133be628.world_option", name);
    }

    private Component biomeLabel() {
        if (!needsSeed()) {
            return Component.translatable("screen.mod_133be628.biome_unused");
        }
        Component name = biomeId.isEmpty()
                ? Component.translatable("screen.mod_133be628.biome_auto")
                : UndefTerrainOptions.biomeName(biomeId);
        return Component.translatable("screen.mod_133be628.biome_option", name);
    }

    private Component detailLabel() {
        return Component.translatable("screen.mod_133be628.detail_option",
                Component.translatable(detail.translationKey()));
    }

    private Component rangeLabel() {
        return Component.translatable("screen.mod_133be628.range_option", rangeName(rangeId));
    }

    private Component coordLabel() {
        return Component.translatable("screen.mod_133be628.coord_option",
                Component.translatable("vanilla".equals(coordId)
                        ? "screen.mod_133be628.coord_vanilla"
                        : "screen.mod_133be628.coord_relative"));
    }

    private Component structureModeLabel() {
        return Component.translatable("screen.mod_133be628.structure_mode",
                Component.translatable(structureMode.translationKey()));
    }

    private Component regenModeLabel() {
        return Component.translatable("screen.mod_133be628.regen_mode",
                Component.translatable(regenMode.translationKey()));
    }

    /** 1 / 3 / 9 换算成界面上的名字 */
    private static Component rangeName(String id) {
        return Component.literal("3".equals(id) ? "3×3" : "9".equals(id) ? "9×9" : "1×1");
    }

    private void openWorldPicker() {
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefTerrainOptions.WorldKind kind : UndefTerrainOptions.WorldKind.values()) {
            options.add(new UndefPickerScreen.Option(kind.id(), Component.translatable(kind.translationKey())));
        }
        if (this.minecraft == null) {
            return;
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_world"), options, worldId, id -> {
            worldId = id;
            if (worldButton != null) {
                worldButton.setMessage(worldLabel());
            }
        }));
    }

    private void openBiomePicker() {
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        options.add(new UndefPickerScreen.Option(UndefTerrainOptions.AUTO_BIOME,
                Component.translatable("screen.mod_133be628.biome_auto")));
        if (this.minecraft != null && this.minecraft.level != null) {
            try {
                Registry<Biome> registry = this.minecraft.level.registryAccess().lookupOrThrow(Registries.BIOME);
                List<ResourceKey<Biome>> keys = new ArrayList<>(registry.registryKeySet());
                keys.sort(Comparator.comparing(key -> key.identifier().toString()));
                for (ResourceKey<Biome> key : keys) {
                    String id = key.identifier().toString();
                    options.add(new UndefPickerScreen.Option(id, UndefTerrainOptions.biomeName(id)));
                }
            } catch (Throwable t) {
                UndefMod.LOGGER.warn("读取生物群系列表失败", t);
            }
        }
        if (this.minecraft == null) {
            return;
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_biome"), options, biomeId, id -> {
            biomeId = id;
            if (biomeButton != null) {
                biomeButton.setMessage(biomeLabel());
            }
        }));
    }

    private void openDetailPicker() {
        if (this.minecraft == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefTerrainOptions.Detail value : UndefTerrainOptions.Detail.values()) {
            options.add(new UndefPickerScreen.Option(value.id(), Component.translatable(value.translationKey())));
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_detail"), options, detail.id(), id -> {
            detail = UndefTerrainOptions.Detail.byId(id);
            if (detailButton != null) {
                detailButton.setMessage(detailLabel());
            }
        }));
    }

    private void openRangePicker() {
        if (this.minecraft == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (String id : new String[]{"1", "3", "9"}) {
            options.add(new UndefPickerScreen.Option(id, rangeName(id)));
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_range"), options, rangeId, id -> {
            rangeId = id;
            if (rangeButton != null) {
                rangeButton.setMessage(rangeLabel());
            }
        }));
    }

    private void openCoordPicker() {
        if (this.minecraft == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        options.add(new UndefPickerScreen.Option("vanilla",
                Component.translatable("screen.mod_133be628.coord_vanilla")));
        options.add(new UndefPickerScreen.Option("relative",
                Component.translatable("screen.mod_133be628.coord_relative")));
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_coord"), options, coordId, id -> {
            coordId = id;
            if (coordButton != null) {
                coordButton.setMessage(coordLabel());
            }
        }));
    }

    private void openStructureModePicker() {
        if (this.minecraft == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefPostGen.StructureMode mode : UndefPostGen.StructureMode.values()) {
            options.add(new UndefPickerScreen.Option(mode.id(), Component.translatable(mode.translationKey())));
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_structure_mode"), options,
                structureMode.id(), id -> {
            structureMode = UndefPostGen.StructureMode.byId(id);
            if (structureModeButton != null) {
                structureModeButton.setMessage(structureModeLabel());
            }
        }));
    }

    private void openRegenModePicker() {
        if (this.minecraft == null) {
            return;
        }
        List<UndefPickerScreen.Option> options = new ArrayList<>();
        for (UndefPostGen.RegenMode mode : UndefPostGen.RegenMode.values()) {
            options.add(new UndefPickerScreen.Option(mode.id(), Component.translatable(mode.translationKey())));
        }
        this.minecraft.setScreen(new UndefPickerScreen(this,
                Component.translatable("screen.mod_133be628.pick_regen_mode"), options,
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
        if (this.minecraft == null) {
            return;
        }
        // 无定义（虚空）用不到种子和群系，直接发空的，服务器那边也会忽略。
        boolean needsSeed = needsSeed();
        String seed = !needsSeed || seedField == null ? "" : seedField.getValue().trim();
        if (!needsSeed) {
            biomeId = UndefTerrainOptions.AUTO_BIOME;
        }
        if (!ClientPlayNetworking.canSend(UndefSeedPayload.TYPE)) {
            this.onClose();
            return;
        }
        ClientPlayNetworking.send(new UndefSeedPayload(seed, worldId, biomeId, rangeId, coordId, action, mode,
                detail.id()));
        this.onClose();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        int centerX = this.width / 2;
        // 标题和提示跟着整块内容走，屏幕矮的时候也不会和按钮压在一起。
        int titleY = Math.max(4, layoutTop() - 26);
        context.centeredText(this.font, this.title, centerX, titleY, TEXT_WHITE);
        context.centeredText(this.font,
                Component.translatable(needsSeed()
                        ? "screen.mod_133be628.seed_hint"
                        : "screen.mod_133be628.undefined_hint"),
                centerX, titleY + 13, TEXT_GRAY);
        super.extractRenderState(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (input.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER
                || input.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            submit();
            return true;
        }
        return super.keyPressed(input);
    }
}
