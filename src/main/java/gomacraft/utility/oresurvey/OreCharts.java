package gomacraft.utility.oresurvey;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 届いた数を、画面の 1 ページ(ディメンションと鉱石の種類ごと)にまとめる。Minecraft に依らない。
 *
 * <p>石の鉱石と深層岩の鉱石のように、同じ鉱石の別の見た目は 1 ページに合わせる(鉱石の種類は {@link #kind})。
 */
public final class OreCharts {
    /** 1 つのブロックの、1 チャンクあたりの数。{@code firstBin} は一番下の段。 */
    public record Ore(String block, List<String> drops, int firstBin, List<Float> perChunk) {
    }

    /** 1 ページ。{@code perChunk} は {@code firstBin} の段から上へ。 */
    public record Chart(String dimension, int chunks, String kind, List<String> blocks, List<String> drops,
            int firstBin, List<Float> perChunk) {
        /** 1 チャンクあたりの合計。 */
        public float total() {
            float sum = 0;
            for (float v : perChunk) {
                sum += v;
            }
            return sum;
        }

        /** 一番多い段(同じ数なら下の段)。 */
        public int bestBin() {
            int best = 0;
            for (int i = 1; i < perChunk.size(); i++) {
                if (perChunk.get(i) > perChunk.get(best)) {
                    best = i;
                }
            }
            return firstBin + best;
        }

        public float at(int bin) {
            int i = bin - firstBin;
            return i < 0 || i >= perChunk.size() ? 0 : perChunk.get(i);
        }
    }

    private OreCharts() {
    }

    /**
     * 鉱石の種類。{@code c:ores/<種類>} のタグが在ればそれ(2 つ以上なら、名前の順で最初の 1 つに決める)、無ければブロックの id。
     *
     * @param conventionTags ブロックに付いた {@code c} のタグの path
     */
    public static String kind(String block, Iterable<String> conventionTags) {
        String best = null;
        for (String path : conventionTags) {
            if (path.startsWith("ores/") && (best == null || path.compareTo(best) < 0)) {
                best = path;
            }
        }
        return best == null ? block : "c:" + best;
    }

    /** 1 つのディメンションの分をまとめる。並びは種類の名前の順。 */
    public static List<Chart> of(String dimension, int chunks, List<Ore> ores,
            java.util.function.UnaryOperator<String> kindOf) {
        Map<String, List<Ore>> byKind = new TreeMap<>();
        for (Ore ore : ores) {
            if (!ore.perChunk().isEmpty()) {
                byKind.computeIfAbsent(kindOf.apply(ore.block()), k -> new ArrayList<>()).add(ore);
            }
        }
        List<Chart> out = new ArrayList<>();
        byKind.forEach((kind, list) -> {
            int first = Integer.MAX_VALUE;
            int last = Integer.MIN_VALUE;
            List<String> blocks = new ArrayList<>();
            List<String> drops = new ArrayList<>();
            for (Ore ore : list) {
                first = Math.min(first, ore.firstBin());
                last = Math.max(last, ore.firstBin() + ore.perChunk().size() - 1);
                blocks.add(ore.block());
                for (String drop : ore.drops()) {
                    if (!drops.contains(drop)) {
                        drops.add(drop);
                    }
                }
            }
            float[] sum = new float[last - first + 1];
            for (Ore ore : list) {
                for (int i = 0; i < ore.perChunk().size(); i++) {
                    sum[ore.firstBin() - first + i] += ore.perChunk().get(i);
                }
            }
            List<Float> bins = new ArrayList<>(sum.length);
            for (float v : sum) {
                bins.add(v);
            }
            out.add(new Chart(dimension, chunks, kind, List.copyOf(blocks), List.copyOf(drops), first,
                    List.copyOf(bins)));
        });
        return out;
    }
}
