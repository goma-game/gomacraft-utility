package gomacraft.utility.oresurvey;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Map;
import java.util.TreeMap;

/**
 * 数えた鉱石の集まり(ディメンションごと・ブロックごと・高さの段ごと)。Minecraft に依らない。
 *
 * <p>チャンクが {@link #MAX_CHUNKS} に届いたら、数とチャンクの数をどちらも半分にして、数えた場所の記録を捨てる。
 * 1 チャンクあたりの値は変わらず、後から作られた地形(パックが鉱石の出方を変えた後)が少しずつ効くようになる。
 * 呼び手は新しく作られたチャンクだけを渡すので、場所の記録を捨てても同じチャンクは戻ってこない(記録は、保存した
 * 世界と比べるため)。
 *
 * <p>⚠ サーバの thread だけから触る(lock を持たない)。
 */
public final class OreTally {
    /** 高さの段。1 段 = 8 ブロック。 */
    public static final int BIN = 8;
    /** 1 つのディメンションで覚えるチャンクの上限。 */
    public static final int MAX_CHUNKS = 4096;
    /** 覚えるディメンションの上限(人ごとに作られるディメンションで際限なく増えないように)。 */
    public static final int MAX_DIMENSIONS = 64;

    private static final int FORMAT = 2;

    /** 1 つのディメンション。 */
    public static final class Dimension {
        private double chunks;
        private LongOpenHashSet seen = new LongOpenHashSet();
        private final Map<String, TreeMap<Integer, Double>> ores = new TreeMap<>();

        public double chunks() {
            return chunks;
        }

        /** ブロックの id → 段(y を {@link #BIN} で割ったもの)→ 数。 */
        public Map<String, TreeMap<Integer, Double>> ores() {
            return ores;
        }
    }

    private final Map<String, Dimension> dimensions = new TreeMap<>();
    /** どのワールドの記録か(種のハッシュ)。 */
    private final String world;
    private boolean dirty;

    public OreTally(String world) {
        this.world = world;
    }

    public String world() {
        return world;
    }

    public Map<String, Dimension> dimensions() {
        return dimensions;
    }

    /** 前に書いた後に変わったか。 */
    public boolean dirty() {
        return dirty;
    }

    public void written() {
        dirty = false;
    }

    /** このチャンクを数えるか(まだ数えておらず、ディメンションの上限に収まる)。 */
    public boolean wants(String dimension, long chunk) {
        Dimension d = dimensions.get(dimension);
        return d == null ? dimensions.size() < MAX_DIMENSIONS || leastUseful() != null : !d.seen.contains(chunk);
    }

    /** 枠が足りないときに外すディメンション: 鉱石の無いもののうち、チャンクの一番少ないもの。無ければ null。 */
    private String leastUseful() {
        String out = null;
        double chunks = Double.MAX_VALUE;
        for (Map.Entry<String, Dimension> e : dimensions.entrySet()) {
            if (e.getValue().ores.isEmpty() && e.getValue().chunks < chunks) {
                out = e.getKey();
                chunks = e.getValue().chunks;
            }
        }
        return out;
    }

    /** 1 チャンク分を足す。{@code counts} はブロックの id → 段 → 数(鉱石が無ければ空。空のチャンクも 1 と数える)。 */
    public void add(String dimension, long chunk, Map<String, ? extends Map<Integer, Integer>> counts) {
        if (!wants(dimension, chunk)) {
            return;
        }
        if (!dimensions.containsKey(dimension) && dimensions.size() >= MAX_DIMENSIONS) {
            dimensions.remove(leastUseful());
        }
        Dimension d = dimensions.computeIfAbsent(dimension, k -> new Dimension());
        d.seen.add(chunk);
        d.chunks++;
        counts.forEach((block, bins) -> {
            TreeMap<Integer, Double> into = d.ores.computeIfAbsent(block, k -> new TreeMap<>());
            bins.forEach((bin, n) -> into.merge(bin, (double) n, Double::sum));
        });
        if (d.chunks >= MAX_CHUNKS) {
            d.chunks /= 2;
            d.seen.clear();
            d.ores.values().forEach(bins -> bins.replaceAll((bin, n) -> n / 2));
        }
        dirty = true;
    }

    /** 今の中身の写し(書き出しを別の thread に渡すため)。 */
    public OreTally copy() {
        OreTally out = new OreTally(world);
        dimensions.forEach((id, d) -> {
            Dimension c = new Dimension();
            c.chunks = d.chunks;
            c.seen = d.seen.clone();
            d.ores.forEach((block, bins) -> c.ores.put(block, new TreeMap<>(bins)));
            out.dimensions.put(id, c);
        });
        return out;
    }

    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("world", world);
        JsonObject dims = new JsonObject();
        dimensions.forEach((id, d) -> {
            JsonObject o = new JsonObject();
            o.addProperty("chunks", d.chunks);
            JsonArray seen = new JsonArray();
            d.seen.forEach((long at) -> seen.add(at));
            o.add("seen", seen);
            JsonObject ores = new JsonObject();
            d.ores.forEach((block, bins) -> {
                JsonObject b = new JsonObject();
                bins.forEach((bin, n) -> b.addProperty(Integer.toString(bin), n));
                ores.add(block, b);
            });
            o.add("ores", ores);
            dims.add(id, o);
        });
        root.add("dimensions", dims);
        return root.toString();
    }

    /** @throws RuntimeException 形が違う(呼び手は、捨てて数え直す) */
    public static OreTally fromJson(String text) {
        JsonObject root = JsonParser.parseString(text).getAsJsonObject();
        int format = root.get("format").getAsInt();
        if (format != FORMAT) {
            throw new IllegalArgumentException("知らない形: format=" + format);
        }
        OreTally out = new OreTally(root.get("world").getAsString());
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("dimensions").entrySet()) {
            JsonObject o = e.getValue().getAsJsonObject();
            Dimension d = new Dimension();
            d.chunks = finite(o.get("chunks").getAsDouble());
            o.getAsJsonArray("seen").forEach(v -> d.seen.add(v.getAsLong()));
            for (Map.Entry<String, JsonElement> ore : o.getAsJsonObject("ores").entrySet()) {
                TreeMap<Integer, Double> bins = new TreeMap<>();
                ore.getValue().getAsJsonObject().entrySet()
                        .forEach(b -> bins.put(Integer.parseInt(b.getKey()), finite(b.getValue().getAsDouble())));
                d.ores.put(ore.getKey(), bins);
            }
            out.dimensions.put(e.getKey(), d);
        }
        return out;
    }

    private static double finite(double v) {
        if (!Double.isFinite(v) || v < 0) {
            throw new IllegalArgumentException("数でない・負の値: " + v);
        }
        return v;
    }
}
