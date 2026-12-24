package gomacraft.utility.emoji.client;

import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiTable;
import gomacraft.utility.emoji.EmojiTable.Emoji;
import gomacraft.utility.emoji.EmojiText;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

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
    private static final int PANEL_W = PAD * 2 + COLUMNS * CELL + 4;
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
    private EditBox search;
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

    private EmojiPicker() {
    }

    /** 使えなければ null(機能が切・サーバから一覧が届いていない)。 */
    public static EmojiPicker create() {
        return EmojiClient.table().isEmpty() ? null : new EmojiPicker();
    }

    /** 欄に結び付ける。一覧は、右端を {@code right} に揃えて欄の上に開く。 */
    public void attach(EditBox target, int right) {
        String query = search == null ? "" : search.getValue();
        this.box = target;
        this.right = right;
        this.seenCursor = -1;
        search = new EditBox(Minecraft.getInstance().font, left() + PAD + 3, top() + PAD + 2,
                PANEL_W - PAD * 2 - 6, 10, text("search", "Search"));
        search.setBordered(false);
        search.setMaxLength(32);
        search.setHint(text("search", "Search").copy().withStyle(EditBox.SEARCH_HINT_STYLE));
        search.setResponder(this::filter);
        search.setValue(query);
        filter(query);
    }

    public boolean isOpen() {
        return open;
    }

    public void toggle() {
        open = !open;
        search.setFocused(false);
        if (open) {
            search.setValue("");
            filter("");
        }
    }

    private static Component text(String key, String fallback) {
        return Component.translatableWithFallback("gomacraft_utility.emoji." + key, fallback);
    }

    // ---- 選び口

    private int rows() {
        return Mth.clamp((box.getY() - 8 - PAD * 2 - HEADER - FOOTER) / CELL, 2, MAX_ROWS);
    }

    private int left() {
        return right - PANEL_W;
    }

    private int top() {
        return box.getY() - 5 - (PAD * 2 + HEADER + rows() * CELL + FOOTER);
    }

    private void filter(String query) {
        EmojiTable table = EmojiClient.table();
        found = query.isBlank() ? table.all() : table.search(query.strip());
        firstRow = 0;
    }

    private int lastFirstRow() {
        return Math.max(0, (found.size() + COLUMNS - 1) / COLUMNS - rows());
    }

    private boolean inPanel(double x, double y) {
        return open && x >= left() && x < right && y >= top() && y < box.getY() - 5;
    }

    /** マウスの下の絵文字。無ければ null。 */
    private Emoji at(double x, double y) {
        int column = Mth.floor((x - left() - PAD) / CELL);
        int row = Mth.floor((y - top() - PAD - HEADER) / CELL);
        if (!open || column < 0 || column >= COLUMNS || row < 0 || row >= rows()) {
            return null;
        }
        int index = (firstRow + row) * COLUMNS + column;
        return index < found.size() ? found.get(index) : null;
    }

    private void renderPanel(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
        int x = left();
        int y = top();
        int bottom = box.getY() - 5;
        graphics.fill(x, y, right, bottom, BACKGROUND);
        graphics.outline(x, y, PANEL_W, bottom - y, BORDER);
        graphics.fill(x + PAD, y + PAD, right - PAD, y + PAD + HEADER - 3, FIELD);
        search.extractRenderState(graphics, mouseX, mouseY, 0);

        Emoji hovered = at(mouseX, mouseY);
        int gridTop = y + PAD + HEADER;
        int first = firstRow * COLUMNS;
        for (int i = first; i < Math.min(found.size(), first + rows() * COLUMNS); i++) {
            Emoji emoji = found.get(i);
            int cellX = x + PAD + (i - first) % COLUMNS * CELL;
            int cellY = gridTop + (i - first) / COLUMNS * CELL;
            if (emoji == hovered) {
                graphics.fill(cellX, cellY, cellX + CELL, cellY + CELL, SELECTED);
            }
            drawImage(graphics, emoji, cellX + 1, cellY + 1);
        }
        if (found.isEmpty()) {
            graphics.text(font, text("none", "No emoji found"), x + PAD + 2, gridTop + 4, DIM);
        }
        int lastRow = lastFirstRow();
        if (lastRow > 0) {
            int track = rows() * CELL;
            int thumb = Math.max(8, track * rows() / (lastRow + rows()));
            int thumbY = gridTop + (track - thumb) * firstRow / lastRow;
            graphics.fill(right - PAD - 1, thumbY, right - PAD + 1, thumbY + thumb, DIM);
        }
        if (hovered != null) {
            graphics.text(font, ":" + hovered.name() + ":", x + PAD + 2, bottom - FOOTER + 1, TEXT);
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
            typedFrom = value.startsWith("/") ? -1 : EmojiText.typingStart(value.substring(0, cursor));
            matches = typedFrom < 0 ? List.of() : EmojiClient.table().search(value.substring(typedFrom + 1, cursor));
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
        box.insertText(typed);
        if (!box.getValue().substring(0, box.getCursorPosition()).endsWith(typed)) {
            box.setValue(value);
            box.setCursorPosition(cursor);
            box.setHighlightPos(cursor);
        }
    }

    // ---- 画面から呼ぶ

    public void render(GuiGraphicsExtractor graphics, Font font, int mouseX, int mouseY) {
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
        if (suggesting()) {
            int line = lineAt(event.x(), event.y());
            if (line >= 0) {
                insert(matches.get(line), typedFrom);
                return true;
            }
        }
        if (!inPanel(event.x(), event.y())) {
            return false;
        }
        Emoji emoji = at(event.x(), event.y());
        boolean onSearch = event.y() < top() + PAD + HEADER;
        search.setFocused(onSearch);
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
        firstRow = Mth.clamp(firstRow - (int) Math.signum(scrollY), 0, lastFirstRow());
        return true;
    }

    public boolean keyPressed(KeyEvent event) {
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
        return open && search.isFocused() && search.charTyped(event);
    }

    public boolean preeditUpdated(PreeditEvent event) {
        return open && search.isFocused() && search.preeditUpdated(event);
    }
}
