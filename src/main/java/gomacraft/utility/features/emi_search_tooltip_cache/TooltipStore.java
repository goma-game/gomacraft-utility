package gomacraft.utility.features.emi_search_tooltip_cache;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * EMI の検索の作り置き(品ごとのツールチップの文)を保存する形(emi_search_tooltip_cache)。Minecraft に依らない(試験はここを見る)。
 *
 * <p>中身は 2 つ。
 * <ul>
 *   <li>鍵({@link #key}): 文を変えうるものの名前 → 値。読むときに今の鍵と 1 つでも違えば、中身を使わない
 *       ({@link #mismatches} が違う名前を返す。名前の足し・抜けも違いに数える)。</li>
 *   <li>品ごとの文({@link Entry}): 品の鍵 → 文の行(EMI が検索の木に入れる行だけ。1 行目の品の名前は持たない)。
 *       行は {@code getString()} のまま持ち、小文字にするのは EMI に任せる(小文字にする規則を鍵に入れずに済む)。</li>
 * </ul>
 *
 * <p>読み直しは fail-closed: 形が少しでも違う・途中で切れている・大きさが上限を越える・終わりの印が無いときは
 * {@link IOException} を投げる(呼び手は捨てて普通に作る)。長さは読む前に上限と比べる(壊れた長さで大きな配列を取らない)。
 */
public final class TooltipStore {
    static final int MAGIC = 0x47435443;
    /** 形の版。形を変えたら上げる(古い形は読まない)。 */
    public static final int FORMAT = 1;
    static final int END = 0x454E4421;

    static final int MAX_PARTS = 256;
    static final int MAX_ENTRIES = 2_000_000;
    static final int MAX_LINES = 4096;
    static final int MAX_STRING_BYTES = 1 << 20;

    private static final byte KIND_LINES = 0;
    private static final byte KIND_NULL = 1;
    private static final byte KIND_UNSTABLE = 2;

    private TooltipStore() {
    }

    /**
     * 品 1 つの文。
     *
     * @param lines    EMI が検索の木に入れる行({@code getString()} のまま)。null は「EMI が null を受けた」
     * @param unstable 前の確かめで、同じ鍵なのに文が変わった品(作り置きから外す。毎回その場で作る)
     */
    public record Entry(String[] lines, boolean unstable) {
        public static Entry of(String[] lines) {
            return new Entry(lines, false);
        }

        public static Entry unstableEntry() {
            return new Entry(null, true);
        }

        /** 同じ文か(作り置きと作り直しの突き合わせ)。不安定の印どうしも同じと数える。 */
        public boolean sameText(Entry other) {
            return other != null && unstable == other.unstable && Arrays.equals(lines, other.lines);
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof Entry e && sameText(e);
        }

        @Override
        public int hashCode() {
            return Objects.hash(unstable, Arrays.hashCode(lines));
        }
    }

    /** 保存した中身。 */
    public record Snapshot(Map<String, String> key, Map<String, Entry> entries) {
    }

    /** 保存の上限に収まるか(収まらない品は保存しない。1 品のために全体の保存を止めない)。 */
    public static boolean fits(String stackKey, String[] lines) {
        if (utf8Length(stackKey) > MAX_STRING_BYTES) {
            return false;
        }
        if (lines == null) {
            return true;
        }
        if (lines.length > MAX_LINES) {
            return false;
        }
        for (String line : lines) {
            if (utf8Length(line) > MAX_STRING_BYTES) {
                return false;
            }
        }
        return true;
    }

    private static int utf8Length(String s) {
        // 1 文字は UTF-8 で 3 バイトまで(サロゲートの対は 2 文字で 4 バイト)。長さで足りる間は数えない
        return s.length() * 3 <= MAX_STRING_BYTES ? s.length() : s.getBytes(StandardCharsets.UTF_8).length;
    }

    /** 鍵の違う名前(違う値・片方にしか無い名前)。空なら同じ。 */
    public static List<String> mismatches(Map<String, String> stored, Map<String, String> current) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> e : current.entrySet()) {
            if (!Objects.equals(stored.get(e.getKey()), e.getValue()) || !stored.containsKey(e.getKey())) {
                out.add(e.getKey());
            }
        }
        for (String name : stored.keySet()) {
            if (!current.containsKey(name)) {
                out.add(name);
            }
        }
        return out;
    }

    /** 文字列の集まりの指紋(並びに依らない。SHA-256)。数も入れる。 */
    public static String fingerprint(Stream<String> items) {
        MessageDigest digest = sha256();
        long[] count = {0};
        items.sorted().forEachOrdered(s -> {
            byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
            digest.update(intBytes(bytes.length));
            digest.update(bytes);
            count[0]++;
        });
        return count[0] + ":" + HexFormat.of().formatHex(digest.digest());
    }

    /**
     * 鍵の {@code mod_files} の 1 行: Mod のファイルの名前と、手元のディスクの上のふつうのファイルなら大きさと更新の時刻。
     *
     * <p>⚠ ディスクの上のふつうのファイルでないもの(jar の中の jar、jar の中の jar を開いたファイルシステムの根、フォルダ)は、
     * 名前だけにする。起動のたびに値が変わり、作り置きが毎回外れていたため。
     * <ul>
     *   <li>同じ jar の中の jar を複数の Mod が持つと、読み込みが選ぶ親は起動ごとに変わりうる。親ごとに jar の中の項目の
     *       時刻が違う(例: 1980 年の固定の時刻と、作った日の時刻)。</li>
     *   <li>Sodium(NeoForge 版 0.8)は自分の jar の中の jar を、開いたファイルシステムの根({@code /})として読み込みに渡す。
     *       JDK の zip のファイルシステムは、項目の無い根の時刻に開いた時刻を返す。</li>
     * </ul>
     * 名前は読み込みが付けた名前を使う(根のパスには名前が無い)。中身の変わり目は、版の組(鍵の {@code mods})と、
     * 外の jar の大きさと時刻で気付く。
     */
    public static String describeModFile(String name, Path path) {
        if (path == null || path.getFileSystem() != FileSystems.getDefault() || !Files.isRegularFile(path)) {
            return name + "|nested";
        }
        try {
            return name + "|" + Files.size(path) + "|" + Files.getLastModifiedTime(path).toMillis();
        } catch (IOException | RuntimeException e) {
            return name + "|?";
        }
    }

    /**
     * 鍵の {@code mod_files} に書く Mod のファイルの名前: パスの名前。名前の無いパス(ファイルシステムの根 —— Sodium が
     * jar の中の jar を渡す形)は、そのファイルの Mod の id の組にする。
     *
     * <p>⚠ 読み込みの部品の {@code IModFile#getFileName} は使わない。パスの名前をそのまま文字にするので、根を渡されると
     * 例外になる。
     */
    public static String modFileName(Path path, List<String> modIds) {
        Path name = path == null ? null : path.getFileName();
        if (name != null) {
            return name.toString();
        }
        return "mods:" + String.join(",", modIds.stream().sorted().toList());
    }

    /** 1 つの文字列の指紋(SHA-256)。 */
    public static String digest(String value) {
        return HexFormat.of().formatHex(sha256().digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] intBytes(int v) {
        return new byte[] {(byte) (v >>> 24), (byte) (v >>> 16), (byte) (v >>> 8), (byte) v};
    }

    /** 書く。一時のファイルへ書いてから置き換える(途中で落ちても、前のファイルか新しいファイルのどちらかが残る)。 */
    public static void write(Path file, Map<String, String> key, Map<String, Entry> entries) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(tmp)) {
            encode(out, key, entries);
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** 読む。無ければ null。壊れていれば {@link IOException}。 */
    public static Snapshot read(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(file)) {
            return decode(in);
        }
    }

    static void encode(OutputStream raw, Map<String, String> key, Map<String, Entry> entries) throws IOException {
        if (key.size() > MAX_PARTS || entries.size() > MAX_ENTRIES) {
            throw new IOException("too large");
        }
        GZIPOutputStream gz = new GZIPOutputStream(raw, 1 << 16);
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(gz, 1 << 16));
        out.writeInt(MAGIC);
        out.writeInt(FORMAT);
        out.writeInt(key.size());
        for (Map.Entry<String, String> e : key.entrySet()) {
            writeString(out, e.getKey());
            writeString(out, e.getValue());
        }
        out.writeInt(entries.size());
        for (Map.Entry<String, Entry> e : entries.entrySet()) {
            writeString(out, e.getKey());
            Entry entry = e.getValue();
            if (entry.unstable()) {
                out.writeByte(KIND_UNSTABLE);
            } else if (entry.lines() == null) {
                out.writeByte(KIND_NULL);
            } else {
                if (entry.lines().length > MAX_LINES) {
                    throw new IOException("too many lines");
                }
                out.writeByte(KIND_LINES);
                out.writeInt(entry.lines().length);
                for (String line : entry.lines()) {
                    writeString(out, line);
                }
            }
        }
        out.writeInt(END);
        out.flush();
        gz.finish();
    }

    static Snapshot decode(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(raw, 1 << 16), 1 << 16));
        if (in.readInt() != MAGIC) {
            throw new IOException("not a cache file");
        }
        int format = in.readInt();
        if (format != FORMAT) {
            throw new IOException("format " + format);
        }
        int parts = bounded(in.readInt(), MAX_PARTS, "parts");
        Map<String, String> key = new LinkedHashMap<>();
        for (int i = 0; i < parts; i++) {
            key.put(readString(in), readString(in));
        }
        int count = bounded(in.readInt(), MAX_ENTRIES, "entries");
        Map<String, Entry> entries = new LinkedHashMap<>(Math.min(count, 1 << 16) * 2);
        for (int i = 0; i < count; i++) {
            String stackKey = readString(in);
            byte kind = in.readByte();
            Entry entry = switch (kind) {
                case KIND_UNSTABLE -> Entry.unstableEntry();
                case KIND_NULL -> Entry.of(null);
                case KIND_LINES -> {
                    int n = bounded(in.readInt(), MAX_LINES, "lines");
                    String[] lines = new String[n];
                    for (int j = 0; j < n; j++) {
                        lines[j] = readString(in);
                    }
                    yield Entry.of(lines);
                }
                default -> throw new IOException("kind " + kind);
            };
            entries.put(stackKey, entry);
        }
        if (in.readInt() != END) {
            throw new IOException("no end mark");
        }
        // 終わりまで読む: gzip の検査の値(CRC)は、流れの終わりに届いたときにだけ確かめられる
        if (in.read() != -1) {
            throw new IOException("trailing data");
        }
        return new Snapshot(key, entries);
    }

    private static int bounded(int n, int max, String what) throws IOException {
        if (n < 0 || n > max) {
            throw new IOException(what + " out of range: " + n);
        }
        return n;
    }

    private static void writeString(DataOutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STRING_BYTES) {
            throw new IOException("string too long");
        }
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private static String readString(DataInputStream in) throws IOException {
        int n = bounded(in.readInt(), MAX_STRING_BYTES, "string");
        byte[] bytes = new byte[n];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
