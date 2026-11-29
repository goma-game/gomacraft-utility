package gomacraft.utility.features.emi_search_tooltip_cache.client;

import dev.emi.emi.EmiUtil;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.ItemEmiStack;
import dev.emi.emi.config.EmiConfig;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.search.EmiSearch;
import dev.emi.emi.search.SearchStack;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.features.emi_search_tooltip_cache.EmiSearchTooltipCache;
import gomacraft.utility.features.emi_search_tooltip_cache.TooltipLines;
import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore;
import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore.Entry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.searchtree.SuffixArray;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * EMI の検索の作り置きの中身(理由と形は {@link EmiSearchTooltipCache})。
 *
 * <p>流れ(どれも {@code EmiSearchBakeMixin} から呼ぶ):
 * <ol>
 *   <li>{@link #begin}(焼き付けの頭。EMI の読み込みのスレッド): 今の鍵を作り、保存を読み、鍵が同じなら品ごとの文を使える状態にする。</li>
 *   <li>{@link #lookup} / {@link #record}(品ごと): 作り置きが在れば渡す。無ければ EMI が作った文を覚える。</li>
 *   <li>{@link #finish}(焼き付けの終わり): 作り置きを 1 つも使わなかったなら、そのまま保存する。使ったなら、裏で突き合わせる
 *       ({@link Checker})。</li>
 * </ol>
 */
public final class TooltipCacheClient {
    static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final String ID = EmiSearchTooltipCache.ID;

    /** 突き合わせで違った品がこれを越えたら(かつ下の割合も越えたら)、品ではなく鍵に無い何かが変わったとみる。 */
    static final int MANY_CHANGED = 64;
    static final double MANY_CHANGED_RATIO = 0.02;
    /** EMI の読み込みの終わりを待つ上限。 */
    private static final long WAIT_LOADED_MILLIS = 180_000L;

    /** 焼き付けの回。新しい焼き付けが始まったら、前の回の突き合わせと保存は捨てる。 */
    private static final AtomicInteger GENERATION = new AtomicInteger();
    /** 今の焼き付けの回の状態(焼き付けの間だけ。EMI の読み込みのスレッドだけが触る)。 */
    private static volatile Session session;
    /** 焼き付けか突き合わせの間に Shift・Ctrl・Alt が押された(描画のスレッドの tick で見る)。 */
    private static volatile boolean modifierSeen;
    /** 焼き付けか突き合わせが動いている(tick で修飾キーを見るか)。 */
    private static volatile boolean watching;
    private static final Object WRITE_LOCK = new Object();

    private TooltipCacheClient() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(ID, TooltipCacheClient::watchModifiers));
        // 設定の画面で止めた: 今の回の作り置きを捨てる(突き合わせは自分で isOn を見て止まる)
        Features.registry().onActiveChange(ID, active -> {
            session = null;
            GENERATION.incrementAndGet();
        });
    }

    static Path file() {
        return FMLPaths.GAMEDIR.get().resolve(GomacraftUtility.MOD_ID).resolve("emi_search_cache").resolve("tooltips.bin");
    }

    private static void watchModifiers() {
        if (watching && (Screen.hasShiftDown() || Screen.hasControlDown() || Screen.hasAltDown())) {
            modifierSeen = true;
        }
    }

    // ---- 焼き付けの中(EMI の読み込みのスレッド) ----

    /** 焼き付けの頭。 */
    public static void begin() {
        int generation = GENERATION.incrementAndGet();
        session = null;
        modifierSeen = false;
        watching = true;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        long start = System.nanoTime();
        Map<String, String> key = currentKey(mc, level);
        Map<String, Entry> stored = Map.of();
        String outcome;
        try {
            TooltipStore.Snapshot snapshot = TooltipStore.read(file());
            if (snapshot == null) {
                outcome = "保存が無いので作る";
            } else {
                List<String> differ = TooltipStore.mismatches(snapshot.key(), key);
                if (differ.isEmpty()) {
                    stored = snapshot.entries();
                    outcome = "鍵が同じ(" + stored.size() + " 品)";
                } else {
                    outcome = "鍵が違うので作り直す(違い: " + String.join(", ", differ) + ")";
                }
            }
        } catch (IOException | RuntimeException e) {
            // 壊れた・形が違う保存は捨てて普通に作る(次の保存で上書きする)
            outcome = "保存を読めないので作り直す(" + FeatureRegistry.describe(e) + ")";
        }
        session = new Session(generation, key, stored, level.registryAccess());
        LOGGER.info("gomacraft_utility: EMI の検索の作り置き: {}(鍵と読み込み {} ms)", outcome,
                (System.nanoTime() - start) / 1_000_000L);
    }

    /** 作り置きの文(無ければ null。EMI に作らせる)。 */
    public static List<Component> lookup(EmiStack stack) {
        Session s = session;
        if (s == null) {
            return null;
        }
        s.pendingStack = stack;
        s.pendingKey = null;
        if (stack.getClass() != ItemEmiStack.class) {
            // 品(アイテム)だけを作り置く。液体などは軽く、EMI のほかの型は形を知らない
            return null;
        }
        String stackKey = stackKey(s, stack);
        s.pendingKey = stackKey;
        if (stackKey == null) {
            return null;
        }
        Entry entry = s.stored.get(stackKey);
        if (entry == null || entry.unstable()) {
            return null;
        }
        s.baked.add(new Baked(stack, stackKey, entry.lines(), true));
        s.served++;
        return TooltipLines.serve(entry.lines());
    }

    /** EMI が作った文を覚える(保存と、作り直しの検索の木のため)。 */
    public static void record(EmiStack stack, List<Component> tooltip) {
        Session s = session;
        if (s == null) {
            return;
        }
        String stackKey = s.pendingStack == stack ? s.pendingKey : null;
        s.pendingStack = null;
        s.pendingKey = null;
        s.baked.add(new Baked(stack, stackKey, TooltipLines.capture(tooltip), false));
    }

    /** 焼き付けの終わり。 */
    public static void finish() {
        Session s = session;
        session = null;
        if (s == null || s.generation != GENERATION.get()) {
            watching = false;
            return;
        }
        Set<EmiStack> baked = EmiSearch.bakedStacks;
        if (s.served == 0) {
            watching = false;
            Map<String, Entry> entries = entries(s, Map.of(), Set.of());
            startThread("save", () -> save(s, entries, "作り直した " + entries.size() + " 品"));
            return;
        }
        LOGGER.info("gomacraft_utility: EMI の検索の作り置き: {} 品を読み直した。裏で突き合わせる", s.served);
        startThread("check", () -> new Checker(s, baked).run());
    }

    private static void startThread(String what, Runnable body) {
        Thread thread = new Thread(() -> Features.guard(ID, body), "gomacraft_utility emi search cache " + what);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    // ---- 保存 ----

    /**
     * 保存する品の文。鍵の無い品(液体など・components を書き出せない品)は入れない。
     *
     * @param fresh    突き合わせで作り直した文(品の鍵 → 文)
     * @param unstable 不安定の印を付ける品の鍵
     */
    private static Map<String, Entry> entries(Session s, Map<String, String[]> fresh, Set<String> unstable) {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (Baked b : s.baked) {
            if (b.stackKey == null) {
                continue;
            }
            Entry before = s.stored.get(b.stackKey);
            if (unstable.contains(b.stackKey) || (before != null && before.unstable())) {
                // 前から不安定な品は、鍵が同じ間は不安定のまま(鍵が変われば stored は空なので消える)
                out.put(b.stackKey, Entry.unstableEntry());
            } else {
                out.put(b.stackKey, Entry.of(fresh.containsKey(b.stackKey) ? fresh.get(b.stackKey) : b.lines));
            }
        }
        return out;
    }

    private static void save(Session s, Map<String, Entry> entries, String what) {
        if (modifierSeen) {
            LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 修飾キー(Shift・Ctrl・Alt)が押されていたので保存しない");
            return;
        }
        synchronized (WRITE_LOCK) {
            if (s.generation != GENERATION.get() || !Features.registry().isOn(ID)) {
                return;
            }
            long start = System.nanoTime();
            try {
                TooltipStore.write(file(), s.key, entries);
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 保存した({}。{} ms)", what,
                        (System.nanoTime() - start) / 1_000_000L);
            } catch (IOException e) {
                // 保存できなくても EMI は困らない(次の起動で作り直す)
                LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 保存できない: {}", FeatureRegistry.describe(e));
                try {
                    Files.deleteIfExists(file().resolveSibling(file().getFileName() + ".tmp"));
                } catch (IOException ignored) {
                    // 一時のファイルは次の保存で上書きされる
                }
            }
        }
    }

    // ---- 突き合わせ(裏のスレッド) ----

    /**
     * 作り置きから渡した品の文を作り直して突き合わせる。違えば検索の木のツールチップの部分を作り直して差し替え、保存を書き直す。
     *
     * <p>⚠ EMI の {@code ItemStackMixin} は、焼き付けの外では、ツールチップの終わりに Mod の名前の行を足す
     * ({@code appendItemModId} と {@code appendModId} が入のとき)。焼き付けは足さないよう全体の旗を切るが、ここで旗を切ると
     * 遊んでいる人のツールチップからも Mod の名前が消えるので、旗には触らず、足された 1 行を取り除いてから比べる
     * ({@link #withoutModName})。
     */
    private static final class Checker {
        private final Session session;
        private final Set<EmiStack> baked;

        Checker(Session session, Set<EmiStack> baked) {
            this.session = session;
            this.baked = baked;
        }

        private boolean stale() {
            return session.generation != GENERATION.get() || EmiSearch.bakedStacks != baked
                    || !Features.registry().isOn(ID);
        }

        void run() {
            try {
                check();
            } finally {
                watching = false;
            }
        }

        private void check() {
            long deadline = System.currentTimeMillis() + WAIT_LOADED_MILLIS;
            while (!EmiReloadManager.isLoaded()) {
                if (stale() || System.currentTimeMillis() > deadline) {
                    return;
                }
                try {
                    Thread.sleep(200L);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            long start = System.nanoTime();
            Map<String, String[]> fresh = new HashMap<>();
            Set<String> changed = new java.util.HashSet<>();
            Set<String> failed = new java.util.HashSet<>();
            Set<String> wobbly = new java.util.HashSet<>();
            int checked = 0;
            for (Baked b : session.baked) {
                if (!b.served) {
                    continue;
                }
                if ((checked++ & 255) == 0 && stale()) {
                    return;
                }
                String[] lines;
                try {
                    lines = freshLines(b.stack);
                    if (!java.util.Arrays.equals(lines, b.lines)) {
                        // 違ったら、もう 1 回作って確かめる。2 回で違えば、作るたびに変わる文(時刻・描画のスレッドとの
                        // 取り合いで揺れる Mod の文 —— 訳の表を一時に差し替える Mod がある)なので、文は前回のまま置き、
                        // 不安定の印だけ付ける
                        String[] again = freshLines(b.stack);
                        if (!java.util.Arrays.equals(lines, again)) {
                            wobbly.add(b.stackKey);
                            continue;
                        }
                    }
                } catch (RuntimeException e) {
                    // EMI の焼き付けなら、この品はツールチップの木に入らない(EMI が例外を拾う)
                    failed.add(b.stackKey);
                    continue;
                }
                if (!java.util.Arrays.equals(lines, b.lines)) {
                    changed.add(b.stackKey);
                    fresh.put(b.stackKey, lines);
                }
            }
            if (stale()) {
                return;
            }
            long millis = (System.nanoTime() - start) / 1_000_000L;
            if (modifierSeen) {
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 突き合わせの間に修飾キーが押されたので、結果を使わない({} ms)",
                        millis);
                return;
            }
            boolean many = changed.size() + failed.size() > Math.max(MANY_CHANGED, checked * MANY_CHANGED_RATIO);
            if (changed.isEmpty() && failed.isEmpty()) {
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 突き合わせた {} 品は同じ(作るたびに変わる品 {})({} ms)",
                        checked, wobbly.size(), millis);
            } else {
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 突き合わせた {} 品のうち {} 品が違い、{} 品が例外、"
                                + "{} 品が作るたびに変わる({} ms)。検索の木を作り直す。{}。例: {}",
                        checked, changed.size(), failed.size(), wobbly.size(), millis,
                        many ? "多いので、鍵に無い何か(設定・サーバのデータ)が変わったとみて全部を書き直す"
                                : "違った品は以後作り置きにしない",
                        changed.stream().limit(5).toList());
                rebuild(fresh, failed);
            }
            boolean newStacks = session.baked.stream().anyMatch(b -> !b.served && b.stackKey != null
                    && !session.stored.containsKey(b.stackKey));
            if (!changed.isEmpty() || !failed.isEmpty() || !wobbly.isEmpty() || newStacks) {
                Set<String> unstable = new java.util.HashSet<>(failed);
                unstable.addAll(wobbly);
                if (!many) {
                    unstable.addAll(changed);
                }
                Map<String, Entry> entries = entries(session, fresh, unstable);
                if (many) {
                    // 鍵に無い何かが変わった: 品の不安定の印は付けず、作り直した文で全部を書き直す
                    for (String k : failed) {
                        entries.remove(k);
                    }
                }
                save(session, entries, "突き合わせの後 " + entries.size() + " 品");
            }
        }

        /** 検索の木のツールチップの部分を、作り直した文で作り直して差し替える(名前・Mod 名・別名の木はそのまま)。 */
        private void rebuild(Map<String, String[]> fresh, Set<String> failed) {
            SuffixArray<SearchStack> tooltips = new SuffixArray<>();
            for (Baked b : session.baked) {
                String[] lines = b.lines;
                if (b.served && b.stackKey != null) {
                    if (failed.contains(b.stackKey)) {
                        continue;
                    }
                    lines = fresh.getOrDefault(b.stackKey, b.lines);
                }
                if (lines == null) {
                    continue;
                }
                SearchStack searchStack = new SearchStack(b.stack);
                for (String line : lines) {
                    // EMI の焼き付けと同じ小文字の取り方(既定のロケール)
                    tooltips.add(searchStack, line.toLowerCase());
                }
            }
            tooltips.generate();
            Minecraft.getInstance().execute(() -> Features.guard(ID, () -> {
                if (EmiSearch.bakedStacks == baked && session.generation == GENERATION.get()) {
                    EmiSearch.tooltips = tooltips;
                    // 今の検索語の結果は、木を引いた時点で決まるので、引き直す
                    EmiSearch.update();
                }
            }));
        }
    }

    /** 突き合わせのための作り直し(EMI の焼き付けと同じく描画のスレッドの外で作るので、player は null で呼ばれる)。 */
    private static String[] freshLines(EmiStack stack) {
        return TooltipLines.capture(withoutModName(stack, stack.getTooltipText()));
    }

    /** EMI が焼き付けの外で足す Mod の名前の 1 行を取り除く(足されていなければそのまま)。 */
    static List<Component> withoutModName(EmiStack stack, List<Component> tooltip) {
        if (tooltip == null || tooltip.isEmpty() || !(EmiConfig.appendItemModId && EmiConfig.appendModId)) {
            return tooltip;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItemStack().getItem());
        String modName = EmiUtil.getModName(id.getNamespace());
        // 後ろから探す(EMI の足しは RETURN で入り、後で RETURN に入る Mod の行がその後ろに来ることがある)
        for (int i = tooltip.size() - 1; i >= 1; i--) {
            Component line = tooltip.get(i);
            if (line != null && modName.equals(line.getString())) {
                List<Component> copy = new ArrayList<>(tooltip);
                copy.remove(i);
                return copy;
            }
        }
        return tooltip;
    }

    // ---- 鍵 ----

    /**
     * 今の鍵(文を変えうるものの名前 → 値)。1 つでも違えば作り置きを使わない。足すのはここだけ(名前は保存に書かれ、
     * 外れたときにログに出る)。
     */
    static Map<String, String> currentKey(Minecraft mc, ClientLevel level) {
        Map<String, String> key = new LinkedHashMap<>();
        key.put("format", Integer.toString(TooltipStore.FORMAT));
        key.put("minecraft", SharedConstants.getCurrentVersion().getName());
        // Mod の組と版(EMI とこの Mod を含む)
        key.put("mods", TooltipStore.fingerprint(ModList.get().getMods().stream()
                .map(m -> m.getModId() + "@" + m.getVersion())));
        // 版の同じ作り直しにも気付くよう、jar の名前・大きさ・更新の時刻も(中身の指紋は、全部の jar を読むので取らない)
        key.put("mod_files", TooltipStore.fingerprint(ModList.get().getModFiles().stream()
                .map(f -> describeFile(f.getFile().getFilePath()))));
        key.put("language", mc.getLanguageManager().getSelected());
        // 訳の中身(資源のパック・Mod・KubeJS の訳を全部含む、読み込まれた後の表)
        key.put("translations", TooltipStore.fingerprint(Language.getInstance().getLanguageData().entrySet().stream()
                .map(e -> e.getKey() + "\u0000" + e.getValue())));
        key.put("resource_packs", String.join("\n", mc.getResourcePackRepository().getSelectedIds()));
        key.put("server", TooltipStore.digest(serverIdentity(mc)));
        RegistryAccess access = level.registryAccess();
        key.put("registries", TooltipStore.fingerprint(access.registries()
                .flatMap(e -> e.value().keySet().stream().map(id -> e.key().location() + " " + id))));
        key.put("tags", TooltipStore.fingerprint(access.registries().flatMap(e -> tagLines(e.value()))));
        key.put("recipes", TooltipStore.fingerprint(level.getRecipeManager().getRecipes().stream()
                .map(r -> r.id().toString())));
        return key;
    }

    private static <T> Stream<String> tagLines(Registry<T> registry) {
        String name = registry.key().location().toString();
        return registry.getTags().flatMap(pair -> {
            HolderSet.Named<T> set = pair.getSecond();
            String tag = name + " #" + pair.getFirst().location();
            return set.stream().map(h -> tag + " " + h.unwrapKey().map(k -> k.location().toString()).orElse("?"));
        });
    }

    private static String describeFile(Path path) {
        String name = String.valueOf(path.getFileName());
        try {
            return name + "|" + Files.size(path) + "|" + Files.getLastModifiedTime(path).toMillis();
        } catch (IOException | RuntimeException e) {
            // jar の中の jar など、大きさを測れないもの(外の jar の大きさが変われば気付く)
            return name + "|?";
        }
    }

    private static String serverIdentity(Minecraft mc) {
        var single = mc.getSingleplayerServer();
        if (single != null) {
            return "world:" + single.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        }
        var server = mc.getCurrentServer();
        return server != null ? "server:" + server.ip : "unknown";
    }

    /** 品の鍵(品の id・数・components の SNBT)。components を書き出せない品は null(作り置きにしない)。 */
    private static String stackKey(Session s, EmiStack stack) {
        ItemStack item = stack.getItemStack();
        String base = BuiltInRegistries.ITEM.getKey(item.getItem()) + "#" + item.getCount();
        DataComponentPatch patch = item.getComponentsPatch();
        if (patch.isEmpty()) {
            return base;
        }
        try {
            return DataComponentPatch.CODEC.encodeStart(s.ops, patch).result()
                    .map(tag -> base + "|" + tag)
                    .orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- 状態 ----

    /** 焼き付けで EMI に渡した文(作り置きから渡したか、EMI が作ったか)。並びは焼き付けの並び。 */
    private record Baked(EmiStack stack, String stackKey, String[] lines, boolean served) {
    }

    private static final class Session {
        final int generation;
        final Map<String, String> key;
        final Map<String, Entry> stored;
        final RegistryOps<Tag> ops;
        final List<Baked> baked = new ArrayList<>();
        int served;
        /** {@link #lookup} が鍵を作った品(続く {@link #record} が同じ品なら使う)。 */
        EmiStack pendingStack;
        String pendingKey;

        Session(int generation, Map<String, String> key, Map<String, Entry> stored, RegistryAccess access) {
            this.generation = generation;
            this.key = key;
            this.stored = stored;
            this.ops = access.createSerializationContext(NbtOps.INSTANCE);
        }
    }
}
