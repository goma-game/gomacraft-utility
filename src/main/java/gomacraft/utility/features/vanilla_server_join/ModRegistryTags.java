package gomacraft.utility.features.vanilla_server_join;

import gomacraft.utility.GomacraftUtility;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagEntry;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 補いで項目を足した登録のうち、サーバが送らなかった登録(Mod の項目だけで出来た登録)に、手元のデータのタグを付ける
 * (#164)。素のサーバは Mod の登録を知らず、そのタグも送らない。タグが 1 つも無いと、Mod が決め打ちのタグを
 * {@code orElseThrow} で引いて落ちる(クリエイティブのタブの組み立て・索引作りで落ちた)。
 *
 * <p>決まり:
 * <ul>
 *   <li>付けるのは、サーバが項目を 1 つも送らなかった登録だけ({@link ModRegistryFill#SKIPPED} は見ない)。サーバがタグを
 *       送る登録(組み込みの登録・サーバの項目に Mod の項目を足した登録)には付けない(理由は #164)。</li>
 *   <li>手元のタグは、バニラのタグの読み込み({@link TagLoader})で読み、{@code #} の先も同じ解き方で解く。ただし要素は
 *       全部「無ければ外す」にする(項目の無い id を指す要素で、タグごと読めなくならないように)。</li>
 *   <li>付けるときは、その登録に在る中身の有るタグを残し、無い key と中身の無い key(読み込みが作った空のタグ)にだけ
 *       付ける。</li>
 *   <li>読むのは補いの直後(手元のデータを開いている間。{@link #read})、付けるのはタグを当てる所({@link #applyPending}。
 *       設定の段の終わりのタグの更新で、{@code TagsUpdatedEvent} を出す前)。どちらも投げない(付けられなければ 1 行出して、
 *       付けずに入る)。</li>
 * </ul>
 *
 * <p>⚠ 見ていないこと(未確認): 遊びの段のタグの更新({@code /reload} など)は、{@code NETWORKABLE_REGISTRIES} に入って
 * いない登録のタグを中身ごと空に戻す。その写しを作った時点で Mod の登録が入っていなければ、付けたタグの中身が空に戻り
 * うる。key は残るので、{@code orElseThrow} で落ちる形には戻らない。
 */
public final class ModRegistryTags {
    private static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);

    /** この thread で補いが読んだ、付ける前のタグ(設定の段の終わりの間だけ在る)。 */
    private static final ThreadLocal<List<Bound<?>>> PENDING = new ThreadLocal<>();

    private ModRegistryTags() {
    }

    /** 1 つの登録と、それに付けるタグ。 */
    public record Bound<T>(Registry<T> registry, Map<TagKey<T>, List<Holder<T>>> tags) {
    }

    /**
     * 補いで読めた登録({@code loaded})のうち、サーバが送らなかった登録の手元のタグを読む。投げない(読めなければ 1 行出して
     * {@code null})。この thread の「付ける前」に置くのは {@link #setPending}(手元のデータを閉じ終えて、補いの結果が使われると
     * 決まってから置く —— 閉じる所で投げて補いが諦められると、使われない登録を指したまま残るため)。
     */
    @Nullable
    public static List<Bound<?>> read(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            List<RegistryDataLoader.RegistryData<?>> registries, RegistryAccess loaded, ResourceManager local) {
        try {
            return collect(elements, registries, loaded, local);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("gomacraft_utility: vanilla_server_join: Mod の登録のタグを手元から読めなかったので、付けずに入る", e);
            return null;
        }
    }

    /** {@link #read} の結果を、この thread の「付ける前」に置く({@code null} なら捨てる)。 */
    public static void setPending(@Nullable List<Bound<?>> bound) {
        if (bound == null) {
            PENDING.remove();
        } else {
            PENDING.set(bound);
        }
    }

    /** この thread の「付ける前」のタグを付けて、消す(無ければ何もしない)。投げない。 */
    public static void applyPending() {
        List<Bound<?>> pending = PENDING.get();
        PENDING.remove();
        if (pending == null) {
            return;
        }
        try {
            bind(pending);
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("gomacraft_utility: vanilla_server_join: Mod の登録に手元のタグを付けられなかった", e);
        }
    }

    /** この thread の「付ける前」を捨てる(設定の段の終わりを抜けるとき)。 */
    public static void clearPending() {
        PENDING.remove();
    }

    /**
     * サーバが送らなかった登録(項目が 1 つも無い登録)ごとに、手元のタグを読む。空の一覧で送られた登録も「送らなかった」に
     * 入る(サーバの項目が無いので、付けて困るタグも無い)。
     */
    public static List<Bound<?>> collect(
            Map<ResourceKey<? extends Registry<?>>, List<RegistrySynchronization.PackedRegistryEntry>> elements,
            List<RegistryDataLoader.RegistryData<?>> registries, RegistryAccess loaded, ResourceManager local) {
        List<Bound<?>> out = new ArrayList<>();
        for (RegistryDataLoader.RegistryData<?> data : registries) {
            ResourceKey<? extends Registry<?>> key = data.key();
            if (ModRegistryFill.SKIPPED.contains(key) || !elements.getOrDefault(key, List.of()).isEmpty()) {
                continue;
            }
            loaded.registry(key).ifPresent(registry -> {
                Bound<?> bound = localTags(registry, local);
                if (!bound.tags().isEmpty()) {
                    out.add(bound);
                }
            });
        }
        return out;
    }

    /** 手元のデータから {@code registry} のタグを読む(要素は全部「無ければ外す」に直してから解く)。 */
    static <T> Bound<T> localTags(Registry<T> registry, ResourceManager local) {
        TagLoader<Holder<T>> loader = new TagLoader<>(registry::getHolder, Registries.tagsDirPath(registry.key()));
        Map<ResourceLocation, List<TagLoader.EntryWithSource>> optional = new HashMap<>();
        loader.load(local).forEach((id, entries) -> {
            List<TagLoader.EntryWithSource> list = new ArrayList<>(entries.size());
            for (TagLoader.EntryWithSource e : entries) {
                list.add(new TagLoader.EntryWithSource(optional(e.entry()), e.source(), e.remove()));
            }
            optional.put(id, list);
        });
        Map<TagKey<T>, List<Holder<T>>> tags = new HashMap<>();
        for (Map.Entry<ResourceLocation, Collection<Holder<T>>> e : loader.build(optional).entrySet()) {
            tags.put(TagKey.create(registry.key(), e.getKey()), List.copyOf(e.getValue()));
        }
        return new Bound<>(registry, tags);
    }

    private static TagEntry optional(TagEntry entry) {
        return entry.isTag() ? TagEntry.optionalTag(entry.getId()) : TagEntry.optionalElement(entry.getId());
    }

    /**
     * {@code bound} を付ける。登録に在る中身の有るタグは残し、無い key と中身の無い key(読み込みが作った空のタグ)にだけ
     * 付ける。付けた数を、登録ごとの内訳と合わせて 1 行出す。
     */
    public static void bind(List<Bound<?>> bound) {
        Map<String, Integer> added = new TreeMap<>();
        for (Bound<?> b : bound) {
            int n = bindOne(b);
            if (n > 0) {
                added.put(b.registry().key().location().toString(), n);
            }
        }
        if (!added.isEmpty()) {
            LOGGER.info("gomacraft_utility: vanilla_server_join: サーバが送らなかった Mod の登録に、手元のタグを {} 個付けた({})",
                    added.values().stream().mapToInt(Integer::intValue).sum(), added);
        }
    }

    private static <T> int bindOne(Bound<T> bound) {
        Registry<T> registry = bound.registry();
        Map<TagKey<T>, List<Holder<T>>> merged = new HashMap<>();
        // bindTags は登録のタグを全部置き換えるので、在るタグも渡す
        registry.getTags().forEach(pair -> merged.put(pair.getFirst(), pair.getSecond().stream().toList()));
        int added = 0;
        for (Map.Entry<TagKey<T>, List<Holder<T>>> e : bound.tags().entrySet()) {
            // 空のタグは、サーバが送ったものと見ない: 登録の読み込みで、項目が # で指したタグは、中身の無いまま
            // 作られて残る(付けるのはサーバが送らなかった登録だけなので、サーバの送った空のタグは無い)
            List<Holder<T>> existing = merged.get(e.getKey());
            if (existing == null || existing.isEmpty()) {
                merged.put(e.getKey(), e.getValue());
                added++;
            }
        }
        if (added > 0) {
            registry.bindTags(merged);
        }
        return added;
    }

    /** 付けた後の、{@code registry} の {@code tag} の中身({@code null} はタグが無い)。試験のため。 */
    @Nullable
    public static <T> List<ResourceLocation> contents(Registry<T> registry, TagKey<T> tag) {
        return registry.getTag(tag).map(set -> set.stream()
                .map(h -> h.unwrapKey().map(ResourceKey::location).orElse(null)).toList()).orElse(null);
    }
}
