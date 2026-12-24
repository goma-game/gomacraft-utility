package gomacraft.utility.emoji.client;

import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.emoji.EmojiFeatures;
import gomacraft.utility.emoji.EmojiListPayload;
import gomacraft.utility.emoji.EmojiTable;
import gomacraft.utility.emoji.EmojiText;
import gomacraft.utility.mixin.chat_emoji.ChatComponentAccessor;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.slf4j.LoggerFactory;

/**
 * 機能 {@code chat_emoji} のクライアントの中身: つないだサーバの一覧と、チャットの行の置き換え。主スレッドだけが触る。
 *
 * <p>置き換えるのは画面の行だけ(受けた発言を行に分ける所で、分ける文だけを替える —— {@code GuiMessageMixin})。覚えている
 * 発言・ログ・読み上げ・署名・送る文は {@code :名前:} のまま。
 */
public final class EmojiClient {
    /** つないだサーバの一覧と、それを渡した接続。⚠ 接続が違えば使わない(前のサーバの一覧)。 */
    private static EmojiTable table = EmojiTable.EMPTY;
    private static String received = "";
    private static ClientPacketListener owner;
    private static boolean relayout;
    private static volatile UnicodeEmojis pendingUnicode;
    /** ふつうの絵文字の表(起動の後に別のスレッドで読む。読むまで空)。 */
    private static UnicodeEmojis unicode = UnicodeEmojis.EMPTY;

    private EmojiClient() {
    }

    public static void init() {
        // 止めている間も覚える(渡されるのは入ったときだけ)
        ClientPlayNetworking.registerGlobalReceiver(EmojiListPayload.TYPE, (payload, context) -> Features.registry()
                .guardLoaded(EmojiFeatures.CHAT, () -> onList(payload.json())));
        // ⚠ guard の外で回す: 機能が FAILED になったときも、絵の場所を空けた行を文字に戻す
        ClientTickEvents.END_CLIENT_TICK.register(EmojiClient::tick);
        Features.registry().onActiveChange(EmojiFeatures.CHAT, active -> {
            EmojiImages.clear();
            relayoutChat();
        });
        // ⚠ guard の外で捨てる: 機能が FAILED になった後も、それまでに作った絵は残っている
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(EmojiImages::clear));
        ChatBar.init();
        Thread loader = new Thread(EmojiClient::loadUnicode, "gomacraft_utility emoji table");
        loader.setDaemon(true);
        loader.start();
    }

    private static void loadUnicode() {
        try {
            UnicodeEmojis loaded = UnicodeEmojis.load();
            // この時点ではゲームの組み立ての途中なので、主スレッドの初めの tick で受け取る
            pendingUnicode = loaded;
        } catch (IOException | RuntimeException e) {
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: ふつうの絵文字の表を読めない(文字のまま出す): {}", e.toString());
        }
    }

    private static void onList(String json) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (owner == connection && received.equals(json)) {
            return;
        }
        owner = connection;
        received = json;
        try {
            table = EmojiTable.parse(json);
        } catch (IllegalArgumentException e) {
            table = EmojiTable.EMPTY;
            LoggerFactory.getLogger(GomacraftUtility.MOD_ID)
                    .warn("gomacraft_utility: サーバの渡した絵文字の一覧を使わない: {}", e.getMessage());
        }
        // 一覧より先に届いた行(入った直後の知らせなど)も絵にする
        relayoutChat();
    }

    private static void tick(Minecraft mc) {
        if (pendingUnicode != null) {
            unicode = pendingUnicode;
            pendingUnicode = null;
            relayoutChat();
        }
        if (owner != null && owner != mc.getConnection()) {
            owner = null;
            received = "";
            table = EmojiTable.EMPTY;
            EmojiImages.clear();
            // サーバを移っても前の行は残る。次のサーバの一覧で(無ければ文字に)分け直す
            relayoutChat();
        }
        if (EmojiImages.retryDue()) {
            // 取れなくて文字に戻した行を、もう一度絵にしてみる
            relayoutChat();
        }
        if (relayout) {
            relayout = false;
            splitAgain(mc.gui.hud.getChat());
        }
    }

    /** 行を分け直す。さかのぼって読んでいる途中なら、同じ発言が下に来る所へ戻す。 */
    private static void splitAgain(ChatComponent chat) {
        GuiMessage bottom = null;
        List<GuiMessage.Line> lines = List.of();
        if (chat instanceof ChatComponentAccessor access) {
            lines = access.gomacraftUtility$lines();
            int scroll = access.gomacraftUtility$scroll();
            bottom = scroll > 0 && scroll < lines.size() ? lines.get(scroll).parent() : null;
        }
        chat.rescaleChat();
        for (int i = 0; bottom != null && i < lines.size(); i++) {
            if (lines.get(i).parent() == bottom) {
                chat.scrollChat(i);
                return;
            }
        }
    }

    /** 名前に {@code query} を含むもの。 */
    static List<EmojiTable.Emoji> search(String query) {
        return table().search(query);
    }

    /** 今つないでいるサーバの一覧(渡されていない・機能を止めているなら空)。 */
    static EmojiTable table() {
        return owner != null && owner == Minecraft.getInstance().getConnection()
                && Features.registry().isOn(EmojiFeatures.CHAT) ? table : EmojiTable.EMPTY;
    }

    static UnicodeEmojis unicode() {
        return unicode;
    }

    /** 名前に {@code query} を含むもの。カスタム絵文字が先。 */
    static List<EmojiTable.Emoji> search(String query) {
        EmojiTable custom = table();
        if (custom.isEmpty()) {
            return List.of();
        }
        List<EmojiTable.Emoji> out = new ArrayList<>(custom.search(query));
        for (EmojiTable.Emoji emoji : unicode.search(query)) {
            // 同じ名前のカスタム絵文字が在れば、その名前で出るのはカスタムのほう
            if (custom.get(emoji.name()) == null) {
                out.add(emoji);
            }
        }
        return out;
    }

    /** 次の tick に、チャットの行を分け直す(何度呼んでも 1 回)。 */
    static void relayoutChat() {
        relayout = true;
    }

    /** 行に分ける前の文の絵文字({@code :名前:} と 😄 のような字)を絵に替える。替える所が無ければ元のまま。 */
    public static FormattedText withEmojis(FormattedText message) {
        EmojiTable emojis = table();
        MutableComponent out = Component.empty();
        boolean[] changed = {false};
        message.<Object>visit((style, text) -> {
            int last = 0;
            // ⚠ § の書式の符号を含む部品は分けない(分けると、符号より後ろの色と書式が消える)。リンクの文字も変えない
            if (text.indexOf('§') < 0 && !(style.getClickEvent() instanceof ClickEvent.OpenUrl)) {
                List<EmojiText.Span> spans = EmojiText.find(text, emojis, unicode);
                for (EmojiText.Span span : spans) {
                    if (!EmojiImages.usable(span.emoji().id())) {
                        continue;
                    }
                    if (span.start() > last) {
                        out.append(Component.literal(text.substring(last, span.start())).withStyle(style));
                    }
                    out.append(glyph(style, span.emoji(), text.substring(span.start(), span.end())));
                    last = span.end();
                    changed[0] = true;
                }
            }
            if (last < text.length()) {
                out.append(Component.literal(text.substring(last)).withStyle(style));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return changed[0] ? out : message;
    }

    private static Component glyph(Style style, EmojiTable.Emoji found, String typed) {
        Style emoji = style.withFont(new EmojiGlyphs.EmojiFont(found.id(), found.animated()));
        if (style.getHoverEvent() == null) {
            String name = typed.startsWith(":") ? typed : ":" + found.name() + ":";
            emoji = emoji.withHoverEvent(new HoverEvent.ShowText(Component.literal(name)));
        }
        return Component.literal(EmojiGlyphs.CHARACTER).withStyle(emoji);
    }
}
