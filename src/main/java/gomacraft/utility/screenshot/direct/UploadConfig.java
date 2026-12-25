package gomacraft.utility.screenshot.direct;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 受け口の場所と、切符に署名する鍵、受け口が受ける大きさ。サーバの設定({@link #FILE_NAME})から読む。Minecraft に依らない。
 *
 * <pre>
 * url = "https://shots.example.com/v1/screenshots"   # 空なら使わない(今までどおりサーバを通す)
 * server = "example"
 * key = "…"
 * max_mib = "19"   # 受け口が受ける 1 枚の上限(MiB)。書かなければ 8
 * </pre>
 *
 * <p>⚠ 鍵は秘密。例外の文にも {@link #toString} にも値を出さない。jar にも場所と鍵を入れない(場所は切符と一緒に、
 * つないだ人へ渡す)。
 *
 * @param url    受け口の URL。空なら使わない
 * @param server 切符に載せるサーバの名前(受け口が鍵と投稿先を引く)
 * @param key    切符に署名する鍵
 * @param maxBytes 受け口が受ける 1 枚の上限(バイト)
 */
public record UploadConfig(String url, String server, String key, int maxBytes) {
    /** 設定のファイルの名前(サーバの config の下)。 */
    public static final String FILE_NAME = "gomacraft_utility-screenshot_upload.toml";
    public static final int MAX_URL = 200;
    /** 上限を書いていないときの 1 枚の上限(バイト)。 */
    public static final int DEFAULT_MAX_BYTES = 8 * 1024 * 1024;
    /** 使わない形。 */
    public static final UploadConfig OFF = new UploadConfig("", "", "", DEFAULT_MAX_BYTES);

    /** ⚠ ポートは書けない形にする(範囲の外の値が通ると、つないだ全員が投稿できなくなる)。 */
    private static final Pattern URL = Pattern.compile("https://[A-Za-z0-9][A-Za-z0-9.-]*/[A-Za-z0-9._~/-]+");
    private static final Pattern SERVER = Pattern.compile("[a-z0-9_]{1,32}");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{32,128}");
    private static final Pattern MAX_MIB = Pattern.compile("[1-9][0-9]?|100");
    private static final Pattern ENTRY = Pattern.compile("([a-z_]+)\\s*=\\s*\"([^\"]*)\"\\s*(#.*)?");
    private static final Set<String> NAMES = Set.of("url", "server", "key", "max_mib");

    /** 上限を書かない形。 */
    public UploadConfig(String url, String server, String key) {
        this(url, server, key, DEFAULT_MAX_BYTES);
    }

    /** 上限として使ってよい値か(クライアントが、受け取った値を確かめる)。 */
    static boolean usableMax(int bytes) {
        return bytes >= 1024 * 1024 && bytes <= 100 * 1024 * 1024;
    }

    public boolean enabled() {
        return !url.isEmpty();
    }

    /** 受け口の URL として使ってよい形か(クライアントも、受け取った値をこれで確かめる)。 */
    static boolean usableUrl(String url) {
        return url.length() <= MAX_URL && URL.matcher(url).matches();
    }

    /** 読む。読めない行・知らない項目・形の違う値は {@link IllegalArgumentException}(値は文に出さない)。 */
    public static UploadConfig parse(String text) {
        Map<String, String> values = new HashMap<>();
        int number = 0;
        for (String raw : text.split("\\R", -1)) {
            number++;
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            Matcher entry = ENTRY.matcher(line);
            if (!entry.matches() || !NAMES.contains(entry.group(1))
                    || values.putIfAbsent(entry.group(1), entry.group(2)) != null) {
                throw new IllegalArgumentException(FILE_NAME + " の " + number + " 行目を読めない(知らない項目か 2 つ目)");
            }
        }
        String url = values.get("url");
        if (url == null) {
            throw new IllegalArgumentException(FILE_NAME + " に url が無い(使わないなら空の文字列を書く)");
        }
        if (url.isEmpty()) {
            return OFF;
        }
        if (!usableUrl(url)) {
            throw new IllegalArgumentException(FILE_NAME + " の url の形が違う(https://… で、? と # を含まない)");
        }
        String server = values.getOrDefault("server", "");
        if (!SERVER.matcher(server).matches()) {
            throw new IllegalArgumentException(FILE_NAME + " の server の形が違う(a-z・0-9・_ で 32 文字まで)");
        }
        String key = values.getOrDefault("key", "");
        if (!KEY.matcher(key).matches()) {
            throw new IllegalArgumentException(FILE_NAME + " の key の形が違う(A-Z・a-z・0-9・_・- で 32〜128 文字)");
        }
        String max = values.get("max_mib");
        if (max != null && !MAX_MIB.matcher(max).matches()) {
            throw new IllegalArgumentException(FILE_NAME + " の max_mib の形が違う(\"1\"〜\"100\" の整数)");
        }
        return new UploadConfig(url, server, key,
                max == null ? DEFAULT_MAX_BYTES : Integer.parseInt(max) * 1024 * 1024);
    }

    @Override
    public String toString() {
        return "UploadConfig[" + (enabled() ? server : "off") + "]";
    }
}
