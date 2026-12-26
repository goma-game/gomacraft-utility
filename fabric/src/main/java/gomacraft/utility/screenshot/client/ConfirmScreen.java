package gomacraft.utility.screenshot.client;

import com.mojang.blaze3d.platform.InputConstants;
import gomacraft.utility.emoji.client.EmojiPicker;
import gomacraft.utility.screenshot.ChannelNames;
import gomacraft.utility.screenshot.ScreenshotComment;
import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * 投稿する前の確かめ: 画像・コメント・投稿先。「投稿する」(Enter)で閉じて、投稿先とコメントを渡す。
 *
 * <p>画像を押すと画面いっぱいに広がる(ホイールで寄る・ドラッグで動かす・押すか Esc で戻る)。写り込みを確かめるためのもの
 * なので、広げるときは元の大きさで読み直す。
 *
 * <p>fabric 版: forge 版の同じ名前のクラスから写した。違うのは 26.x の口の名前・変換の途中の知らせを受けること(1.21.1 には
 * その口が無く、変換の途中の Enter は GLFW が捨てる)・絵文字の
 * 選び口がこの Mod の物であること(forge 版は Emojiful の物を使う)。
 */
final class ConfirmScreen extends Screen {
    private static final int BUTTON_H = 20;
    private static final int GAP = 4;
    private static final int LABEL_W = 44;
    private static final int COUNTER_W = 48;
    private static final int PREVIEW_TOP = 22;
    private static final int CHECK_W = 21;

    private final Path file;
    private final BiConsumer<Target, String> post;
    private final BiConsumer<Target, String> draft;
    private final boolean commentable;
    /** 絵文字の選び口と候補。使えなければ null。 */
    private final EmojiPicker emoji;
    private final Optional<ChannelNames> names;
    /** このサーバにチャットの投稿先が在るか(名前が届いていなければ、在るとみなす)。 */
    private final boolean hasChat;
    /** 開いたときに押されていた字のキー。離すまでの字は欄に入れない(歩きながら撮ると、動くキーの字が続けて入る)。 */
    private final Set<Integer> held = new HashSet<>();

    private boolean toChat;
    private boolean toScreenshot;
    private String comment;
    private Button submit;
    private EditBox commentBox;
    private boolean closed;
    private boolean unreadable;
    /** 日本語などの変換の途中か。 */
    private boolean composing;
    /** 縮めた絵と、広げたときの元の大きさの絵(広げるまで読まない)。 */
    private Identifier preview;
    private Identifier full;
    private boolean loadingFull;
    private boolean loadingPreview;
    private int imageWidth;
    private int imageHeight;
    /** 広げている間だけ在る。 */
    private ZoomView zoom;
    private boolean pressed;
    private double moved;
    /** 入力の列の左端・幅・いちばん上の行(コメント)の高さ。 */
    private int formX;
    private int formWidth;
    private int commentY;
    /** 選び口を開くボタンの左端。 */
    private int emojiX;
    /** 縮めた絵を置いた所。 */
    private int previewX;
    private int previewY;
    private int previewWidth;
    private int previewHeight;

    /**
     * @param target      はじめに選んでおく投稿先
     * @param names       投稿先のチャンネルの名前(サーバから届いていなければ空)
     * @param comment     前に書きかけたコメント(無ければ空)
     * @param commentable 今の送り方でコメントを付けられるか
     * @param draft       閉じるときに、選んである投稿先(無ければ null)と書いてあるコメントを渡す(断られて押し直した
     *                    ときに、続きから直せるように)
     * @param post        「投稿する」を押したとき
     */
    ConfirmScreen(Path file, Target target, Optional<ChannelNames> names, String comment, boolean commentable,
            BiConsumer<Target, String> draft, BiConsumer<Target, String> post) {
        super(Component.translatableWithFallback("gomacraft_utility.screenshot.confirm.title",
                "Post Screenshot to Discord"));
        this.file = file;
        this.names = names;
        this.hasChat = names.map(n -> !n.chat().isEmpty()).orElse(true);
        this.toChat = hasChat && target != Target.SCREENSHOT;
        this.toScreenshot = !hasChat || target != Target.CHAT;
        this.comment = comment;
        this.commentable = commentable;
        this.draft = draft;
        this.post = post;
        this.emoji = commentable ? EmojiPicker.create() : null;
        for (int key = GLFW.GLFW_KEY_SPACE; key <= GLFW.GLFW_KEY_GRAVE_ACCENT; key++) {
            if (isDown(key)) {
                held.add(key);
            }
        }
    }

    private static boolean isDown(int key) {
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);
    }

    @Override
    protected void init() {
        formWidth = Math.min(340, width - 20);
        formX = (width - formWidth) / 2;
        int bottom = height - 10 - BUTTON_H;
        int middle = bottom - GAP - BUTTON_H;
        commentY = middle - GAP - BUTTON_H;
        if (!loadingPreview) {
            loadingPreview = true;
            double scale = minecraft.getWindow().getGuiScale();
            ScreenshotPreview.load(file, (int) Math.max(1, areaWidth() * scale), (int) Math.max(1, areaHeight() * scale),
                    this::onPreview);
        }

        int boxWidth = formWidth - COUNTER_W - (emoji == null ? 0 : BUTTON_H + 2);
        EditBox box = new EditBox(font, formX, commentY, boxWidth, BUTTON_H, text("comment", "Comment"));
        box.setMaxLength(ScreenshotComment.MAX_LENGTH);
        if (commentable) {
            box.setValue(comment);
            box.setResponder(value -> comment = value);
        }
        box.setHint((commentable ? text("comment.hint", "Comment (optional, 1 line, max 300)")
                : text("comment.unsupported", "Comments are not supported on this server")).copy()
                .withStyle(ChatFormatting.DARK_GRAY));
        box.setEditable(commentable);
        box.active = commentable;
        commentBox = addRenderableWidget(box);
        if (emoji != null) {
            emojiX = formX + boxWidth + 2;
            emoji.attach(box, emojiX + BUTTON_H);
            Button open = addRenderableWidget(Button.builder(Component.empty(), button -> emoji.toggle())
                    .bounds(emojiX, commentY, BUTTON_H, BUTTON_H).build());
            open.setTooltip(Tooltip.create(text("emoji", "Open emoji picker")));
        }

        int each = (formWidth - LABEL_W - GAP) / (hasChat ? 2 : 1);
        if (hasChat) {
            addTarget(formX + LABEL_W, middle, each, Target.CHAT, "Chat channel",
                    names.map(ChannelNames::chat).orElse(""), toChat, on -> toChat = on);
        }
        addTarget(formX + formWidth - each, middle, each, Target.SCREENSHOT, "Screenshot channel",
                names.map(ChannelNames::screenshot).orElse(""), toScreenshot, on -> toScreenshot = on);

        int half = (formWidth - GAP) / 2;
        submit = addRenderableWidget(Button.builder(text("post", "Post"), button -> submit())
                .bounds(formX, bottom, half, BUTTON_H).build());
        submit.active = toChat || toScreenshot;
        addRenderableWidget(Button.builder(
                Component.translatableWithFallback("gomacraft_utility.screenshot.choose.cancel", "Cancel"),
                button -> onClose()).bounds(formX + half + GAP, bottom, half, BUTTON_H).build());
        if (zoom != null) {
            fitZoom();
        }
    }

    /**
     * はじめの焦点はコメントの欄だけに置く。⚠ 欄が使えないときは、どこにも置かない(「投稿する」に置くと、開いたときに
     * 押したジャンプの Space で、確かめずに投稿されうる)。Enter はどちらでも「投稿する」。
     */
    @Override
    protected void setInitialFocus() {
        if (commentable) {
            setInitialFocus(commentBox);
        }
    }

    private static Component text(String key, String fallback) {
        return Component.translatableWithFallback("gomacraft_utility.screenshot.confirm." + key, fallback);
    }

    /** 投稿先の 1 つ。名前が長ければ省いて、全部はツールチップに出す。 */
    private void addTarget(int x, int y, int space, Target target, String fallback, String channel, boolean on,
            Consumer<Boolean> changed) {
        Component kind = Component.translatableWithFallback("gomacraft_utility.screenshot.choose." + target.key(),
                fallback);
        String all = channel.isEmpty() ? kind.getString() : kind.getString() + " #" + channel;
        String shown = all;
        if (font.width(all) > space - CHECK_W) {
            shown = font.plainSubstrByWidth(all, space - CHECK_W - font.width("…")) + "…";
        }
        Checkbox check = Checkbox.builder(Component.literal(shown), font).pos(x, y + 1).selected(on)
                .onValueChange((box, value) -> {
                    changed.accept(value);
                    submit.active = toChat || toScreenshot;
                }).build();
        // 全部見えているときの吹き出しは、同じ字で下のボタンを隠すだけ
        if (!shown.equals(all)) {
            check.setTooltip(Tooltip.create(Component.literal(all)));
        }
        addRenderableWidget(check);
    }

    /** 選んである投稿先(どちらも外していたら null)。 */
    private Target target() {
        if (toChat) {
            return toScreenshot ? Target.BOTH : Target.CHAT;
        }
        return toScreenshot ? Target.SCREENSHOT : null;
    }

    private void submit() {
        Target target = target();
        if (target == null) {
            return;
        }
        String text = commentable ? ScreenshotComment.clean(comment) : "";
        onClose();
        post.accept(target, text);
    }

    // ---- 絵を広げる

    private void openZoom() {
        zoom = new ZoomView(imageWidth, imageHeight);
        pressed = false;
        fitZoom();
        if (full == null && !loadingFull) {
            loadingFull = true;
            ScreenshotPreview.loadFull(file, this::onFull);
        }
    }

    private void fitZoom() {
        zoom.fit(width, height, 1.0 / Minecraft.getInstance().getWindow().getGuiScale());
    }

    private boolean overPreview(double x, double y) {
        return preview != null && x >= previewX && x < previewX + previewWidth && y >= previewY
                && y < previewY + previewHeight;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (zoom != null) {
            pressed = true;
            moved = 0;
            return true;
        }
        if (emoji != null && emoji.mouseClicked(event, doubled)) {
            // キーで開いた後は、開くボタンに焦点が残っている。そのままだと、続けて打った字が消え、Enter が開け閉めになる
            if (getFocused() != commentBox) {
                setFocused(commentBox);
            }
            return true;
        }
        if (super.mouseClicked(event, doubled)) {
            // マウスで押した後も、Enter は「投稿する」のままにする(押した物に焦点が残ると、Enter がそれを押し直す)。
            // ⚠ 焦点を移したら、引きずりは終わりにする(続けると、押しながら動かした分だけコメントが選ばれ、次の字で消える)
            if (!closed && getFocused() != commentBox) {
                setFocused(commentable ? commentBox : null);
                setDragging(false);
            }
            return true;
        }
        if (event.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT && overPreview(event.x(), event.y())) {
            openZoom();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (zoom == null) {
            return super.mouseDragged(event, dx, dy);
        }
        moved += Math.abs(dx) + Math.abs(dy);
        zoom.drag(dx, dy);
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (zoom == null) {
            return super.mouseReleased(event);
        }
        // 動かさずに離したら戻る(広げたときに押したボタンを離しただけなら、戻らない)
        if (pressed && moved < 3) {
            zoom = null;
        }
        pressed = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (zoom == null) {
            return (emoji != null && emoji.mouseScrolled(x, y, scrollX, scrollY))
                    || super.mouseScrolled(x, y, scrollX, scrollY);
        }
        zoom.zoom(x, y, Math.pow(1.25, scrollY));
        return true;
    }

    // ---- キー

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (zoom != null) {
            // 広げている間は、戻る以外のキーを受けない(見えていない所で投稿しない)
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                zoom = null;
            }
            return true;
        }
        if (emoji != null && emoji.keyPressed(event)) {
            return true;
        }
        // Enter は「投稿する」。ボタンや印に移っているときは、それを押す(バニラのとおり)
        if (!composing && (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER)
                && (getFocused() == null || getFocused() instanceof EditBox)) {
            submit();
            return true;
        }
        if (event.isPaste() && commentBox.isFocused()) {
            // 欄は改行を黙って落とすので、前後の語がくっつかないように空白に替えてから入れる
            commentBox.insertText(minecraft.keyboardHandler.getClipboard().replaceAll("\\R+", " "));
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        held.removeIf(key -> !isDown(key));
        return zoom != null || !held.isEmpty() || (emoji != null && emoji.charTyped(event)) || super.charTyped(event);
    }

    @Override
    public boolean preeditUpdated(PreeditEvent event) {
        composing = event != null;
        return (emoji != null && emoji.preeditUpdated(event)) || super.preeditUpdated(event);
    }

    // ---- 絵の受け取りと後始末(主スレッド)

    private void onPreview(ScreenshotPreview.Loaded loaded) {
        preview = take(loaded);
        unreadable = preview == null;
        if (loaded != null) {
            imageWidth = loaded.width();
            imageHeight = loaded.height();
        }
    }

    private void onFull(ScreenshotPreview.Loaded loaded) {
        loadingFull = false;
        full = take(loaded);
    }

    private Identifier take(ScreenshotPreview.Loaded loaded) {
        if (loaded == null) {
            return null;
        }
        if (closed) {
            loaded.image().close();
            return null;
        }
        return ScreenshotPreview.register(loaded.image());
    }

    @Override
    public void removed() {
        closed = true;
        release(preview);
        release(full);
        preview = null;
        full = null;
        draft.accept(target(), comment);
    }

    private static void release(Identifier texture) {
        if (texture != null) {
            Minecraft.getInstance().getTextureManager().release(texture);
        }
    }

    // ---- 描く

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (zoom != null) {
            graphics.fill(0, 0, width, height, 0xFF101010);
            draw(graphics, full != null ? full : preview, zoom.left(), zoom.top(), zoom.width(), zoom.height());
            label(graphics, text("zoom.hint", "Scroll: zoom  Drag: pan  Click / Esc: back"), width / 2,
                    height - 14);
            return;
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        graphics.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);
        if (commentable) {
            graphics.text(font, comment.length() + "/" + ScreenshotComment.MAX_LENGTH,
                    formX + formWidth - COUNTER_W + 6, commentY + 6, 0xFFA0A0A0);
        }
        graphics.text(font, text("target", "Post to"), formX, commentY + BUTTON_H + GAP + 6, 0xFFE0E0E0);
        renderPreview(graphics, mouseX, mouseY);
        if (emoji != null) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, EmojiPicker.ICON, emojiX + 5, commentY + 5, 10, 10);
            emoji.render(graphics, font, mouseX, mouseY);
        }
    }

    /** 絵を置ける所の大きさ。 */
    private int areaWidth() {
        return width - 20;
    }

    private int areaHeight() {
        return commentY - 8 - PREVIEW_TOP;
    }

    private void renderPreview(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        int areaWidth = areaWidth();
        int areaHeight = areaHeight();
        if (areaWidth <= 0 || areaHeight <= 0) {
            return;
        }
        if (preview == null) {
            graphics.centeredText(font, unreadable ? text("no_preview", "Preview unavailable (you can still post)")
                    : text("loading", "Loading..."), width / 2, PREVIEW_TOP + areaHeight / 2 - 4, 0xFFA0A0A0);
            return;
        }
        // 縦横の比を保って、空いている所に収める
        float scale = Math.min((float) areaWidth / imageWidth, (float) areaHeight / imageHeight);
        previewWidth = Math.max(1, Math.round(imageWidth * scale));
        previewHeight = Math.max(1, Math.round(imageHeight * scale));
        previewX = (width - previewWidth) / 2;
        previewY = PREVIEW_TOP + (areaHeight - previewHeight) / 2;
        // 押せることが分かるように、いつも一言を出し、重ねたら縁を明るくする
        graphics.fill(previewX - 1, previewY - 1, previewX + previewWidth + 1, previewY + previewHeight + 1,
                overPreview(mouseX, mouseY) ? 0xFFFFFFFF : 0xFF808080);
        draw(graphics, preview, previewX, previewY, previewWidth, previewHeight);
        label(graphics, text("zoom", "Click to view full screen"), width / 2, previewY + previewHeight - 12);
    }

    private void label(GuiGraphicsExtractor graphics, Component line, int center, int y) {
        int half = font.width(line) / 2;
        graphics.fill(center - half - 4, y - 2, center + half + 4, y + 10, 0xA0000000);
        graphics.centeredText(font, line, center, y, 0xFFE0E0E0);
    }

    private static void draw(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, int w, int h) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0, 0, w, h, w, h);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
