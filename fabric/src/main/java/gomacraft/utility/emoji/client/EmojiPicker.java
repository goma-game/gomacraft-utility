package gomacraft.utility.emoji.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiTable;
import gomacraft.utility.emoji.EmojiTable.Emoji;
import gomacraft.utility.emoji.EmojiText;
import gomacraft.utility.emoji.UnicodeEmojis;
import gomacraft.utility.mixin.chat_emoji.KeyboardHandlerAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * 文字の欄に付ける、絵文字の選び口と候補。チャットの入力欄({@link ChatBar})と、スクリーンショットの投稿の確認画面で使う。
 *
 * <p>候補は {@code :} を打つと欄の上に出る。Tab で入れ、上下で選び、Esc で閉じる(バニラのチャットの候補と同じ)。Enter は
 * 使わない(送る・投稿するに渡す)。欄に入る文は {@code :名前: } で、欄の中では絵にしない(欄のカーソルの位置は素の文の幅で
 * 決まるので、ずれる)。
 *
 * <p>使う側は、画面の {@code init} のたびに {@link #attach} を呼び、キー・字・マウスを自分の処理より先に渡す(true が返れば
 * 使い終わっている)。{@link #render} は画面のいちばん最後に呼ぶ。
 */
public final class EmojiPicker {
    /** 選び口を開くボタンの絵(GUI の sprite)。 */
    public static final Identifier ICON = Identifier.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "emoji");

    private static final int CELL = 15;
    private static final int IMAGE = 12;
    private static final int COLUMNS = 10;
    private static final int MAX_ROWS = 7;
    private static final int PAD = 4;
    private static final int HEADER = 14;
    private static final int FOOTER = 12;
    private static final int LINES = 8;
    private static final int LINE_H = 13;

    private static final int BACKGROUND = 0xF0141414;
    private static final int BORDER = 0xFF505050;
    private static final int FIELD = 0xFF000000;
    private static final int SELECTED = 0x60FFFFFF;
    private static final int LOADING = 0x30FFFFFF;
    private static final int TEXT = 0xFFE0E0E0;
    private static final int DIM = 0xFF909090;

    private EditBox box;
    private int right;

    private boolean open;
    /** いまの押しで、外を押したので閉じたか(同じ押しが開くボタンに届いても、開き直さない)。 */
    private boolean closedByClick;
    private EditBox search;
    /** 見出しと中身。カスタム絵文字(Discord のサーバごと)の後ろに、ふつうの絵文字の分類が並ぶ。 */
    private record Section(String title, List<Emoji> emojis) {
    }

    private List<Section> sections = List.of();
    /** {@link #sections} の元。 */
    private EmojiTable shown = EmojiTable.EMPTY;
    /** 印の列の、先頭に出すまとまり。 */
    private int firstGroup;
    /** 見せる段と、まとまりごとの始まりの段。 */
    private List<Row> content = List.of();
    private final List<Integer> groupRows = new ArrayList<>();
    /** 探して見つかったもの(探していなければ空)。 */
    private List<Emoji> found = List.of();
    private int firstRow;

    /** 候補(出していなければ空)と、置き換える文の始まり。 */
    private List<Emoji> matches = List.of();
    private int typedFrom;
    private int selected;
    private int firstLine;
    /** 候補を作ったときの欄の文とカーソル(替わったら作り直す)。 */
    private String seenValue = "";
    private int seenCursor = -1;
    /** 次に欄の文が替わっても、打った字ではない(履歴から呼び戻した・開いたときに入っていた)。候補を出さない。 */
    private boolean recalled = true;

    private EmojiPicker() {
    }

    /** 使えなければ null(機能が切・サーバから一覧が届いていない)。 */
    public static EmojiPicker create() {
        return EmojiClient.table().isEmpty() ? null : new EmojiPicker();
    }

    /** 欄に結び付ける。一覧は、右端を {@code right} に揃えて欄の上に開く。 */
    public void attach(EditBox target, int right) {
        EditBox old = search;
        String query = old == null ? "" : old.getValue();
        this.box = target;
        if (target instanceof EmojiInput.Box input) {
            input.gomacraftUtility$showEmojis();
        }
        if (old != null) {
            // 検索欄は作り直す。選んでいたなら、焦点を欄へ戻す(戻さないと、どの欄にも字が入らない)
            focusSearch(false);
        }
        this.right = right;
        this.seenCursor = -1;
        this.shown = EmojiClient.table();
        this.sections = sections();
        search = new EditBox(Minecraft.getInstance().font, left() + PAD + 3, top() + PAD + 2,
                right - left() - PAD * 2 - 6, 10, text("search", "Search"));
        Screen screen = Minecraft.getInstance().gui.screen();
        if (old != null && screen != null && screen.getFocused() == old) {
            // 検索欄を作り直したので、画面の焦点を古い欄に残さない
            screen.setFocused(box);
        }
        search.setBordered(false);
        search.setMaxLength(64);
        search.setHint(text("search", "Search").copy().withStyle(EditBox.SEARCH_HINT_STYLE));
        search.setResponder(this::filter);
        search.setValue(query);
        filter(query);
    }

    /**
     * 検索欄の焦点を動かす。⚠ 26.x は、欄の焦点が外れると日本語入力を止める。外したら、結び付けた欄の焦点を入れ直して、
     * 続けて日本語を打てるようにする(焦点の無い検索欄を「外す」だけでも止まるので、変わるときだけ動かす)。
     */
    private void focusSearch(boolean on) {
        if (search.isFocused() == on) {
            return;
        }
        if (on) {
            // 焦点が在る欄にはカーソルが出る。結び付けた欄からは外す(チャットの欄は、外せないようにしてある)
            box.setCanLoseFocus(true);
            box.setFocused(false);
        }
        search.setFocused(on);
        if (!on) {
            box.setFocused(true);
            box.setCanLoseFocus(!(Minecraft.getInstance().gui.screen() instanceof ChatScreen));
        }
    }

    /**
     * 画面の焦点を、検索欄と結び付けた欄の間で合わせる(変換の途中の字は、画面の焦点の部品に出る)。ほかの部品(ベッドの中の
     * 「ベッドから出る」など)に在る焦点は動かさない。
     */
    void followFocus(Screen screen) {
        if (open && search.isFocused()) {
            if (screen.getFocused() != search) {
                screen.setFocused(search);
            }
        } else if (screen.getFocused() == search) {
            screen.setFocused(box);
        }
    }

    /** 日本語などの変換の途中か(どの欄でも)。 */
    private static boolean composing() {
        return Minecraft.getInstance().keyboardHandler instanceof KeyboardHandlerAccessor keyboard
                && keyboard.gomacraftUtility$lastPreedit() != null;
    }

    private static List<Section> sections() {
        List<Section> out = new ArrayList<>();
        for (EmojiTable.Group group : EmojiClient.table().groups()) {
            out.add(new Section(group.name().isEmpty() ? text("group.custom", "Discord").getString() : group.name(),
                    group.emojis()));
        }
        for (UnicodeEmojis.Group group : EmojiClient.unicode().groups()) {
            // 同じ名前のカスタム絵文字が在れば、入れても出るのはカスタムのほうなので、並べない
            List<Emoji> emojis = group.emojis().stream()
                    .filter(emoji -> EmojiClient.table().get(emoji.name()) == null).toList();
            if (!emojis.isEmpty()) {
                out.add(new Section(text("group." + group.key(), group.key()).getString(), emojis));
            }
        }
        return out;
    }

    public boolean isOpen() {
        return open;
    }

    public void toggle() {
        if (closedByClick) {
            closedByClick = false;
            return;
        }
        open = !open;
        focusSearch(false);
        if (open) {
            search.setValue("");
            filter("");
        }
    }

    private static Component text(String key, String fallback) {
        return Component.translatableWithFallback("gomacraft_utility.emoji." + key, fallback);
    }

    // ---- 選び口

    /** 選び口の 1 段。見出し({@code title})か、絵文字の並び。 */
    private record Row(String title, List<Emoji> emojis) {
    }

    private int rows() {
        return Mth.clamp((box.getY() - 8 - PAD * 2 - HEADER - FOOTER) / CELL, 2, MAX_ROWS);
    }

    private int left() {
        return right - (PAD * 2 + strip() + COLUMNS * CELL + 4);
    }

    /** 左の、まとまり(Discord のサーバ)の印の列の幅。まとまりが 1 つなら出さない。 */
    private int strip() {
        return sections.size() > 1 ? CELL + 4 : 0;
    }

    private int top() {
        return box.getY() - 5 - (PAD * 2 + HEADER + rows() * CELL + FOOTER);
    }

    private int gridTop() {
        return top() + PAD + HEADER;
    }

    /** 並べ直す。探しているときは全部のまとまりを通して並べ、見出しは出さない。 */
    private void filter(String query) {
        List<Row> lines = new ArrayList<>();
        groupRows.clear();
        for (Section section : sections) {
            groupRows.add(lines.size());
            if (sections.size() > 1) {
                lines.add(new Row(section.title(), List.of()));
            }
            addRows(lines, section.emojis());
        }
        found = List.of();
        if (!query.isBlank()) {
            found = EmojiClient.searchWithJapanese(query.strip());
            lines.clear();
            addRows(lines, found);
        }
        content = lines;
        scrollTo(0);
    }

    private static void addRows(List<Row> lines, List<Emoji> emojis) {
        for (int i = 0; i < emojis.size(); i += COLUMNS) {
            lines.add(new Row(null, emojis.subList(i, Math.min(emojis.size(), i + COLUMNS))));
        }
    }

    private boolean searching() {
        return !search.getValue().isBlank();
    }

    /** いちばん下まで送ったときの先頭の段。最後のまとまりの見出しも先頭まで送れる(印を押した所が先頭に来る)。 */
    private int lastFirstRow() {
        int last = content.size() - rows();
        return Math.max(0, searching() || strip() == 0 ? last : Math.max(last, groupRows.getLast()));
    }

    /** 先頭の段が入っているまとまり。 */
    private int currentGroup() {
        int group = 0;
        while (group + 1 < groupRows.size() && groupRows.get(group + 1) <= firstRow) {
            group++;
        }
        return group;
    }

    /** 段を送る。印の列も、今のまとまりが見えるように送る。 */
    private void scrollTo(int row) {
        firstRow = Mth.clamp(row, 0, lastFirstRow());
        int current = currentGroup();
        firstGroup = Mth.clamp(firstGroup, current - rows() + 1, current);
    }

    private boolean inPanel(double x, double y) {
        return open && x >= left() && x < right && y >= top() && y < box.getY() - 5;
    }

    /** マウスの下の絵文字。無ければ null。 */
    private Emoji at(double x, double y) {
        int column = Mth.floor((x - left() - PAD - strip()) / CELL);
        int row = Mth.floor((y - gridTop()) / CELL);
        if (!open || column < 0 || column >= COLUMNS || row < 0 || row >= rows() || firstRow + row >= content.size()) {
            return null;
        }
        List<Emoji> emojis = content.get(firstRow + row).emojis();
        return column < emojis.size() ? emojis.get(column) : null;
    }

    /** マウスの下の、まとまりの印。無ければ -1。 */
    private int groupAt(double x, double y) {
        int row = Mth.floor((y - gridTop()) / CELL);
        if (!open || strip() == 0 || x < left() + PAD || x >= left() + PAD + CELL || row < 0 || row >= rows()) {
            return -1;
        }
        int group = firstGroup + row;
        return group < groupRows.size() ? group : -1;
    }

    private void renderPanel(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        int x = left();
        int y = top();
        int bottom = box.getY() - 5;
        graphics.fill(x, y, right, bottom, BACKGROUND);
        graphics.outline(x, y, right - x, bottom - y, BORDER);
        graphics.fill(x + PAD, y + PAD, right - PAD, y + PAD + HEADER - 3, FIELD);
        search.extractRenderState(graphics, mouseX, mouseY, 0);
        renderGroups(graphics, mouseX, mouseY);

        Emoji hovered = at(mouseX, mouseY);
        int gridLeft = x + PAD + strip();
        int gridTop = gridTop();
        for (int row = 0; row < Math.min(rows(), content.size() - firstRow); row++) {
            Row line = content.get(firstRow + row);
            int cellY = gridTop + row * CELL;
            if (line.title() != null) {
                graphics.text(font, font.plainSubstrByWidth(line.title(), COLUMNS * CELL - 2), gridLeft + 1, cellY + 4,
                        DIM);
            }
            for (int column = 0; column < line.emojis().size(); column++) {
                Emoji emoji = line.emojis().get(column);
                int cellX = gridLeft + column * CELL;
                if (emoji == hovered) {
                    graphics.fill(cellX, cellY, cellX + CELL, cellY + CELL, SELECTED);
                }
                drawImage(graphics, emoji, cellX + 1, cellY + 1);
            }
        }
        if (content.isEmpty()) {
            graphics.text(font, text("none", "No emoji found"), gridLeft + 2, gridTop + 4, DIM);
        }
        int lastRow = lastFirstRow();
        if (lastRow > 0) {
            int track = rows() * CELL;
            int thumb = Math.max(8, track * rows() / (lastRow + rows()));
            int thumbY = gridTop + (track - thumb) * firstRow / lastRow;
            graphics.fill(right - PAD - 1, thumbY, right - PAD + 1, thumbY + thumb, DIM);
        }
        if (hovered != null) {
            String japanese = Minecraft.getInstance().getLanguageManager().getSelected().equals("ja_jp")
                    ? EmojiClient.unicode().japaneseName(hovered) : "";
            // 日本語の名前を先に出す(英語の名前は長い物が多く、後ろが切れてよい)
            String label = (japanese.isEmpty() ? "" : japanese + "  ") + ":" + hovered.name() + ":";
            graphics.text(font, font.plainSubstrByWidth(label, right - PAD - gridLeft - 2), gridLeft + 2,
                    bottom - FOOTER + 1, TEXT);
        }
    }

    /** まとまりの印。その 1 つ目の絵文字で見せる(Emojiful の選び口と同じ)。 */
    private void renderGroups(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (strip() == 0) {
            return;
        }
        int x = left() + PAD;
        int hovered = groupAt(mouseX, mouseY);
        int first = firstGroup;
        for (int i = first; i < Math.min(groupRows.size(), first + rows()); i++) {
            int y = gridTop() + (i - first) * CELL;
            if (i == hovered || (i == currentGroup() && !searching())) {
                graphics.fill(x, y, x + CELL, y + CELL, SELECTED);
            }
            drawImage(graphics, sections.get(i).emojis().getFirst(), x + 1, y + 1);
        }
        graphics.fill(x + CELL + 1, gridTop(), x + CELL + 2, gridTop() + rows() * CELL, BORDER);
        if (hovered >= 0) {
            graphics.setTooltipForNextFrame(Component.literal(sections.get(hovered).title()), mouseX, mouseY);
        }
    }

    private static void drawImage(GuiGraphicsExtractor graphics, Emoji emoji, int x, int y) {
        int size = Math.max(1, IMAGE * Minecraft.getInstance().getWindow().getGuiScale());
        EmojiImages.Scaled image = EmojiImages.usable(emoji.id())
                ? EmojiImages.get(emoji.id(), emoji.animated(), size) : null;
        if (image == null) {
            graphics.fill(x + 2, y + 2, x + IMAGE - 2, y + IMAGE - 2, LOADING);
        } else {
            float v0 = image.top();
            graphics.blit(image.location(), x, y, x + IMAGE, y + IMAGE, 0, 1, v0, v0 + image.height());
        }
    }

    // ---- 候補

    private boolean suggesting() {
        String value = box.getValue();
        int cursor = box.getCursorPosition();
        if (cursor != seenCursor || !value.equals(seenValue)) {
            seenValue = value;
            seenCursor = cursor;
            selected = 0;
            firstLine = 0;
            // コマンドには出さない(バニラの候補と Tab・上下を取り合う)
            typedFrom = recalled || value.startsWith("/") ? -1 : EmojiText.typingStart(value.substring(0, cursor));
            matches = typedFrom < 0 ? List.of() : EmojiClient.search(value.substring(typedFrom + 1, cursor));
        }
        return !matches.isEmpty() && box.isFocused() && !(open && search.isFocused());
    }

    private void select(int index) {
        selected = Math.floorMod(index, matches.size());
        firstLine = Mth.clamp(firstLine, selected - LINES + 1, selected);
    }

    private int linesWidth(Font font) {
        int width = 0;
        for (int i = firstLine; i < Math.min(matches.size(), firstLine + LINES); i++) {
            width = Math.max(width, font.width(":" + matches.get(i).name() + ":"));
        }
        return width + IMAGE + 10;
    }

    private int linesLeft(Font font) {
        // 開いている選び口に重ねない
        int limit = open ? left() - 2 : right;
        return Math.max(2, Math.min(box.getScreenX(typedFrom), limit - linesWidth(font)));
    }

    private int linesTop() {
        return box.getY() - 5 - Math.min(LINES, matches.size()) * LINE_H;
    }

    /** マウスの下の候補の番号。無ければ -1。 */
    private int lineAt(double x, double y) {
        Font font = Minecraft.getInstance().font;
        int line = Mth.floor((y - linesTop()) / LINE_H);
        if (x < linesLeft(font) || x >= linesLeft(font) + linesWidth(font) || line < 0
                || line >= Math.min(LINES, matches.size())) {
            return -1;
        }
        return firstLine + line;
    }

    private void renderLines(GuiGraphicsExtractor graphics, Font font) {
        int x = linesLeft(font);
        int width = linesWidth(font);
        int y = linesTop();
        graphics.fill(x, y, x + width, box.getY() - 5, BACKGROUND);
        for (int i = firstLine; i < Math.min(matches.size(), firstLine + LINES); i++, y += LINE_H) {
            Emoji emoji = matches.get(i);
            if (i == selected) {
                graphics.fill(x, y, x + width, y + LINE_H, SELECTED);
            }
            drawImage(graphics, emoji, x + 2, y);
            graphics.text(font, ":" + emoji.name() + ":", x + IMAGE + 6, y + 3, i == selected ? 0xFFFFFFFF : TEXT);
        }
    }

    // ---- 入れる

    /** {@code from} からカーソルまで(同じなら、選んでいる文)を絵文字の文に替える。欄に入りきらなければ何もしない。 */
    private void insert(Emoji emoji, int from) {
        String value = box.getValue();
        int cursor = box.getCursorPosition();
        if (from != cursor) {
            box.setHighlightPos(from);
        }
        String typed = ":" + emoji.name() + ": ";
        int before = Math.min(from, cursor - box.getHighlighted().length());
        if (EmojiText.inCoordinates(emoji.name(), value, before, value.length())) {
            // 数字のすぐ後ろだと、座標と見て絵にならない
            typed = " " + typed;
        }
        box.insertText(typed);
        if (!box.getValue().substring(0, box.getCursorPosition()).endsWith(typed)) {
            box.setValue(value);
            box.setCursorPosition(cursor);
            box.setHighlightPos(cursor);
        }
    }

    // ---- 画面から呼ぶ

    public void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        closedByClick = false;
        if (shown != EmojiClient.table()) {
            // 開いている間に、別の一覧が届いた
            attach(box, right);
        }
        if (open) {
            graphics.nextStratum();
            renderPanel(graphics, font, mouseX, mouseY);
        }
        if (suggesting()) {
            graphics.nextStratum();
            renderLines(graphics, font);
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        closedByClick = false;
        if (suggesting()) {
            int line = lineAt(event.x(), event.y());
            if (line >= 0) {
                insert(matches.get(line), typedFrom);
                return true;
            }
        }
        if (!inPanel(event.x(), event.y())) {
            if (open) {
                // 外を押したら閉じる。押しは使わない(下のボタンや欄にそのまま届く)
                toggle();
                closedByClick = true;
            }
            return false;
        }
        int group = groupAt(event.x(), event.y());
        if (group >= 0) {
            search.setValue("");
            focusSearch(false);
            scrollTo(groupRows.get(group));
            return true;
        }
        Emoji emoji = at(event.x(), event.y());
        boolean onSearch = event.y() < top() + PAD + HEADER;
        focusSearch(onSearch);
        if (onSearch) {
            search.onClick(event, doubled);
        } else if (emoji != null) {
            insert(emoji, box.getCursorPosition());
        }
        return true;
    }

    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (suggesting() && lineAt(x, y) >= 0) {
            firstLine = Mth.clamp(firstLine - (int) Math.signum(scrollY), 0, Math.max(0, matches.size() - LINES));
            selected = Mth.clamp(selected, firstLine, firstLine + LINES - 1);
            return true;
        }
        if (!inPanel(x, y)) {
            return false;
        }
        int step = (int) Math.signum(scrollY);
        if (strip() > 0 && x < left() + PAD + strip()) {
            firstGroup = Mth.clamp(firstGroup - step, 0, Math.max(0, groupRows.size() - rows()));
        } else {
            scrollTo(firstRow - step);
        }
        return true;
    }

    public boolean keyPressed(KeyEvent event) {
        if (composing()) {
            // 変換を決める Enter などで、候補や見つかったものを入れない。探す欄の変換なら、後ろの画面にも渡さない
            return open && search.isFocused();
        }
        if (suggesting()) {
            if (event.isCycleFocus()) {
                insert(matches.get(selected), typedFrom);
                return true;
            }
            if (event.isUp() || event.isDown()) {
                select(selected + (event.isUp() ? -1 : 1));
                return true;
            }
            if (event.isEscape()) {
                matches = List.of();
                return true;
            }
        }
        if (event.isUp() || event.isDown()) {
            recalled = true;
        } else if (event.key() == GLFW.GLFW_KEY_BACKSPACE || event.key() == GLFW.GLFW_KEY_DELETE || event.isPaste()
                || event.isCut()) {
            recalled = false;
        }
        if (!open) {
            return false;
        }
        if (event.isEscape()) {
            toggle();
            return true;
        }
        if (!search.isFocused()) {
            return false;
        }
        if (event.isConfirmation()) {
            if (!found.isEmpty()) {
                insert(found.getFirst(), box.getCursorPosition());
            }
        } else {
            search.keyPressed(event);
        }
        // 探す字を打っている間は、後ろの欄や画面のキーを動かさない
        return true;
    }

    public boolean charTyped(CharacterEvent event) {
        recalled = false;
        return open && search.isFocused() && search.charTyped(event);
    }

    public boolean preeditUpdated(PreeditEvent event) {
        return open && search.isFocused() && search.preeditUpdated(event);
    }
}
