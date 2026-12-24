package gomacraft.utility.emoji;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discord のカスタム絵文字の一覧(#201)。Minecraft に依らない。
 *
 * <p>元の文は JSON の object 1 つで、ゲームの名前 → Discord の本文の書き方。
 *
 * <pre>
 * {"smile": "&lt;:Smile:123456789012345678&gt;", "wave": "&lt;a:wave:123456789012345679&gt;"}
 * </pre>
 *
 * <p>文はサーバが渡す({@link EmojiListPayload})。⚠ サーバの文を信じず、形の違う項目はその項目だけ捨てる。画像の URL は
 * 受けず、数字だけの ID から組む。
 */
public final class EmojiTable {
    /** 文の長さの上限(UTF-16 の数え方)。⚠ 通信の口の上限で、越えた文を送ると相手が切断される。 */
    public static final int MAX_TEXT = 131072;
    public static final int MAX_EMOJIS = 2000;
    /** サーバの設定のファイルの名前(config の下)。 */
    public static final String FILE_NAME = "gomacraft_utility-emoji_list.json";

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,32}");
    private static final Pattern MENTION = Pattern.compile("<(a?):([A-Za-z0-9_]{2,32}):([0-9]{1,20})>");

    /** 一覧の無いサーバ。 */
    public static final EmojiTable EMPTY = new EmojiTable(List.of(), Map.of(), 0);

    /**
     * @param name     ゲームの名前(チャットに打つ {@code :name:})
     * @param id       Discord の絵文字の ID(数字だけ)
     * @param animated 動く絵文字か
     */
    public record Emoji(String name, String id, boolean animated) {
    }

    private final List<Emoji> emojis;
    /** 引ける名前(ゲームの名前と、それに重ならない Discord の側の名前)。 */
    private final Map<String, Emoji> byName;
    private final int dropped;

    private EmojiTable(List<Emoji> emojis, Map<String, Emoji> byName, int dropped) {
        this.emojis = emojis;
        this.byName = byName;
        this.dropped = dropped;
    }

    /** 文が JSON の object でないなら {@link IllegalArgumentException}。空の文と {@code {}} は {@link #EMPTY} と同じ中身。 */
    public static EmojiTable parse(String text) {
        if (text.length() > MAX_TEXT) {
            throw new IllegalArgumentException("絵文字の一覧が長すぎる: " + text.length());
        }
        if (text.isBlank()) {
            return EMPTY;
        }
        JsonObject root;
        try {
            root = JsonParser.parseString(text).getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw new IllegalArgumentException("絵文字の一覧を JSON の object として読めない");
        }
        List<Emoji> emojis = new ArrayList<>();
        Map<String, Emoji> byName = new HashMap<>();
        Map<String, Emoji> byDiscordName = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        int dropped = 0;
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            JsonElement value = entry.getValue();
            Matcher mention = value.isJsonPrimitive() ? MENTION.matcher(value.getAsString()) : null;
            if (mention == null || !mention.matches() || !NAME.matcher(entry.getKey()).matches()
                    || emojis.size() >= MAX_EMOJIS) {
                dropped++;
                continue;
            }
            Emoji emoji = new Emoji(entry.getKey(), mention.group(3), !mention.group(1).isEmpty());
            emojis.add(emoji);
            byName.put(emoji.name(), emoji);
            if (byDiscordName.put(mention.group(2), emoji) != null) {
                ambiguous.add(mention.group(2));
            }
        }
        // Discord から中継された行は、Discord の側の名前で届く。ゲームの名前と重なればゲームの名前が勝ち、Discord の側どうしで
        // 重なる名前はどれを指すか決められないので引かない(文字のまま出る)
        byDiscordName.keySet().removeAll(ambiguous);
        byDiscordName.forEach(byName::putIfAbsent);
        emojis.sort(Comparator.comparing((Emoji e) -> e.name().toLowerCase(Locale.ROOT)).thenComparing(Emoji::name));
        return new EmojiTable(List.copyOf(emojis), Map.copyOf(byName), dropped);
    }

    public boolean isEmpty() {
        return emojis.isEmpty();
    }

    /** 名前の順。 */
    public List<Emoji> all() {
        return emojis;
    }

    /** 形が違うか多すぎて捨てた項目の数。 */
    public int dropped() {
        return dropped;
    }

    /** 無ければ null。 */
    public Emoji get(String name) {
        return byName.get(name);
    }

    /** ゲームの名前に {@code query} を含むもの(大文字と小文字は同じと見る)。その字で始まるものを先に並べる。 */
    public List<Emoji> search(String query) {
        String wanted = query.toLowerCase(Locale.ROOT);
        List<Emoji> starts = new ArrayList<>();
        List<Emoji> contains = new ArrayList<>();
        for (Emoji emoji : emojis) {
            int at = emoji.name().toLowerCase(Locale.ROOT).indexOf(wanted);
            if (at == 0) {
                starts.add(emoji);
            } else if (at > 0) {
                contains.add(emoji);
            }
        }
        starts.addAll(contains);
        return starts;
    }
}
