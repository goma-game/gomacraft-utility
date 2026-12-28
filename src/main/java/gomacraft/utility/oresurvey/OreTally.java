package gomacraft.utility.oresurvey;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 数えた鉱石の集まり(ディメンションごと・ブロックごと・高さの段ごと)。Minecraft に依らない。
 *
 * <p>チャンクが {@link #MAX_CHUNKS} に届いたら、数とチャンクの数をどちらも半分にして、数えた場所の記録を捨てる。
 * 1 チャンクあたりの値は変わらず、後から作られた地形(パックが鉱石の出方を変えた後)が少しずつ効くようになる。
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

    private static final int FORMAT = 1;

    /** 1 つのディメンション。 */
    public static final class Dimension {
        private double chunks;
        private final Set<Long> seen = new HashSet<>();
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
    private boolean dirty;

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
        return d == null ? dimensions.size() < MAX_DIMENSIONS : !d.seen.contains(chunk);
    }

    /** 1 チャンク分を足す。{@code counts} はブロックの id → 段 → 数(鉱石が無ければ空。空のチャンクも 1 と数える)。 */
    public void add(String dimension, long chunk, Map<String, ? extends Map<Integer, Integer>> counts) {
        if (!wants(dimension, chunk)) {
            return;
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

    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        JsonObject dims = new JsonObject();
        dimensions.forEach((id, d) -> {
            JsonObject o = new JsonObject();
            o.addProperty("chunks", d.chunks);
            JsonArray seen = new JsonArray();
            d.seen.forEach(seen::add);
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
        OreTally out = new OreTally();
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
