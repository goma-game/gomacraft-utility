package gomacraft.utility.features.vanilla_server_join;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.IdMap;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * 素の Minecraft のブロックの状態の数の ID の並びを、手元のブロックの状態へ引き当てる(#161)。
 *
 * <p>なぜ要るか: 状態の数の ID は、ブロックの登録の順に、各ブロックの状態を並べた通し番号で決まる。Mod が素のブロックに
 * 性質や値を足すと(音符ブロックの楽器を足す、頭に水没の性質を足す、など)、そのブロックの状態が増え、それより後ろの通し番号が
 * 全部ずれる。NeoForge でないサーバは素の通し番号で話すので、ずれたまま読むと、地形が別のブロックに化ける。
 *
 * <p>基準の並びは jar に同梱した定義({@value #RESOURCE}。素の版の data generator の報告から
 * {@code tools/vanilla_block_states.py} が書き出す)。1 行に 1 つのブロックを素の数の ID の順に並べ、性質は素の
 * {@code StateDefinition} の並び(名前の順。先の性質ほど上の桁)、値は素の並びで書いてある。この直積の順が、そのブロックの
 * 状態の数の ID の順になる。
 *
 * <p>引き当て方: 素の性質と値は、手元の同じ名前の性質と値へ写す。Mod が足した性質は、手元の既定値のままにする。基準と
 * 手元が合わない(手元にブロックが無い・性質が無い・値が無い)ときは、その部分を手元の既定値に寄せ(ブロックが無ければ
 * 空気)、名前を {@link Order#mismatches} に並べる。素の並びに入らなかった手元の状態(Mod の足した値・Mod のブロック)は、
 * 素の分の後ろへ、手元の登録の順に並べる({@link Order#all})。
 */
public final class VanillaBlockStateOrder {
    public static final String RESOURCE = "/gomacraft_utility/vanilla_server_join/block_states_1.21.1.txt";

    private static volatile List<Def> definitions;

    private VanillaBlockStateOrder() {
    }

    /** 基準の 1 ブロック: 名前(素の名前空間)と、性質の名前と値の並び。 */
    public record Def(String block, List<String> names, List<List<String>> values) {
        int count() {
            int n = 1;
            for (List<String> v : values) {
                n *= v.size();
            }
            return n;
        }
    }

    /**
     * 引き当ての結果。{@code byVanillaId} は素の数の ID ごとの手元の状態(寄せた所は同じ状態が重なる)、{@code all} はその後ろに
     * 素の並びに入らなかった手元の状態を足した、組み直しの通しの並び。{@code aliased} は、寄せたために前の数の ID と同じ状態に
     * 重なった素の数の ID の数。
     */
    public record Order(List<BlockState> byVanillaId, List<BlockState> all, List<String> mismatches, int aliased) {
    }

    /** 同梱の基準の定義を読む(一度だけ)。読めない・数が合わないときは投げる。 */
    public static List<Def> definitions() {
        List<Def> defs = definitions;
        if (defs == null) {
            try (InputStream in = VanillaBlockStateOrder.class.getResourceAsStream(RESOURCE)) {
                if (in == null) {
                    throw new IllegalStateException("基準の定義が jar に無い: " + RESOURCE);
                }
                defs = parse(new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)));
            } catch (IOException e) {
                throw new IllegalStateException("基準の定義を読めない: " + RESOURCE, e);
            }
            definitions = defs;
        }
        return defs;
    }

    static List<Def> parse(BufferedReader reader) throws IOException {
        List<Def> defs = new ArrayList<>();
        int declared = -1;
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("#")) {
                if (line.startsWith("# states ")) {
                    declared = Integer.parseInt(line.substring("# states ".length()).trim());
                }
                continue;
            }
            String[] parts = line.split(" ");
            List<String> names = new ArrayList<>();
            List<List<String>> values = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                int eq = parts[i].indexOf('=');
                if (eq <= 0) {
                    throw new IllegalStateException("基準の定義の行が読めない: " + line);
                }
                names.add(parts[i].substring(0, eq));
                values.add(List.of(parts[i].substring(eq + 1).split(",")));
            }
            defs.add(new Def(parts[0], List.copyOf(names), List.copyOf(values)));
        }
        int total = defs.stream().mapToInt(Def::count).sum();
        if (declared < 0 || total != declared) {
            throw new IllegalStateException("基準の定義の状態の数が合わない: 宣言 " + declared + "、数えて " + total);
        }
        return List.copyOf(defs);
    }

    /** 基準の並びを手元のブロックの登録へ引き当てる(登録は読むだけ)。 */
    public static Order build(List<Def> defs, Registry<Block> blocks) {
        List<BlockState> byVanilla = new ArrayList<>();
        Set<String> mismatches = new LinkedHashSet<>();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (Def def : defs) {
            Optional<Block> found = blocks.getOptional(ResourceLocation.withDefaultNamespace(def.block()));
            if (found.isEmpty()) {
                mismatches.add(def.block() + "(手元に無い)");
                for (int i = def.count(); i > 0; i--) {
                    byVanilla.add(air);
                }
                continue;
            }
            Block block = found.get();
            StateDefinition<Block, BlockState> definition = block.getStateDefinition();
            int n = def.names().size();
            List<Property<?>> props = new ArrayList<>(n);
            List<List<Comparable<?>>> values = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                String name = def.names().get(i);
                Property<?> prop = definition.getProperty(name);
                if (prop == null) {
                    mismatches.add(def.block() + "[" + name + "](手元に性質が無い)");
                }
                props.add(prop);
                List<Comparable<?>> resolved = new ArrayList<>();
                for (String value : def.values().get(i)) {
                    Comparable<?> v = prop == null ? null : prop.getValue(value).orElse(null);
                    if (prop != null && v == null) {
                        mismatches.add(def.block() + "[" + name + "=" + value + "](手元に値が無い)");
                    }
                    resolved.add(v);
                }
                values.add(resolved);
            }
            // 直積を、先の性質ほど上の桁(最後の性質が最も速く回る)で数える
            int[] index = new int[n];
            for (int k = def.count(); k > 0; k--) {
                BlockState state = block.defaultBlockState();
                for (int i = 0; i < n; i++) {
                    Comparable<?> v = values.get(i).get(index[i]);
                    if (v != null) {
                        state = with(state, props.get(i), v);
                    }
                }
                byVanilla.add(state);
                for (int i = n - 1; i >= 0; i--) {
                    if (++index[i] < values.get(i).size()) {
                        break;
                    }
                    index[i] = 0;
                }
            }
        }
        Set<BlockState> placed = Collections.newSetFromMap(new IdentityHashMap<>());
        placed.addAll(byVanilla);
        int aliased = byVanilla.size() - placed.size();
        List<BlockState> all = new ArrayList<>(byVanilla);
        for (Block block : blocks) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                if (placed.add(state)) {
                    all.add(state);
                }
            }
        }
        return new Order(Collections.unmodifiableList(byVanilla), Collections.unmodifiableList(all), List.copyOf(mismatches),
                aliased);
    }

    /** 手元の並び(NeoForge の焼き直しと同じ: ブロックの登録の順に、各ブロックの状態を並べる)。 */
    public static List<BlockState> localOrder(Registry<Block> blocks) {
        List<BlockState> local = new ArrayList<>();
        for (Block block : blocks) {
            local.addAll(block.getStateDefinition().getPossibleStates());
        }
        return local;
    }

    /**
     * 数の ID の対応の中身({@code IdMapper} の 2 つの欄)を {@code order} の並びで入れ直し、次の数の ID を返す。同じ状態が
     * 重なる所(寄せた所)は、数の ID → 状態だけを引けるようにし、状態 → 数の ID は最初の 1 つにする。
     */
    public static int fill(List<Object> byId, Reference2IntMap<Object> toId, List<BlockState> order) {
        toId.clear();
        byId.clear();
        for (int id = 0; id < order.size(); id++) {
            BlockState state = order.get(id);
            byId.add(state);
            if (!toId.containsKey(state)) {
                toId.put(state, id);
            }
        }
        return order.size();
    }

    /**
     * 区画の状態の global palette の幅を決める数({@code PalettedContainer.Strategy.SECTION_STATES} が
     * {@code Mth.ceillog2(registry.size())} で幅を決める)。組み直している間({@code vanillaSize} が正)は、状態の通し番号に
     * ついて素の状態の数を返す。手元の状態の数のままだと、サーバ(素の数で幅を決める)と幅がずれ、その区画を読み捨てて空気に
     * 化ける。ほかの対応(biome など)と組み直していない間は、{@code size} をそのまま返す。
     */
    public static int globalPaletteSize(IdMap<?> map, int size, int vanillaSize) {
        return vanillaSize > 0 && map == Block.BLOCK_STATE_REGISTRY ? vanillaSize : size;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState with(BlockState state, Property prop, Comparable value) {
        return state.setValue(prop, value);
    }
}
