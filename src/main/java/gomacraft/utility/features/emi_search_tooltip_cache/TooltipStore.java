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
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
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

    /**
     * 残す保存の数(使った新しい順。越えたら、いちばん長く使っていないものから消す —— {@link #prune})。
     *
     * <p>なぜ鍵ごとに分けるか: 鍵にはサーバかワールドと、同期された登録・タグ・レシピが入る。保存が 1 つだと、プロキシの中で
     * サーバ A → B → A と移るたびに作り直して上書きし、A へ戻っても外れる。
     *
     * <p>なぜ 4: 行き来する Mod のサーバ 2 つ・試すためのシングルプレイのワールド 1 つに、配る版が変わる間の 1 つの余り
     * (版が変われば古い鍵の保存はどれとも合わなくなり、使われないまま古い順に消える)。1 つは文の量に比例する大きさ
     * (gzip した文)。測っていない見込みでは大きなパックでも数 MB ほどで、この数ならディスクを食わない。実際の大きさは
     * 保存のログの行(バイト)で見る。
     *
     * <p>なぜ「使った新しい順」: 作った順で消すと、いちばん長く遊ぶサーバの保存(作ったのは早いが、毎回使う)から消える。
     * 使った時刻はファイルの更新の時刻に持つ(読んで使ったときに今の時刻にする —— {@link #touch})。別の表を持つと、
     * 表とファイルがずれる形が増える。
     */
    public static final int MAX_SLOTS = 4;

    /**
     * NeoForge でないサーバ(ロビーなど)の保存の数。別の置き場({@link #otherDir})に 1 つだけ持ち、{@link #MAX_SLOTS} の
     * 数には入れない(押し合わない)。なぜ別に数えるか: 待ち合わせの場所の保存が、行き来する Mod のサーバの保存を上限から
     * 押し出すと、Mod のサーバへ戻るたびに作り直しになる。なぜ 1 つ: そういうサーバは 1 つに絞って入る想定で、増える分は
     * 古い順に消えるだけ(別のサーバへ移ったら作り直す)。
     */
    public static final int MAX_OTHER_SLOTS = 1;
    static final String OTHER_DIR = "non_neoforge";

    /** NeoForge でないサーバの保存の置き場({@code dir} の下の別のフォルダ。{@link #slots} と {@link #prune} は下のフォルダを数えない)。 */
    public static Path otherDir(Path dir) {
        return dir.resolve(OTHER_DIR);
    }
    static final String SLOT_PREFIX = "tooltips-";
    static final String SLOT_SUFFIX = ".bin";
    /** 前の形の、1 つだけの保存の名前({@link #removeLegacy})。 */
    static final String LEGACY = "tooltips.bin";
    /** 鍵の値がこれで始まれば、取れなかった値(毎回違う値にしてある。保存しない —— {@link #available})。 */
    public static final String UNAVAILABLE = "unavailable ";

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

    // ---- 保存の置き場(鍵ごとに 1 つ) ----

    /**
     * 鍵の保存のファイル({@code tooltips-<鍵の指紋>.bin})。鍵の名前の並びに依らない({@link #mismatches} と同じく)。
     * 指紋が同じでも、読んだ後に鍵そのものを照らす(呼び手が {@link #mismatches} で見る)。
     */
    public static Path slotFile(Path dir, Map<String, String> key) {
        String print = fingerprint(key.entrySet().stream().map(e -> e.getKey() + "\u0000" + e.getValue()));
        // fingerprint は「数:指紋」の形。':' はファイルの名前に使えない OS があるので、指紋の部分だけを使う
        String hex = print.substring(print.indexOf(':') + 1);
        return dir.resolve(SLOT_PREFIX + hex.substring(0, 32) + SLOT_SUFFIX);
    }

    /** 突き合わせの済んでいない印(保存ごと)。 */
    public static Path uncheckedMark(Path file) {
        return file.resolveSibling(file.getFileName() + ".unchecked");
    }

    /** 書きかけの一時のファイル(保存ごと)。 */
    public static Path tmpFile(Path file) {
        return file.resolveSibling(file.getFileName() + ".tmp");
    }

    /** 鍵の値が全部取れたか。取れなかった値(毎回違う)を含む鍵の保存は、どれとも合わず、使える保存を押し出すだけ。 */
    public static boolean available(Map<String, String> key) {
        return key.values().stream().noneMatch(v -> v == null || v.startsWith(UNAVAILABLE));
    }

    /** 使ったことを記す(更新の時刻を今にする。{@link #prune} が使った新しい順に残すため)。 */
    public static void touch(Path file) throws IOException {
        Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
    }

    /** 置き場の保存(使った新しい順。並びが同じ時刻なら名前の順)。置き場が無ければ空。 */
    public static List<Path> slots(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<Path> files = new ArrayList<>();
        Map<Path, Long> times = new HashMap<>();
        try (Stream<Path> list = Files.list(dir)) {
            for (Path p : (Iterable<Path>) list::iterator) {
                String name = p.getFileName().toString();
                if (name.startsWith(SLOT_PREFIX) && name.endsWith(SLOT_SUFFIX) && Files.isRegularFile(p)) {
                    files.add(p);
                    times.put(p, Files.getLastModifiedTime(p).toMillis());
                }
            }
        }
        files.sort(Comparator.comparing((Path p) -> times.get(p)).reversed()
                .thenComparing(p -> p.getFileName().toString()));
        return files;
    }

    /** 対の保存が無い印・一時のファイルを、置き去りとみて消すまでの時間(書いている途中の一時のファイルを消さないため)。 */
    static final long ORPHAN_AGE_MILLIS = 10L * 60L * 1000L;

    /**
     * 使った新しい順に {@code keep} 個を残し、残りを印と一時のファイルごと消す。{@code protect}(いま書いた・使っている
     * 保存)は時刻に依らず残す。あわせて、対の保存が無いまま {@link #ORPHAN_AGE_MILLIS} より古い印と一時のファイル
     * (書きかけで落ちた・消すのに途中で失敗した)も消す。消したファイル(保存なら保存の名前)を返す。
     *
     * <p>1 つの保存は「保存 → 一時のファイル → 印」の順に消す。⚠ 印を先に消して保存を消し損ねると、確かめの済んでいない
     * 保存が印の無いまま残り、次の回に信用されてしまう。保存を消せなければ、その保存の印は残す。消し損ねは、ほかの
     * ファイルを消し終えてから最初の例外を投げる(1 つのために残りを止めない。残りは次の保存のときにまた消す)。
     */
    public static List<Path> prune(Path dir, int keep, Path protect) throws IOException {
        List<Path> ordered = new ArrayList<>(slots(dir));
        if (protect != null && ordered.remove(protect)) {
            ordered.add(0, protect);
        }
        List<Path> removed = new ArrayList<>();
        IOException first = null;
        for (Path p : ordered.subList(Math.min(keep, ordered.size()), ordered.size())) {
            try {
                Files.deleteIfExists(p);
                removed.add(p);
            } catch (IOException e) {
                first = first == null ? e : first;
                continue;
            }
            for (Path side : List.of(tmpFile(p), uncheckedMark(p))) {
                try {
                    Files.deleteIfExists(side);
                } catch (IOException e) {
                    // 置き去りの印・一時のファイルとして、次の保存のときに消す
                    first = first == null ? e : first;
                }
            }
        }
        for (Path orphan : orphans(dir, protect)) {
            try {
                if (Files.deleteIfExists(orphan)) {
                    removed.add(orphan);
                }
            } catch (IOException e) {
                first = first == null ? e : first;
            }
        }
        if (first != null) {
            throw first;
        }
        return removed;
    }

    /** 対の保存が無く、{@code protect} のものでもなく、{@link #ORPHAN_AGE_MILLIS} より古い印と一時のファイル。 */
    private static List<Path> orphans(Path dir, Path protect) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        long cutoff = System.currentTimeMillis() - ORPHAN_AGE_MILLIS;
        List<Path> out = new ArrayList<>();
        try (Stream<Path> list = Files.list(dir)) {
            for (Path p : (Iterable<Path>) list::iterator) {
                String name = p.getFileName().toString();
                if (!name.startsWith(SLOT_PREFIX)) {
                    continue;
                }
                String base;
                if (name.endsWith(SLOT_SUFFIX + ".tmp")) {
                    base = name.substring(0, name.length() - ".tmp".length());
                } else if (name.endsWith(SLOT_SUFFIX + ".unchecked")) {
                    base = name.substring(0, name.length() - ".unchecked".length());
                } else {
                    continue;
                }
                Path slot = p.resolveSibling(base);
                if (slot.equals(protect) || Files.exists(slot)) {
                    continue;
                }
                try {
                    if (Files.getLastModifiedTime(p).toMillis() < cutoff) {
                        out.add(p);
                    }
                } catch (IOException e) {
                    // その間に消えた
                }
            }
        }
        return out;
    }

    /**
     * 前の形の 1 つだけの保存(と印・一時のファイル)を消す。読み直さずに消すのは、鍵にこの Mod の版と jar が入るので、
     * この形へ上げた時点で、前の保存はもう合わないため。消したら true。
     */
    public static boolean removeLegacy(Path dir) throws IOException {
        Path legacy = dir.resolve(LEGACY);
        boolean removed = Files.deleteIfExists(legacy);
        removed |= Files.deleteIfExists(uncheckedMark(legacy));
        removed |= Files.deleteIfExists(tmpFile(legacy));
        return removed;
    }

    /** 鍵だけを読む(中身は読まない。外れたときに、どの名前が違ったかをログに出すため)。無ければ null。 */
    public static Map<String, String> readKey(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = Files.newInputStream(file)) {
            return decodeKey(new DataInputStream(new BufferedInputStream(new GZIPInputStream(in, 1 << 16), 1 << 16)));
        }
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
        Path tmp = tmpFile(file);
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
        Map<String, String> key = decodeKey(in);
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

    /** 頭(印・形の版・鍵)を読む。 */
    private static Map<String, String> decodeKey(DataInputStream in) throws IOException {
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
        return key;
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
