package gomacraft.utility.settings.client;

import gomacraft.utility.Features;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureConfig;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.feature.FeatureState;
import gomacraft.utility.feature.FeatureStatus;
import gomacraft.utility.settings.ClientSettings;
import gomacraft.utility.settings.Settings;
import gomacraft.utility.settings.SettingsLayout;
import gomacraft.utility.settings.TextWrap;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.components.tabs.TabNavigationBar;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 設定の画面(Mod の一覧の「設定」から開く —— 形は実機の確かめで決めた)。
 *
 * <ul>
 *   <li>機能と設定の項目を、タブと木で並べる(並びの正は {@link SettingsLayout})。子は親の下に字下げして出し、親が切
 *       なら薄くして触れなくする。上の検索欄は、全部のタブの名前とツールチップから絞る。</li>
 *   <li>変えた値は、この画面の中だけに置き、「完了」(か Esc)で書く。「元に戻す」は開いたときの値へ、
 *       「既定に戻す」は見えている項目を既定の値へ戻す(どちらも「完了」まで書かない)。</li>
 *   <li>書くとき: 手元の設定は {@code gomacraft_utility-client.toml}、機能の入り切りは
 *       {@code gomacraft_utility-features.toml}(次の起動の状態)へ書き、起動のときに有効だった機能はその場で止める・
 *       動かす({@link FeatureRegistry#setActive})。切っていた機能を入にしたときだけ起動し直しが要るので、そのときだけ
 *       知らせの画面に並べる。</li>
 *   <li>ツールチップは自分で折り返す({@link TextWrap}。Minecraft の折り返しは日本語の文を空白で折る)。</li>
 *   <li>見え方(#115): 見出し(入り切りを持たないまとまり)は太字と右へ伸びる線で、操作を持つ行と分ける(どの見出しも
 *       同じ形。検索の結果のタブの名前は、帯で塗ってさらに分ける)。既定の値から変えた項目は、名前を水色にし、行の左の
 *       余白に縦の印を出す。名前の色は「壊れた(赤)> 効かない(灰)> 変えた(水色)」の順で決め、印は効かない行にも
 *       暗い水色で残す(親を切って薄くなった子でも、変えたことは見える)。印は形なので、色が見分けにくいときも残る。
 *       変えた項目は右クリックで既定に戻す(「既定に戻す」のボタンは見えている項目を全部戻すので、1 つだけ戻す手段
 *       として足した。「完了」まで書かないのは同じ)。</li>
 * </ul>
 */
public final class SettingsScreen extends Screen {
    private static final Logger LOGGER = LoggerFactory.getLogger("gomacraft_utility");
    private static final int ROW_HEIGHT = 22;
    private static final int TOOLTIP_WIDTH = 200;
    private static final int COLOR_TEXT = 0xFFFFFFFF;
    private static final int COLOR_DIM = 0xFF808080;
    private static final int COLOR_FAILED = 0xFFFF5555;
    private static final int COLOR_HEADER = 0xFFFFE080;
    private static final int COLOR_GUIDE = 0xFF606060;
    /** 検索の結果のタブの名前の帯。 */
    private static final int COLOR_TAB_BAND = 0x40FFFFFF;
    /** マウスが乗っている行の薄い強調。 */
    private static final int COLOR_ROW_HOVER = 0x18FFFFFF;
    /** 既定から変えた項目の名前と印(赤・灰・見出しの黄と取り違えない水色)。印は効かない行では暗くする。 */
    private static final int COLOR_CHANGED = 0xFF7FD0FF;
    private static final int COLOR_CHANGED_DIM = 0xFF3F6880;

    private final Screen parent;
    private final ClientSettings settings = Settings.client();
    private final FeatureRegistry registry = Features.registry();
    private final Map<String, Feature> catalog = new LinkedHashMap<>();
    private final List<SettingsLayout.Tab> tabs;
    /** 機能 → 木の中の名前の道筋(知らせの画面に出す —— 「英語名で検索 / AE2 ターミナル」)。 */
    private final Map<String, String> paths = new HashMap<>();

    private final Map<String, Boolean> openedFeatures = new LinkedHashMap<>();
    private final Map<String, Boolean> features = new LinkedHashMap<>();
    private final Map<ClientSettings.Setting<?>, Object> openedSettings = new LinkedHashMap<>();
    private final Map<ClientSettings.Setting<?>, Object> values = new LinkedHashMap<>();

    private String currentTab;
    private String query = "";
    private boolean committed;
    /** init の中でタブを選び直している(検索を消さない)。 */
    private boolean laying;

    /** いま並んでいる機能・項目(「既定に戻す」の的)。 */
    private final List<SettingsLayout.Node> shown = new ArrayList<>();
    private boolean refocusSearch;
    /** マウスで開け閉めした見出し(一覧を組み直した後に focus を戻す。{@link #mouseClicked})。 */
    private String refocusHeading;
    /** 折りたたんだトップレベルの見出し({@code tabId + ":" + groupId})。検索中は無視して全展開する。 */
    private final Set<String> collapsed = new HashSet<>();
    private RowList list;
    private EditBox search;
    private Button clearSearchButton;
    private Button undoButton;
    private Button resetButton;
    private Row hovered;

    public SettingsScreen(Screen parent) {
        super(Component.translatable("gomacraft_utility.settings.title"));
        this.parent = parent;
        FeatureConfig config = readFeatureConfig();
        List<String> shown = new ArrayList<>();
        for (Feature f : Features.catalog(false)) {
            catalog.put(f.id(), f);
            if (!f.shownInClientSettings()) {
                continue;
            }
            shown.add(f.id());
            boolean on = config.value(f.id()).map(v -> v == FeatureConfig.Value.TRUE).orElse(f.enabledByDefault());
            openedFeatures.put(f.id(), on);
        }
        features.putAll(openedFeatures);
        for (ClientSettings.Setting<?> s : settings.all()) {
            openedSettings.put(s, settings.get(s));
        }
        values.putAll(openedSettings);
        tabs = SettingsLayout.build(shown, settings.all());
        currentTab = tabs.isEmpty() ? SettingsLayout.DEV : tabs.get(0).id();
        for (SettingsLayout.Tab tab : tabs) {
            collectPaths(tab.nodes(), "");
        }
    }

    private void collectPaths(List<SettingsLayout.Node> nodes, String prefix) {
        for (SettingsLayout.Node node : nodes) {
            String label = I18n.get(node.labelKey());
            String path = prefix.isEmpty() ? label : prefix + " / " + label;
            if (node instanceof SettingsLayout.FeatureNode f) {
                paths.put(f.featureId(), path);
            }
            collectPaths(node.children(), path);
        }
    }

    @Override
    protected void init() {
        TabManager manager = new TabManager(this::addRenderableWidget, this::removeWidget) {
            @Override
            public void setCurrentTab(Tab tab, boolean playSound) {
                super.setCurrentTab(tab, playSound);
                // 検索中にタブを押したら、検索をやめてそのタブを見せる(検索の結果は全部のタブにまたがるため)
                // (init の中で選び直すとき —— 窓の大きさを変えたとき —— は検索を残す)
                if (!laying && tab instanceof NamedTab named && (!named.id.equals(currentTab) || searching())) {
                    currentTab = named.id;
                    query = "";
                    if (search != null) {
                        search.setValue("");
                    }
                    rebuild(true);
                }
            }
        };
        List<NamedTab> named = new ArrayList<>();
        for (SettingsLayout.Tab tab : tabs) {
            named.add(new NamedTab(tab.id(), Component.translatable(tab.labelKey())));
        }
        TabNavigationBar bar = TabNavigationBar.builder(manager, this.width)
                .addTabs(named.toArray(Tab[]::new)).build();
        addRenderableWidget(bar);
        bar.arrangeElements();
        int selected = 0;
        for (int i = 0; i < named.size(); i++) {
            if (named.get(i).id.equals(currentTab)) {
                selected = i;
            }
        }
        if (!named.isEmpty()) {
            laying = true;
            bar.selectTab(selected, false);
            laying = false;
        }
        int top = bar.getRectangle().bottom() + 4;

        search = new EditBox(this.font, this.width / 2 - 100, top, 180, 18,
                Component.translatable("gomacraft_utility.settings.search"));
        search.setHint(Component.translatable("gomacraft_utility.settings.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(text -> {
            if (!text.equals(query)) {
                query = text;
                rebuild(true);
            }
        });
        addRenderableWidget(search);

        clearSearchButton = Button.builder(Component.literal("×"), b -> {
            search.setValue("");
            refocusSearch = true;
        }).bounds(this.width / 2 + 82, top, 18, 18).build();
        addRenderableWidget(clearSearchButton);

        int listTop = top + 22;
        int bottom = this.height - 28;
        list = new RowList(this.minecraft, this.width, bottom - listTop, listTop);
        addRenderableWidget(list);

        int buttonWidth = 100;
        int x = this.width / 2 - (buttonWidth * 3 + 8) / 2;
        int y = this.height - 24;
        undoButton = Button.builder(Component.translatable("gomacraft_utility.settings.undo"), b -> {
            features.putAll(openedFeatures);
            values.putAll(openedSettings);
            rebuild(false);
        }).bounds(x, y, buttonWidth, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("gomacraft_utility.settings.undo.tooltip"))).build();
        addRenderableWidget(undoButton);
        resetButton = Button.builder(Component.translatable("gomacraft_utility.settings.reset"), b -> {
            resetVisible();
            rebuild(false);
        }).bounds(x + buttonWidth + 4, y, buttonWidth, 20).tooltip(net.minecraft.client.gui.components.Tooltip.create(
                Component.translatable("gomacraft_utility.settings.reset.tooltip"))).build();
        addRenderableWidget(resetButton);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> commit())
                .bounds(x + (buttonWidth + 4) * 2, y, buttonWidth, 20).build());
        rebuild(false);
    }

    private boolean searching() {
        return !query.isBlank();
    }

    /**
     * 最初の focus は検索欄へ。⚠ 既定(最初の部品)だとタブの帯のボタンに focus が当たり、帯はそのタブを選び直す。
     * 窓の大きさを変えると(作り直しのたびに呼ばれる)、選んでいたタブが最初のタブへ戻り、検索の語も消えていた。
     */
    @Override
    protected void setInitialFocus() {
        if (search != null) {
            setInitialFocus(search);
        } else {
            super.setInitialFocus();
        }
    }

    /** 「既定に戻す」: いま並んでいる項目だけ(触れない機能は除く —— 並べるときに {@link #shown} へ集める)。 */
    private void resetVisible() {
        for (SettingsLayout.Node node : shown) {
            reset(node);
        }
    }

    private void reset(SettingsLayout.Node node) {
        switch (node) {
            case SettingsLayout.FeatureNode f -> features.put(f.featureId(), catalog.get(f.featureId()).enabledByDefault());
            case SettingsLayout.SettingNode s -> values.put(s.setting(), s.setting().defaultValue());
            case SettingsLayout.GroupNode g -> {
            }
        }
    }

    /** 画面の今の値が既定の値と違うか(開いたときの値とではなく、既定と比べる)。 */
    private boolean changed(SettingsLayout.Node node) {
        return switch (node) {
            case SettingsLayout.FeatureNode f ->
                    Boolean.TRUE.equals(features.get(f.featureId())) != catalog.get(f.featureId()).enabledByDefault();
            case SettingsLayout.SettingNode s -> !Objects.equals(values.get(s.setting()), s.setting().defaultValue());
            case SettingsLayout.GroupNode g -> false;
        };
    }

    // ---- 並べる ----

    private void rebuild(boolean resetScroll) {
        if (list == null) {
            return;
        }
        double scroll = list.getScrollAmount();
        shown.clear();
        List<Row> rows = new ArrayList<>();
        for (SettingsLayout.Tab tab : tabs) {
            if (searching()) {
                List<Row> found = new ArrayList<>();
                add(found, tab.id(), tab.nodes(), 0, () -> true, false);
                if (tab.id().equals(SettingsLayout.DEV)) {
                    addStatus(found);
                }
                if (!found.isEmpty()) {
                    rows.add(tabHeader(Component.translatable(tab.labelKey())));
                    rows.addAll(found);
                }
            } else if (tab.id().equals(currentTab)) {
                add(rows, tab.id(), tab.nodes(), 0, () -> true, false);
                if (tab.id().equals(SettingsLayout.DEV)) {
                    addStatus(rows);
                }
            }
        }
        if (searching() && rows.isEmpty()) {
            rows.add(new TextRow(Component.translatable("gomacraft_utility.settings.no_results"), 0, COLOR_DIM, true));
        }
        list.setRows(rows);
        list.setScrollAmount(resetScroll ? 0 : scroll);
        updateButtons();
    }

    /** 見出しを開け閉めする(一覧は組み直される —— 前の行の部品はもう一覧に無い)。 */
    private void toggleHeading(String groupKey) {
        if (!collapsed.add(groupKey)) {
            collapsed.remove(groupKey);
        }
        rebuild(false);
    }

    /** 組み直した一覧の、同じ見出しへ focus を移す(次の Tab・矢印・Enter がそこから続く)。 */
    private void focusHeading(String groupKey) {
        for (Row row : list.children()) {
            if (row instanceof HeaderRow header && groupKey.equals(header.groupKey)) {
                changeFocus(ComponentPath.path(header.toggle, header, list, this));
                return;
            }
        }
    }

    private void updateButtons() {
        if (clearSearchButton != null) {
            clearSearchButton.active = !query.isEmpty();
        }
        if (undoButton != null) {
            undoButton.active = !features.equals(openedFeatures) || !values.equals(openedSettings);
        }
        if (resetButton != null) {
            boolean anyResettable = false;
            for (SettingsLayout.Node node : shown) {
                if (changed(node)) {
                    anyResettable = true;
                    break;
                }
            }
            resetButton.active = anyResettable;
        }
    }

    /** 折りたたんだ見出しの中の、戻せる項目を {@link #shown} へ足す(行は作らない)。 */
    private void collectResettable(List<SettingsLayout.Node> nodes) {
        for (SettingsLayout.Node node : nodes) {
            switch (node) {
                case SettingsLayout.FeatureNode f -> {
                    if (usable(f.featureId()) || failed(f.featureId())) {
                        shown.add(node);
                    }
                }
                case SettingsLayout.SettingNode s -> shown.add(node);
                case SettingsLayout.GroupNode g -> {
                }
            }
            collectResettable(node.children());
        }
    }

    private int countLeafNodes(List<SettingsLayout.Node> nodes) {
        int count = 0;
        for (SettingsLayout.Node node : nodes) {
            switch (node) {
                case SettingsLayout.FeatureNode f -> {
                    count++;
                    count += countLeafNodes(node.children());
                }
                case SettingsLayout.SettingNode s -> {
                    count++;
                    count += countLeafNodes(node.children());
                }
                case SettingsLayout.GroupNode g -> count += countLeafNodes(node.children());
            }
        }
        return count;
    }

    private boolean hasChangedDescendant(List<SettingsLayout.Node> nodes) {
        for (SettingsLayout.Node node : nodes) {
            boolean selfChanged = switch (node) {
                case SettingsLayout.FeatureNode f -> usable(f.featureId()) && changed(node);
                case SettingsLayout.SettingNode s -> changed(node);
                case SettingsLayout.GroupNode g -> false;
            };
            if (selfChanged || hasChangedDescendant(node.children())) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param parent   親が効いているか(描くたびに今の値で問う)
     * @param inMatch  検索で、上の段が当たっている(中身を全部出す)
     */
    private void add(List<Row> rows, String tabId, List<SettingsLayout.Node> nodes, int depth, BooleanSupplier parent,
            boolean inMatch) {
        for (SettingsLayout.Node node : nodes) {
            boolean self = inMatch || !searching() || matches(node);
            if (!self && !hasMatch(node.children())) {
                continue;
            }
            BooleanSupplier childEnabled;
            switch (node) {
                case SettingsLayout.FeatureNode f -> {
                    String id = f.featureId();
                    // 壊れた機能も切れる(ファイルへ書く。その場では何もしない —— もう止まっている)。子は触れない
                    boolean toggleable = usable(id) || failed(id);
                    if (toggleable) {
                        shown.add(node);
                    }
                    rows.add(new ControlRow(node, depth, parent, featureButton(id), toggleable, failed(id)));
                    childEnabled = () -> parent.getAsBoolean() && usable(id) && Boolean.TRUE.equals(features.get(id));
                }
                case SettingsLayout.SettingNode s -> {
                    shown.add(node);
                    rows.add(new ControlRow(node, depth, parent, settingControl(s.setting()), true, false));
                    ClientSettings.Setting<?> setting = s.setting();
                    childEnabled = () -> parent.getAsBoolean()
                            && (!(setting instanceof ClientSettings.Bool) || Boolean.TRUE.equals(values.get(setting)));
                }
                case SettingsLayout.GroupNode g -> {
                    String groupKey = depth == 0 && !searching() ? tabId + ":" + g.id() : null;
                    boolean isCollapsed = groupKey != null && collapsed.contains(groupKey);
                    int count = groupKey != null ? countLeafNodes(g.children()) : 0;
                    boolean hasChanged = groupKey != null && hasChangedDescendant(g.children());
                    rows.add(groupHeader(Component.translatable(g.labelKey()), depth, groupKey, isCollapsed,
                            count, hasChanged));
                    if (isCollapsed) {
                        // 見出しに変更の印が出るので、「既定に戻す」も中身を対象にする
                        collectResettable(g.children());
                        continue;
                    }
                    List<String> anyOf = g.anyOf();
                    childEnabled = () -> parent.getAsBoolean() && (anyOf.isEmpty()
                            || anyOf.stream().anyMatch(id -> usable(id) && Boolean.TRUE.equals(features.get(id))));
                }
            }
            add(rows, tabId, node.children(), depth + 1, childEnabled, self && searching());
        }
    }

    /** 開発者のタブの終わり: 起動時の状態(機能ごとの 1 語。起動の後に止めたものはそう添える)。 */
    private void addStatus(List<Row> rows) {
        List<Row> found = new ArrayList<>();
        for (FeatureStatus status : registry.statuses()) {
            String text = status.token();
            if (registry.isSuspended(status.id())) {
                text += " " + I18n.get("gomacraft_utility.settings.suspended");
            }
            if (searching() && !text.toLowerCase(Locale.ROOT).contains(query.toLowerCase(Locale.ROOT).strip())) {
                continue;
            }
            int color = status.state() == FeatureState.FAILED ? COLOR_FAILED
                    : status.state() == FeatureState.ON && !registry.isSuspended(status.id()) ? COLOR_TEXT : COLOR_DIM;
            found.add(new TextRow(Component.literal(text), 1, color));
        }
        if (!found.isEmpty()) {
            String groupKey = !searching() ? SettingsLayout.DEV + ":status" : null;
            boolean isCollapsed = groupKey != null && collapsed.contains(groupKey);
            rows.add(groupHeader(Component.translatable("gomacraft_utility.settings.group.status"), 0, groupKey,
                    isCollapsed, found.size(), false));
            if (!isCollapsed) {
                rows.addAll(found);
            }
        }
    }

    private boolean matches(SettingsLayout.Node node) {
        String q = query.toLowerCase(Locale.ROOT).strip();
        if (q.isEmpty()) {
            return true;
        }
        String text = I18n.get(node.labelKey());
        if (node.tooltipKey() != null) {
            text += "\n" + I18n.get(node.tooltipKey());
        }
        if (node instanceof SettingsLayout.FeatureNode f) {
            text += "\n" + f.featureId();
        }
        return text.toLowerCase(Locale.ROOT).contains(q);
    }

    private boolean hasMatch(List<SettingsLayout.Node> nodes) {
        for (SettingsLayout.Node n : nodes) {
            if (matchesOrHasMatch(n)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesOrHasMatch(SettingsLayout.Node node) {
        return matches(node) || hasMatch(node.children());
    }

    /** 入り切りを変えられるか(起動のときに有効だったか、設定で切ってあっただけ)。要る Mod が無い・壊れたものは触れない。 */
    private boolean usable(String id) {
        return registry.isLoaded(id) || registry.enableableByRestart(id);
    }

    private boolean failed(String id) {
        return registry.status(id).map(s -> s.state() == FeatureState.FAILED).orElse(false);
    }

    // ---- 操作 ----

    /** 右の操作と、今の値を操作の見た目へ写し直すもの(右クリックで既定に戻したとき —— 行を作り直さずに写す)。 */
    private record Control(AbstractWidget widget, Runnable sync) {
    }

    /** 操作の読み上げ(「項目の名前: 値」)。名前は行が描く字なので、部品は値しか知らない。切り詰めない全文を読む。 */
    private static MutableComponent named(String labelKey, Component value) {
        return CommonComponents.optionNameValue(Component.translatable(labelKey), value).copy();
    }

    private Control featureButton(String id) {
        Button button = Button.builder(CommonComponents.optionStatus(Boolean.TRUE.equals(features.get(id))), b -> {
            boolean next = !Boolean.TRUE.equals(features.get(id));
            features.put(id, next);
            b.setMessage(CommonComponents.optionStatus(next));
            updateButtons();
        }).size(SettingsLayout.CONTROL_WIDTH, 20)
                .createNarration(value -> named("gomacraft_utility.feature." + id, value.get())).build();
        return new Control(button,
                () -> button.setMessage(CommonComponents.optionStatus(Boolean.TRUE.equals(features.get(id)))));
    }

    private Control settingControl(ClientSettings.Setting<?> setting) {
        if (setting instanceof ClientSettings.Bool b) {
            Button control = Button.builder(CommonComponents.optionStatus(Boolean.TRUE.equals(values.get(b))), button -> {
                boolean next = !Boolean.TRUE.equals(values.get(b));
                values.put(b, next);
                button.setMessage(CommonComponents.optionStatus(next));
                updateButtons();
            }).size(SettingsLayout.CONTROL_WIDTH, 20)
                    .createNarration(value -> named(b.translationKey(), value.get())).build();
            return new Control(control,
                    () -> control.setMessage(CommonComponents.optionStatus(Boolean.TRUE.equals(values.get(b)))));
        }
        if (setting instanceof ClientSettings.Int i) {
            IntSlider slider = new IntSlider(i);
            return new Control(slider, slider::sync);
        }
        ClientSettings.Choice c = (ClientSettings.Choice) setting;
        Button control = Button.builder(choiceLabel(c, (String) values.get(c)), button -> {
            List<String> choices = c.choices();
            int at = choices.indexOf((String) values.get(c));
            String next = choices.get((at + 1) % choices.size());
            values.put(c, next);
            button.setMessage(choiceLabel(c, next));
            updateButtons();
        }).size(SettingsLayout.CONTROL_WIDTH, 20)
                .createNarration(value -> named(c.translationKey(), value.get())).build();
        return new Control(control, () -> control.setMessage(choiceLabel(c, (String) values.get(c))));
    }

    private static Component choiceLabel(ClientSettings.Choice c, String value) {
        return Component.translatable(c.translationKey() + "." + value);
    }

    private final class IntSlider extends AbstractSliderButton {
        private final ClientSettings.Int setting;

        IntSlider(ClientSettings.Int setting) {
            super(0, 0, SettingsLayout.CONTROL_WIDTH, 20, Component.empty(), 0);
            this.setting = setting;
            this.value = toSlider((Integer) values.get(setting));
            updateMessage();
        }

        private double toSlider(int v) {
            int span = setting.max() - setting.min();
            return span <= 0 ? 0 : (double) (v - setting.min()) / span;
        }

        /** 今の値へ写し直す。 */
        void sync() {
            this.value = toSlider((Integer) values.get(setting));
            updateMessage();
        }

        private int current() {
            return setting.min() + (int) Math.round(value * (setting.max() - setting.min()));
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(Integer.toString(current())));
        }

        /** ⚠ バニラは active を見ない。効かない項目も右クリックで focus が当たるので、矢印キーで値を変えさせない。 */
        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            return active && super.keyPressed(keyCode, scanCode, modifiers);
        }

        @Override
        protected MutableComponent createNarrationMessage() {
            return named(setting.translationKey(), super.createNarrationMessage());
        }

        @Override
        protected void applyValue() {
            values.put(setting, current());
            updateButtons();
        }
    }

    // ---- 書く ----

    @Override
    public void onClose() {
        commit(true);
    }

    /**
     * 「完了」・Esc 以外で閉じられた(切断された・蹴られたなど、ほかの画面に替えられた): 変更は捨てずに書く。
     * 知らせの画面は出さない(ほかの画面に替わったところへ割り込まない)。自分で閉じたときは書き終えている。
     */
    @Override
    public void removed() {
        super.removed();
        commit(false);
    }

    private void commit() {
        commit(true);
    }

    /** @param navigate 書いた後に、親の画面(か知らせの画面)へ移るか */
    private void commit(boolean navigate) {
        if (committed) {
            return;
        }
        committed = true;
        List<String> problems = new ArrayList<>();
        Map<String, Boolean> featureChanges = new LinkedHashMap<>();
        features.forEach((id, on) -> {
            if (!Objects.equals(openedFeatures.get(id), on)) {
                featureChanges.put(id, on);
            }
        });
        if (!featureChanges.isEmpty()) {
            try {
                FeatureConfig.write(FMLPaths.CONFIGDIR.get(), List.copyOf(catalog.values()), featureChanges);
                // 起動のときに有効だった機能は、その場で止める・動かす(起動の状態の 1 行は変えない)。書けなかったら
                // 動きも変えない(次に開いた画面がファイルの値を見せるので、画面と動きを食い違わせない)
                featureChanges.forEach(registry::setActive);
            } catch (IOException e) {
                LOGGER.warn("gomacraft_utility: 機能の入り切りを書けない(その場の入り切りもしない)", e);
                problems.add("features");
                featureChanges.clear();
            }
        }
        Map<ClientSettings.Setting<?>, Object> settingChanges = new LinkedHashMap<>();
        for (Map.Entry<ClientSettings.Setting<?>, Object> e : values.entrySet()) {
            if (!Objects.equals(openedSettings.get(e.getKey()), e.getValue())) {
                settingChanges.put(e.getKey(), e.getValue());
            }
        }
        if (!settingChanges.isEmpty()) {
            // 書くと各機能が値を写す(止めていた機能を動かし直した後に書く —— 止めている間の機能は写さない)
            try {
                settings.updateAndSave(settingChanges);
            } catch (IOException e) {
                LOGGER.warn("gomacraft_utility: 手元の設定を書けない", e);
                problems.add("settings");
            }
        }
        if (!navigate) {
            return;
        }
        // 起動し直しが要るもの: 今回入にした機能のうち、起動のときに切ってあったもの
        List<String> restart = new ArrayList<>();
        featureChanges.forEach((id, on) -> {
            if (on && !registry.isLoaded(id) && registry.enableableByRestart(id)) {
                restart.add("- " + paths.getOrDefault(id, I18n.get("gomacraft_utility.feature." + id)));
            }
        });
        if (!problems.isEmpty()) {
            // 例外の名前や手元のパスは出さない(詳細はログ)。書けたものの再起動の一覧は、失敗のときも出す
            String body = I18n.get("gomacraft_utility.settings.save_failed.detail");
            if (!restart.isEmpty()) {
                body += "\n\n" + I18n.get("gomacraft_utility.settings.restart") + "\n" + String.join("\n", restart);
            }
            this.minecraft.setScreen(new AlertScreen(() -> this.minecraft.setScreen(parent),
                    Component.translatable("gomacraft_utility.settings.save_failed"),
                    Component.literal(body), CommonComponents.GUI_OK, false));
        } else if (!restart.isEmpty()) {
            this.minecraft.setScreen(new AlertScreen(() -> this.minecraft.setScreen(parent),
                    Component.translatable("gomacraft_utility.settings.restart"),
                    // Esc で閉じない(閉じると親の画面へ戻らずゲームへ戻る)。OK で親の画面へ
                    Component.literal(String.join("\n", restart)), CommonComponents.GUI_OK, false));
        } else {
            this.minecraft.setScreen(parent);
        }
    }

    private static FeatureConfig readFeatureConfig() {
        try {
            return FeatureConfig.load(FMLPaths.CONFIGDIR.get(), Features.catalog(false));
        } catch (IOException e) {
            LOGGER.warn("gomacraft_utility: 機能の入り切りの設定を読めない(既定の値で見せる): {}", e.toString());
            return FeatureConfig.empty();
        }
    }

    // ---- 描く ----

    /**
     * ⚠ 部品を押した後、{@code ContainerEventHandler#mouseClicked} が押した部品へ focus を移すので、onPress の中で
     * 検索欄へ戻しても上書きされる。× の onPress は旗だけ立て、ここで super の後に戻す。見出しを押したときも同じ
     * (押した行は、組み直した一覧にはもう無い)。
     */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        refocusSearch = false;
        refocusHeading = null;
        boolean handled = super.mouseClicked(mouseX, mouseY, button);
        if (refocusSearch && search != null) {
            refocusSearch = false;
            setFocused(search);
        }
        if (refocusHeading != null) {
            focusHeading(refocusHeading);
            refocusHeading = null;
        }
        if (getFocused() != list) {
            leaveList();
        }
        return handled;
    }

    /**
     * 一覧の外を押したら、一覧の中に残った focus を外す。バニラは画面の focus を移すだけで、行の中の部品は focus が
     * 当たったまま(枠が 2 つ見え、キーで戻ると前の行の続きから動く)。
     */
    private void leaveList() {
        Row row = list == null ? null : list.getFocused();
        if (row != null) {
            row.setFocused(null);
            list.setFocused(null);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        hovered = null;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hovered != null) {
            List<FormattedCharSequence> lines = hovered.tooltip();
            if (!lines.isEmpty()) {
                setTooltipForNextRenderPass(lines);
            }
        }
    }

    private List<FormattedCharSequence> wrap(String text) {
        List<FormattedCharSequence> out = new ArrayList<>();
        for (String line : TextWrap.wrap(text, c -> this.font.width(Character.toString(c)), TOOLTIP_WIDTH)) {
            out.add(Component.literal(line).getVisualOrderText());
        }
        return out;
    }

    /** タブの見出しだけを持つ(中身は画面の 1 つの一覧が、選んだタブで並べ替える)。 */
    private static final class NamedTab implements Tab {
        private final String id;
        private final Component title;

        NamedTab(String id, Component title) {
            this.id = id;
            this.title = title;
        }

        @Override
        public Component getTabTitle() {
            return title;
        }

        @Override
        public void visitChildren(java.util.function.Consumer<AbstractWidget> consumer) {
        }

        @Override
        public void doLayout(ScreenRectangle rectangle) {
        }
    }

    private final class RowList extends ContainerObjectSelectionList<Row> {
        RowList(Minecraft minecraft, int width, int height, int top) {
            super(minecraft, width, height, top, ROW_HEIGHT);
        }

        void setRows(List<Row> rows) {
            replaceEntries(rows);
        }

        @Override
        public int getRowWidth() {
            return SettingsLayout.ROW_WIDTH;
        }

        /** 右クリックも行へ渡す(既定に戻す)。既定は左だけ。 */
        @Override
        protected boolean isValidMouseClick(int button) {
            return button == 0 || button == 1;
        }
    }

    private abstract class Row extends ContainerObjectSelectionList.Entry<Row> {
        final int depth;

        Row(int depth) {
            this.depth = depth;
        }

        List<FormattedCharSequence> tooltip() {
            return List.of();
        }

        /** 木の線(親から子への ┗ の形)と、字の左の端。 */
        int drawGuide(GuiGraphics graphics, int top, int left, int height) {
            int x = left + SettingsLayout.GAP + depth * SettingsLayout.INDENT;
            if (depth > 0) {
                int gx = x - SettingsLayout.INDENT + 3;
                int mid = top + height / 2;
                graphics.fill(gx, top - 2, gx + 1, mid + 1, COLOR_GUIDE);
                graphics.fill(gx, mid, x - 2, mid + 1, COLOR_GUIDE);
            }
            return x;
        }
    }

    private HeaderRow tabHeader(Component label) {
        return new HeaderRow(label, 0, true, null, false, 0, false);
    }

    private HeaderRow groupHeader(Component label, int depth, String groupKey, boolean isCollapsed, int itemCount,
            boolean hasChanged) {
        return new HeaderRow(label, depth, false, groupKey, isCollapsed, itemCount, hasChanged);
    }

    /**
     * 見出し(まとまり・検索の結果のタブの名前)。太字と、右の端まで伸びる線で描く(操作を持つ行と分ける)。タブの名前は、
     * 行を帯で塗って、まとまりの見出しとも分ける。トップレベルの見出しは、クリックか、Tab・矢印で移って Enter・Space で
     * 折りたためる。
     */
    private final class HeaderRow extends Row {
        private final Component text;
        private final boolean tab;
        private final String groupKey;
        private final boolean isCollapsed;
        private final int itemCount;
        private final boolean hasChanged;
        /** 折りたためる見出しだけが持つ。折りたためなければ null。 */
        private final HeadingToggle toggle;

        private HeaderRow(Component label, int depth, boolean tab, String groupKey, boolean isCollapsed,
                int itemCount, boolean hasChanged) {
            super(depth);
            String title = groupKey != null ? (isCollapsed ? "▶ " : "▼ ") + label.getString() : label.getString();
            this.text = Component.literal(title).withStyle(ChatFormatting.BOLD);
            this.tab = tab;
            this.groupKey = groupKey;
            this.isCollapsed = isCollapsed;
            this.itemCount = itemCount;
            this.hasChanged = hasChanged;
            this.toggle = groupKey != null ? new HeadingToggle(label, groupKey, isCollapsed) : null;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                int mouseY, boolean hovering, float partialTick) {
            if (toggle != null) {
                toggle.setRectangle(width, height, left, top);
                toggle.render(graphics, mouseX, mouseY, partialTick);
            }
            if (tab) {
                graphics.fill(left, top + 1, left + width, top + height - 1, COLOR_TAB_BAND);
            } else if (hovering && groupKey != null) {
                graphics.fill(left, top, left + width, top + height, COLOR_ROW_HOVER);
            }
            int x = drawGuide(graphics, top, left, height);
            if (isCollapsed && hasChanged) {
                graphics.fill(left + 1, top + 3, left + 3, top + height - 3, COLOR_CHANGED_DIM);
            }
            int y = top + (height - 8) / 2;
            graphics.drawString(font, text, x, y, tab ? COLOR_TEXT : COLOR_HEADER);
            // ⚠ 字の並び(FormattedCharSequence)で測る。Component のままだと、Emojiful が書式を落として測り(太字は 1 字に
            // つき 1 広い)、件数と線が名前に重なる
            int textEnd = x + font.width(text.getVisualOrderText());
            if (isCollapsed) {
                String suffix = " (" + itemCount + ")";
                graphics.drawString(font, suffix, textEnd, y, COLOR_DIM);
                textEnd += font.width(suffix);
            }
            int lineStart = textEnd + 4;
            int lineEnd = left + width - SettingsLayout.GAP;
            if (!tab && lineStart < lineEnd) {
                graphics.fill(lineStart, y + 4, lineEnd, y + 5, COLOR_GUIDE);
            }
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (groupKey != null && button == 0) {
                toggleHeading(groupKey);
                refocusHeading = groupKey;
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            return false;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return toggle == null ? List.of() : List.of(toggle);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return toggle == null ? List.of() : List.of(toggle);
        }
    }

    /**
     * 見出しの行の、キーと読み上げの受け手。字と線は行が描き、マウスも行が受ける(当たりは行の間のすき間も含む)。
     * ここが描くのは、キーで移ってきたときの枠だけ。
     */
    private final class HeadingToggle extends AbstractButton {
        private final String groupKey;
        private final boolean isCollapsed;

        HeadingToggle(Component label, String groupKey, boolean isCollapsed) {
            super(0, 0, 0, 0, label);
            this.groupKey = groupKey;
            this.isCollapsed = isCollapsed;
        }

        @Override
        public void onPress() {
            toggleHeading(groupKey);
            focusHeading(groupKey);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (isFocused() && minecraft.getLastInputType().isKeyboard()) {
                graphics.renderOutline(getX(), getY(), getWidth(), getHeight(), COLOR_TEXT);
            }
        }

        /** 名前と、開いているか閉じているか(記号の ▶・▼ は読ませない)。 */
        @Override
        protected MutableComponent createNarrationMessage() {
            return Component.translatable(isCollapsed ? "gomacraft_utility.settings.heading.collapsed"
                    : "gomacraft_utility.settings.heading.expanded", getMessage());
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            defaultButtonNarrationText(output);
        }
    }

    /** 字だけの行(開発者のタブの起動時の状態、検索の該当なし)。 */
    private final class TextRow extends Row {
        private final Component text;
        private final int color;
        private final boolean centered;

        TextRow(Component text, int depth, int color) {
            this(text, depth, color, false);
        }

        TextRow(Component text, int depth, int color, boolean centered) {
            super(depth);
            this.text = text;
            this.color = color;
            this.centered = centered;
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                int mouseY, boolean hovering, float partialTick) {
            int x = drawGuide(graphics, top, left, height);
            String shown = font.plainSubstrByWidth(text.getString(), left + width - x - 2);
            int y = top + (height - 8) / 2;
            if (centered) {
                graphics.drawCenteredString(font, shown, left + width / 2, y, color);
            } else {
                graphics.drawString(font, shown, x, y, color);
            }
            if (hovering && shown.length() < text.getString().length()) {
                hovered = this;
            }
        }

        @Override
        List<FormattedCharSequence> tooltip() {
            return wrap(text.getString());
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    /** 名前と、右の操作(入り切り・数・選ぶ語)。 */
    private final class ControlRow extends Row {
        private final SettingsLayout.Node node;
        private final BooleanSupplier parent;
        private final AbstractWidget control;
        private final Runnable sync;
        private final boolean usable;
        private final boolean failed;
        private final Component label;
        private boolean labelTruncated;

        ControlRow(SettingsLayout.Node node, int depth, BooleanSupplier parent, Control control,
                boolean usable, boolean failed) {
            super(depth);
            this.node = node;
            this.parent = parent;
            this.control = control.widget();
            this.sync = control.sync();
            this.usable = usable;
            this.failed = failed;
            this.label = Component.translatable(node.labelKey());
        }

        /** 既定から変えたか(触れない機能は数えない —— 戻す手段が無い)。描くたびに今の値で問う。 */
        private boolean changed() {
            return usable && SettingsScreen.this.changed(node);
        }

        @Override
        public void render(GuiGraphics graphics, int index, int top, int left, int width, int height, int mouseX,
                int mouseY, boolean hovering, float partialTick) {
            if (hovering) {
                graphics.fill(left, top, left + width, top + height, COLOR_ROW_HOVER);
            }
            boolean enabled = usable && parent.getAsBoolean();
            boolean changed = changed();
            int x = drawGuide(graphics, top, left, height);
            if (changed) {
                // 行の左の余白(字下げの前)に縦の印
                graphics.fill(left + 1, top + 3, left + 3, top + height - 3, enabled ? COLOR_CHANGED : COLOR_CHANGED_DIM);
            }
            int color = failed ? COLOR_FAILED : !enabled ? COLOR_DIM : changed ? COLOR_CHANGED : COLOR_TEXT;
            int controlX = left + width - SettingsLayout.CONTROL_WIDTH - SettingsLayout.GAP;
            int maxLabelWidth = Math.max(0, controlX - x - SettingsLayout.GAP);
            String rawLabel = label.getString();
            String shownLabel = rawLabel;
            if (font.width(rawLabel) > maxLabelWidth) {
                String ellipsis = "…";
                int targetWidth = Math.max(0, maxLabelWidth - font.width(ellipsis));
                shownLabel = font.plainSubstrByWidth(rawLabel, targetWidth) + ellipsis;
            }
            graphics.drawString(font, shownLabel, x, top + (height - 8) / 2, color);
            labelTruncated = !shownLabel.equals(rawLabel);
            control.active = enabled;
            control.setX(controlX);
            control.setY(top);
            control.render(graphics, mouseX, mouseY, partialTick);
            if (hovering) {
                hovered = this;
            }
        }

        @Override
        List<FormattedCharSequence> tooltip() {
            StringBuilder text = new StringBuilder();
            if (labelTruncated) {
                text.append(label.getString());
            }
            if (node.tooltipKey() != null && I18n.exists(node.tooltipKey())) {
                append(text, I18n.get(node.tooltipKey()));
            }
            if (node instanceof SettingsLayout.FeatureNode && failed) {
                append(text, I18n.get("gomacraft_utility.settings.failed"));
            } else if (node instanceof SettingsLayout.FeatureNode && !usable) {
                append(text, I18n.get("gomacraft_utility.settings.unavailable"));
            }
            if (changed()) {
                append(text, I18n.get("gomacraft_utility.settings.changed"));
            }
            return text.isEmpty() ? List.of() : wrap(text.toString());
        }

        /** 右クリック: 変えた項目を既定に戻す(「完了」まで書かないのは、ほかの操作と同じ)。 */
        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 1) {
                if (!changed()) {
                    return false;
                }
                reset(node);
                sync.run();
                updateButtons();
                // ⚠ 押した行には一覧が focus を移す。中の部品に当てておかないと、次の矢印キーで例外になりゲームが落ちる
                setFocused(control);
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        private void append(StringBuilder text, String line) {
            if (!text.isEmpty()) {
                text.append('\n');
            }
            text.append(line);
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(control);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(control);
        }
    }
}
