package gomacraft.utility.emoji;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Discord のカスタム絵文字の一覧(#201)。Minecraft に依らない。
 *
 * <p>元の文は JSON の object 1 つで、まとまりの名前(Discord のサーバ)→ ゲームの名前 → Discord の本文の書き方。まとまりは、
 * 文の中の順に見せる。まとまりに入れない書き方(値がそのまま本文の書き方)も読み、名前の無い 1 つのまとまりにする。
 *
 * <pre>
 * {"サーバの名前": {"smile": "&lt;:Smile:123456789012345678&gt;", "wave": "&lt;a:wave:123456789012345679&gt;"}}
 * </pre>
 *
 * <p>文はサーバが渡す({@link EmojiListPayload})。⚠ サーバの文を信じず、形の違う項目はその項目だけ捨てる。画像の URL は
 * 受けず、数字だけの ID から組む。
 */
public final class EmojiTable {
    /** 文の長さの上限(UTF-16 の数え方)。⚠ 通信の口の上限で、越えた文を送ると相手が切断される。 */
    public static final int MAX_TEXT = 131072;
    public static final int MAX_EMOJIS = 2000;
    private static final int MAX_GROUP_NAME = 64;
    /** サーバの設定のファイルの名前(config の下)。 */
    public static final String FILE_NAME = "gomacraft_utility-emoji_list.json";

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{2,32}");
    private static final Pattern MENTION = Pattern.compile("<(a?):([A-Za-z0-9_]{2,32}):([0-9]{1,20})>");

    /** 一覧の無いサーバ。 */
    public static final EmojiTable EMPTY = new EmojiTable(List.of(), List.of(), Map.of(), 0);

    /**
     * @param name     ゲームの名前(チャットに打つ {@code :name:})
     * @param id       Discord の絵文字の ID(数字だけ)か、ふつうの絵文字の「分類/番号」({@link UnicodeEmojis})
     * @param animated 動く絵文字か
     */
    public record Emoji(String name, String id, boolean animated) {
    }

    /** @param name 見出し(まとまりに入れない書き方なら空) */
    public record Group(String name, List<Emoji> emojis) {
    }

    private final List<Group> groups;
    private final List<Emoji> emojis;
    /** 引ける名前(ゲームの名前と、それに重ならない Discord の側の名前)。 */
    private final Map<String, Emoji> byName;
    private final int dropped;

    private EmojiTable(List<Group> groups, List<Emoji> emojis, Map<String, Emoji> byName, int dropped) {
        this.groups = groups;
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
        Reader reader = new Reader();
        for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
            if (entry.getValue().isJsonObject()) {
                String name = groupName(entry.getKey());
                entry.getValue().getAsJsonObject().entrySet().forEach(e -> reader.add(name, e));
            } else {
                reader.add("", entry);
            }
        }
        return reader.finish();
    }

    /** 見出しは 1 行の文として描くので、書式の符号と制御文字を落とす。 */
    private static String groupName(String raw) {
        String name = raw.replaceAll("[§\\p{Cntrl}]", "").strip();
        return name.length() > MAX_GROUP_NAME ? name.substring(0, MAX_GROUP_NAME) : name;
    }

    private static final class Reader {
        private final Map<String, List<Emoji>> groups = new LinkedHashMap<>();
        private final List<Emoji> emojis = new ArrayList<>();
        private final Map<String, Emoji> byName = new HashMap<>();
        private final Map<String, Emoji> byDiscordName = new HashMap<>();
        private final Set<String> ambiguous = new HashSet<>();
        private int dropped;

        void add(String group, Map.Entry<String, JsonElement> entry) {
            JsonElement value = entry.getValue();
            Matcher mention = value.isJsonPrimitive() ? MENTION.matcher(value.getAsString()) : null;
            if (mention == null || !mention.matches() || !NAME.matcher(entry.getKey()).matches()
                    || byName.containsKey(entry.getKey()) || emojis.size() >= MAX_EMOJIS) {
                dropped++;
                return;
            }
            Emoji emoji = new Emoji(entry.getKey(), mention.group(3), !mention.group(1).isEmpty());
            groups.computeIfAbsent(group, g -> new ArrayList<>()).add(emoji);
            emojis.add(emoji);
            byName.put(emoji.name(), emoji);
            if (byDiscordName.put(mention.group(2), emoji) != null) {
                ambiguous.add(mention.group(2));
            }
        }

        EmojiTable finish() {
            // Discord から中継された行は、Discord の側の名前で届く。ゲームの名前と重なればゲームの名前が勝ち、Discord の側
            // どうしで重なる名前はどれを指すか決められないので引かない(文字のまま出る)
            byDiscordName.keySet().removeAll(ambiguous);
            byDiscordName.forEach(byName::putIfAbsent);
            List<Group> named = new ArrayList<>();
            groups.forEach((name, list) -> named.add(new Group(name, sorted(list))));
            return new EmojiTable(List.copyOf(named), sorted(emojis), Map.copyOf(byName), dropped);
        }

        private static List<Emoji> sorted(List<Emoji> list) {
            return list.stream().sorted(Comparator.comparing((Emoji e) -> e.name().toLowerCase(Locale.ROOT))
                    .thenComparing(Emoji::name)).toList();
        }
    }

    public boolean isEmpty() {
        return emojis.isEmpty();
    }

    /** 選び口の見出しごと(文の中の順。中は名前の順)。 */
    public List<Group> groups() {
        return groups;
    }

    /** 全部(名前の順)。 */
    public List<Emoji> all() {
        return emojis;
    }

    /** 形が違う・名前が重なる・多すぎて捨てた項目の数。 */
    public int dropped() {
        return dropped;
    }

    /** 無ければ null。 */
    public Emoji get(String name) {
        return byName.get(name);
    }

    /** ゲームの名前に {@code query} を含むもの(大文字と小文字は同じと見る)。その字で始まるものを先に並べる。 */
    public List<Emoji> search(String query) {
        return search(emojis, query);
    }

    /**
     * ぴったりの名前 → その字で始まるもの → 含むもの、の順(打ち切って Tab を押したら、その絵文字が入るように)。同じ絵文字が
     * 別の名前で 2 度当たったら、先の 1 つだけにする。
     */
    static List<Emoji> search(List<Emoji> emojis, String query) {
        String wanted = query.toLowerCase(Locale.ROOT);
        List<Emoji> starts = new ArrayList<>();
        List<Emoji> contains = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Emoji emoji : emojis) {
            if (emoji.name().equalsIgnoreCase(query) && seen.add(emoji.id())) {
                starts.add(emoji);
            }
        }
        for (Emoji emoji : emojis) {
            int at = emoji.name().toLowerCase(Locale.ROOT).indexOf(wanted);
            if (at < 0 || !seen.add(emoji.id())) {
                continue;
            }
            if (at == 0) {
                starts.add(emoji);
            } else {
                contains.add(emoji);
            }
        }
        starts.addAll(contains);
        return starts;
    }
}
