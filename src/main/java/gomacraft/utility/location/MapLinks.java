package gomacraft.utility.location;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Web の地図(BlueMap)の場所と、次元ごとの地図の id。サーバの設定から読み、接続のときにクライアントへ渡す
 * (地図の場所はサーバごとに違うので、jar には入れない)。Minecraft に依らない。
 *
 * <p>⚠ クライアントは受け取った値を発言に入れて押せるリンクにするので、作るときに形を縛る({@link #of}。https だけ・
 * 発言や URL を壊す文字なし)。設定の側も同じ口を通る。
 *
 * @param base 地図の URL の頭(「#」の前まで)。{@link #NONE} だけ空
 * @param maps 次元 → 地図の id(地図の無い次元は入っていない)
 */
public record MapLinks(String base, Map<String, String> maps) {
    /** 地図の無いサーバ(この Mod の無いサーバ・設定の無いサーバ)。 */
    public static final MapLinks NONE = new MapLinks("", Map.of());

    /** 設定のファイルの名前(サーバの config の下)。 */
    public static final String FILE_NAME = "gomacraft_utility-map_links.toml";
    public static final int MAX_BASE = 128;
    public static final int MAX_NAME = 64;
    public static final int MAX_MAPS = 64;

    private static final Pattern BASE =
            Pattern.compile("https://[A-Za-z0-9][A-Za-z0-9.-]*(:[0-9]{1,5})?/[A-Za-z0-9._~/-]*");
    private static final Pattern DIMENSION = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern MAP_ID = Pattern.compile("[A-Za-z0-9_-]+");
    private static final Pattern SECTION = Pattern.compile("\\[\\s*maps\\s*]\\s*(#.*)?");
    private static final Pattern ENTRY =
            Pattern.compile("(?:\"([^\"]*)\"|([A-Za-z0-9_-]+))\\s*=\\s*\"([^\"]*)\"\\s*(#.*)?");

    /** 形を確かめて作る。違えば {@link IllegalArgumentException}。 */
    public static MapLinks of(String base, Map<String, String> maps) {
        // host だけなら「/」を足す(「https://host#…」の形にしない)
        String full = base.startsWith("https://") && base.indexOf('/', "https://".length()) < 0 ? base + "/" : base;
        if (full.length() > MAX_BASE || !BASE.matcher(full).matches()) {
            throw new IllegalArgumentException("地図の URL の形が違う(https://… で、? と # を含まない)");
        }
        if (maps.size() > MAX_MAPS) {
            throw new IllegalArgumentException("地図の数が多すぎる: " + maps.size());
        }
        maps.forEach((dimension, id) -> {
            if (dimension.length() > MAX_NAME || !DIMENSION.matcher(dimension).matches()) {
                throw new IllegalArgumentException("次元の名前の形が違う(minecraft:overworld の形)");
            }
            if (id.length() > MAX_NAME || !MAP_ID.matcher(id).matches()) {
                throw new IllegalArgumentException("地図の id の形が違う: " + dimension);
            }
        });
        return new MapLinks(full, Map.copyOf(maps));
    }

    /**
     * サーバの設定を読む。読めない行・知らない項目・形の違う値は {@link IllegalArgumentException}(書き間違いを黙って
     * 「地図なし」にしない)。
     *
     * <pre>
     * url = "https://map.example.com/"
     * [maps]
     * "minecraft:overworld" = "world"
     * "minecraft:the_nether" = ""   # 地図が無い(書かないのと同じ)
     * </pre>
     */
    public static MapLinks parse(String text) {
        String base = null;
        Map<String, String> maps = new LinkedHashMap<>();
        boolean inMaps = false;
        int number = 0;
        for (String raw : text.split("\\R", -1)) {
            number++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (SECTION.matcher(line).matches()) {
                inMaps = true;
                continue;
            }
            Matcher entry = ENTRY.matcher(line);
            if (!entry.matches()) {
                throw new IllegalArgumentException(FILE_NAME + " の " + number + " 行目を読めない");
            }
            String key = entry.group(1) != null ? entry.group(1) : entry.group(2);
            String value = entry.group(3);
            if (inMaps && !maps.containsKey(key)) {
                maps.put(key, value);
            } else if (!inMaps && key.equals("url") && base == null) {
                base = value;
            } else {
                throw new IllegalArgumentException(FILE_NAME + " の " + number + " 行目が、知らない項目か 2 つ目");
            }
        }
        if (base == null) {
            throw new IllegalArgumentException(FILE_NAME + " に url が無い");
        }
        maps.values().removeIf(String::isEmpty);
        if (maps.isEmpty()) {
            throw new IllegalArgumentException(FILE_NAME + " の [maps] に地図が 1 つも無い(リンクが付かない)");
        }
        return of(base, maps);
    }

    /**
     * その場所を真上から見る URL。地図の無い次元なら null。
     *
     * <p>形は BlueMap 5 の画面の決まり: {@code #地図:x:y:z:距離:回転:角度:傾き:正投影:見方} の 10 個が揃ったときだけ
     * 座標へ動く(5.28 の画面で確かめた)。
     *
     * <p>⚠ 座標はブロックの真ん中(123.5)、正投影は 1.0 と小数で書く。整数で書くと、チャットの絵文字の Mod(Emojiful)が
     * URL の中の {@code :1:}・{@code :-1:}・{@code :100:} を絵文字の名前と読み、リンクが絵文字だらけに見える。
     */
    public String link(String dimension, int x, int y, int z) {
        String map = dimension == null ? null : maps.get(dimension);
        return map == null ? null : base + "#" + map + ":" + center(x) + ":" + center(y) + ":" + center(z)
                + ":200:0:0:0:1.0:flat";
    }

    /** ブロックの真ん中(123 → 123.5、-1 → -0.5)。 */
    private static String center(int block) {
        return (block < 0 ? "-" + (-block - 1) : block) + ".5";
    }
}
