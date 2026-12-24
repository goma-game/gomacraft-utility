package gomacraft.utility.emoji;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gomacraft.utility.emoji.EmojiTable.Emoji;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.ref.SoftReference;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;

/**
 * ふつうの絵文字(Unicode)の表と絵(#204)。Minecraft に依らない。中身は jar の中(作る道具は {@code tools/unicode_emoji.py}、
 * 出典は同じ所の NOTICE.txt)。
 *
 * <p>絵文字の {@code id} は「分類/番号」で、番号は分類の絵の中の場所。絵は使うときに、その分類だけを読む。
 *
 * <p>字の並びの拾い方({@link #match}):
 * <ul>
 *   <li>表に在る並びの、いちばん長いもの。肌の色・国旗・つないだ絵文字(ZWJ)も、並びごと 1 つの絵になる。</li>
 *   <li>並びの一部だけが表に在るときは、並びの全体を文字のまま残す(家族の絵文字が、ばらばらの人の絵にならない)。</li>
 *   <li>{@code ©}・{@code ❤} のように、ふだんは文字の物は、絵文字の印(U+FE0F)が付いているときだけ。</li>
 * </ul>
 */
public final class UnicodeEmojis {
    private static final String DIR = "/gomacraft_utility/unicode_emoji/";
    private static final int TILE = 64;
    private static final int COLUMNS = 32;
    private static final int EMOJI_STYLE = 0xFE0F;
    private static final int JOINER = 0x200D;

    public static final UnicodeEmojis EMPTY = new UnicodeEmojis();

    /** 選び口に出す分類。{@code key} は絵のファイルの名前で、見出しの訳のキーにも使う。 */
    public record Group(String key, List<Emoji> emojis) {
    }

    /** {@code end} は、拾った並びの次の位置。 */
    public record Match(int end, Emoji emoji) {
    }

    private final List<Group> groups = new ArrayList<>();
    /** 名前 → 絵文字({@code name} はその名前)。元の並びの順。 */
    private final List<Emoji> named = new ArrayList<>();
    private final Map<String, Emoji> byName = new HashMap<>();
    private final Map<String, Emoji> byText = new HashMap<>();
    /** {@code id} → 日本語の名前と言い換え(1 つ目が名前)。読み方は {@link #plain} で揃えたもの。 */
    private final Map<String, List<String>> japanese = new LinkedHashMap<>();
    private final Map<String, String> japaneseName = new HashMap<>();
    /** 並びの始めの字 → いちばん長い並びの長さ({@code String} の長さ)。 */
    private final Map<Integer, Integer> longest = new HashMap<>();

    private static final Map<String, SoftReference<BufferedImage>> SHEETS = new HashMap<>();

    private UnicodeEmojis() {
    }

    /** jar の中の表を読む。 */
    public static UnicodeEmojis load() throws IOException {
        UnicodeEmojis out = new UnicodeEmojis();
        try (InputStream in = open("table.json");
                InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonArray()) {
                out.addSheet(element.getAsJsonObject());
            }
        }
        try (InputStream in = open("ja.json");
                InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            for (JsonElement element : JsonParser.parseReader(reader).getAsJsonArray()) {
                List<String> row = element.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList();
                String id = out.byText.get(row.getFirst()).id();
                out.japaneseName.put(id, row.get(1));
                out.japanese.put(id, row.stream().skip(1).map(UnicodeEmojis::plain).toList());
            }
        }
        return out;
    }

    /** 全角と半角・大文字と小文字・ひらがなとカタカナを揃える。 */
    private static String plain(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).toCharArray()) {
            out.append(c >= 'ぁ' && c <= 'ゖ' ? (char) (c + ('ァ' - 'ぁ')) : c);
        }
        return out.toString();
    }

    private void addSheet(JsonObject sheet) {
        String key = sheet.get("sheet").getAsString();
        List<Emoji> members = new ArrayList<>();
        JsonArray rows = sheet.getAsJsonArray("emojis");
        for (int i = 0; i < rows.size(); i++) {
            JsonArray row = rows.get(i).getAsJsonArray();
            String id = key + "/" + i;
            Emoji first = new Emoji(row.get(1).getAsString(), id, false);
            members.add(first);
            addText(row.get(0).getAsString(), first);
            for (int n = 1; n < row.size(); n++) {
                Emoji emoji = new Emoji(row.get(n).getAsString(), id, false);
                // 肌の色の違いは元の絵文字の名前を持つだけなので、名前では引かない(先に入った元の絵文字が残る)
                if (byName.putIfAbsent(emoji.name(), emoji) == null) {
                    named.add(emoji);
                }
            }
        }
        if (!sheet.get("hidden").getAsBoolean()) {
            groups.add(new Group(key, List.copyOf(members)));
        }
    }

    private void addText(String text, Emoji emoji) {
        put(text, emoji);
        // 印(U+FE0F)を省いて書かれることがある。省くと 1 字だけになる物は、ふだんは文字なので拾わない
        String bare = text.replace("\uFE0F", "");
        if (bare.codePointCount(0, bare.length()) > 1) {
            put(bare, emoji);
        }
    }

    private void put(String text, Emoji emoji) {
        if (byText.putIfAbsent(text, emoji) == null) {
            longest.merge(text.codePointAt(0), text.length(), Math::max);
        }
    }

    public List<Group> groups() {
        return groups;
    }

    /** 無ければ null。 */
    public Emoji get(String name) {
        return byName.get(name);
    }

    /**
     * カスタム絵文字と合わせて探す。カスタムが先で、同じ名前の物はカスタムだけ(その名前で出るのはカスタムのほう)。名前が
     * ぴったりの物は、どちらでも先頭に来る。
     */
    public List<Emoji> searchWith(EmojiTable custom, String query) {
        List<Emoji> out = new ArrayList<>(custom.search(query));
        for (Emoji emoji : EmojiTable.search(named, query)) {
            if (custom.get(emoji.name()) != null) {
                continue;
            }
            if (emoji.name().equalsIgnoreCase(query) && !out.isEmpty()
                    && !out.getFirst().name().equalsIgnoreCase(query)) {
                out.addFirst(emoji);
            } else {
                out.add(emoji);
            }
        }
        return out;
    }

    /** {@link #searchWith} の後ろに、日本語で当たった物を足す(名前がぴったり → 言い換えがぴったり → 始まる → 含む)。 */
    public List<Emoji> searchWithJapanese(EmojiTable custom, String query) {
        Map<String, Emoji> out = new LinkedHashMap<>();
        searchWith(custom, query).forEach(emoji -> out.put(emoji.id(), emoji));
        String wanted = plain(query);
        for (int rank = 0; rank < NO_MATCH; rank++) {
            for (Group group : groups) {
                for (Emoji emoji : group.emojis()) {
                    if (custom.get(emoji.name()) == null
                            && rank(japanese.getOrDefault(emoji.id(), List.of()), wanted) == rank) {
                        out.putIfAbsent(emoji.id(), emoji);
                    }
                }
            }
        }
        return List.copyOf(out.values());
    }

    private static final int NO_MATCH = 4;

    /** 0 = 名前({@code words} の 1 つ目)がぴったり、1 = 言い換えがぴったり、2 = 始まる、3 = 含む。 */
    private static int rank(List<String> words, String wanted) {
        if (!words.isEmpty() && words.getFirst().equals(wanted)) {
            return 0;
        }
        int best = NO_MATCH;
        for (String word : words) {
            int at = word.indexOf(wanted);
            if (at >= 0) {
                best = Math.min(best, word.equals(wanted) ? 1 : at == 0 ? 2 : 3);
            }
        }
        return best;
    }

    /** 日本語の名前。無ければ空。 */
    public String japaneseName(Emoji emoji) {
        return japaneseName.getOrDefault(emoji.id(), "");
    }

    /** 引ける名前の全部。 */
    List<Emoji> named() {
        return named;
    }

    /** {@code start} から始まる絵文字。無ければ null。 */
    public Match match(String text, int start) {
        Integer length = longest.get(text.codePointAt(start));
        if (length == null) {
            return null;
        }
        for (int end = Math.min(text.length(), start + length); end > start; end--) {
            Emoji emoji = byText.get(text.substring(start, end));
            if (emoji == null) {
                continue;
            }
            int next = end;
            if (next < text.length() && text.charAt(next) == EMOJI_STYLE) {
                next++;
            }
            return next < text.length() && continues(text.codePointAt(next)) ? null : new Match(next, emoji);
        }
        return null;
    }

    /** {@code start} から始まる字のまとまりの次の位置(拾えなかった並びを、途中から拾い直さないため)。 */
    public static int skip(String text, int start) {
        int c = text.codePointAt(start);
        int pos = start + Character.charCount(c);
        while (pos < text.length()) {
            boolean joined = c == JOINER;
            c = text.codePointAt(pos);
            if (!joined && c != EMOJI_STYLE && !continues(c)) {
                break;
            }
            pos += Character.charCount(c);
        }
        return pos;
    }

    /** 前の絵文字に続く字か: つなぐ字・肌の色・旗の印(U+E0020〜U+E007F)・囲みの印(U+20E3)。 */
    private static boolean continues(int c) {
        return c == JOINER || (c >= 0x1F3FB && c <= 0x1F3FF) || (c >= 0xE0020 && c <= 0xE007F) || c == 0x20E3;
    }

    /** {@code id} の絵。主スレッドの外で呼ぶ(初めての分類は絵を読む)。 */
    public static EmojiFrames image(String id) throws IOException {
        int slash = id.indexOf('/');
        int index = Integer.parseInt(id.substring(slash + 1));
        BufferedImage sheet = sheet(id.substring(0, slash));
        int[] argb = sheet.getRGB(index % COLUMNS * TILE, index / COLUMNS * TILE, TILE, TILE, null, 0, TILE);
        return new EmojiFrames(List.of(new EmojiPixels(TILE, TILE, argb)), new long[] {1000});
    }

    /** 読んだ絵は、記憶が足りなくなるまで持つ(1 点 1 byte のまま)。 */
    private static BufferedImage sheet(String key) throws IOException {
        synchronized (SHEETS) {
            SoftReference<BufferedImage> kept = SHEETS.get(key);
            BufferedImage image = kept == null ? null : kept.get();
            if (image == null) {
                try (InputStream in = open(key + ".png")) {
                    image = ImageIO.read(in);
                }
                SHEETS.put(key, new SoftReference<>(image));
            }
            return image;
        }
    }

    private static InputStream open(String name) throws IOException {
        InputStream in = UnicodeEmojis.class.getResourceAsStream(DIR + name);
        if (in == null) {
            throw new IOException("jar の中に無い: " + name);
        }
        return in;
    }
}
