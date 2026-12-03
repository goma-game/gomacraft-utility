package gomacraft.utility.features.emi_search_tooltip_cache.client;

import dev.emi.emi.EmiUtil;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.stack.ItemEmiStack;
import dev.emi.emi.config.EmiConfig;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.EmiScreenManager;
import dev.emi.emi.search.EmiSearch;
import dev.emi.emi.search.SearchStack;
import gomacraft.utility.Features;
import gomacraft.utility.GomacraftUtility;
import gomacraft.utility.feature.FeatureRegistry;
import gomacraft.utility.features.emi_search_tooltip_cache.EmiSearchTooltipCache;
import gomacraft.utility.features.emi_search_tooltip_cache.ModifierLog;
import gomacraft.utility.features.emi_search_tooltip_cache.TooltipLines;
import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore;
import gomacraft.utility.features.emi_search_tooltip_cache.TooltipStore.Entry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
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
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * EMI の検索の作り置きの中身(理由と形は {@link EmiSearchTooltipCache})。
 *
 * <p>流れ(どれも {@code EmiSearchBakeMixin} から呼ぶ):
 * <ol>
 *   <li>{@link #begin}(焼き付けの頭。EMI の読み込みのスレッド): 今の鍵を作り、保存を読み、鍵が同じなら品ごとの文を使える状態にする。</li>
 *   <li>{@link #lookup} / {@link #record}(品ごと): 作り置きが在れば渡す。無ければ EMI が作った文を、作っていた時刻と覚える。</li>
 *   <li>{@link #finish}(焼き付けの終わり): 作り置きを 1 つも使わなかったなら保存する。使ったなら、裏で突き合わせる
 *       ({@link Checker})。</li>
 * </ol>
 *
 * <p>修飾キー(Shift・Ctrl・Alt)を押していたかもしれない間に作った文は、品ごとに外す({@link ModifierLog})。焼き付けで作った分は
 * 保存しない(次の回にまた作る)。突き合わせで作った分は、キーが離れてから作り直す。
 */
public final class TooltipCacheClient {
    static final Logger LOGGER = LoggerFactory.getLogger(GomacraftUtility.MOD_ID);
    private static final String ID = EmiSearchTooltipCache.ID;

    /** 突き合わせで違った品がこれを越えたら(かつ下の割合も越えたら)、品ではなく鍵に無い何かが変わったとみる。 */
    static final int MANY_CHANGED = 64;
    static final double MANY_CHANGED_RATIO = 0.02;
    /**
     * 修飾キーで外した品を作り直す回数の上限と、キーが離れているのを待つ時間(待ちきれなければ、確かめた分だけを使い、
     * 残りは保存から外す)。
     */
    private static final int MAX_ROUNDS = 8;
    private static final long KEYS_UP_NANOS = 1_000_000_000L;
    private static final long WAIT_KEYS_UP_MILLIS = 120_000L;

    /** 焼き付けの回。新しい焼き付けが始まったら、前の回の突き合わせと保存は捨てる。 */
    private static final AtomicInteger GENERATION = new AtomicInteger();
    /** 今の焼き付けの回の状態(焼き付けの間だけ。EMI の読み込みのスレッドだけが触る)。 */
    private static volatile Session session;
    private static final ModifierLog MODIFIERS = new ModifierLog();
    private static final Object WRITE_LOCK = new Object();

    private TooltipCacheClient() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(ID, () -> MODIFIERS.observe(System.nanoTime(),
                        Screen.hasShiftDown() || Screen.hasControlDown() || Screen.hasAltDown())));
        // 設定の画面で止めた・動かし直した: 今の回の作り置きを捨てる(突き合わせと保存は回が変わったのを見て止まる)
        Features.registry().onActiveChange(ID, active -> {
            session = null;
            GENERATION.incrementAndGet();
        });
    }

    /** ログの枠の名前: Mod のサーバ(NeoForge)の保存の枠。 */
    static final String POOL_MOD = "Mod のサーバの枠";
    /** ログの枠の名前: NeoForge でないサーバ(ロビーなど)の保存の枠。数えは別({@link TooltipStore#MAX_OTHER_SLOTS})。 */
    static final String POOL_OTHER = "NeoForge でないサーバの枠";

    /** 保存の置き場。保存は鍵ごとに 1 つ({@link TooltipStore#slotFile}。数の上限と消す順は {@link TooltipStore#MAX_SLOTS})。 */
    static Path dir() {
        return FMLPaths.GAMEDIR.get().resolve(GomacraftUtility.MOD_ID).resolve("emi_search_cache");
    }

    /**
     * 突き合わせの済んでいない印を消す(印は保存ごと —— {@link TooltipStore#uncheckedMark})。印は作り置きを渡す前に置き、
     * 突き合わせが最後まで走ったら消す。印が残っていれば(ゲームを閉じた・抜けた・機能を止めた・待ちが切れた)、次にその
     * 保存の鍵で入った回は、保存を信用せずに作り直す。
     */
    private static void clearUncheckedMark(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(TooltipStore.uncheckedMark(file));
        } catch (IOException e) {
            LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 突き合わせの印を消せない(次の回は作り直す): {}",
                    FeatureRegistry.describe(e));
        }
    }

    // ---- 焼き付けの中(EMI の読み込みのスレッド) ----

    /** 焼き付けの頭。 */
    public static void begin() {
        int generation = GENERATION.incrementAndGet();
        session = null;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        // NeoForge でないサーバ(ロビーなど。入れるのは vanilla_server_join)も使う。ただし保存は別の置き場の別の枠に置き、
        // 数えも別にする(Mod のサーバの保存を数の上限から押し出さない —— TooltipStore#MAX_OTHER_SLOTS)
        boolean other = nonNeoForge(mc.getConnection());
        Path dir = other ? TooltipStore.otherDir(dir()) : dir();
        int keep = other ? TooltipStore.MAX_OTHER_SLOTS : TooltipStore.MAX_SLOTS;
        String pool = other ? POOL_OTHER : POOL_MOD;
        removeLegacy();
        long start = System.nanoTime();
        Map<String, String> key;
        try {
            key = currentKey(mc, level);
        } catch (RuntimeException e) {
            // 鍵を作れない(読み込みの部品の思わぬ形など): 機能を止めず、この回は作り置きを使わない(EMI が普通に作る。
            // 鍵が無いので保存もしない)。次の起動で、また鍵を作ってみる
            LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 鍵を作れないので、この回は使わない({})",
                    FeatureRegistry.describe(e));
            return;
        }
        Map<String, Entry> stored = Map.of();
        String outcome;
        // 取れなかった値を含む鍵は、どれとも合わない。保存すると、使える保存を数の上限から押し出すだけなので保存しない
        Path file = TooltipStore.available(key) ? TooltipStore.slotFile(dir, key) : null;
        try {
            TooltipStore.Snapshot snapshot = file == null ? null : TooltipStore.read(file);
            if (file == null) {
                outcome = "鍵の値を取れなかったので作る(保存しない。取れなかった値: "
                        + String.join(", ", unavailableNames(key)) + ")";
            } else if (snapshot == null) {
                outcome = "鍵の同じ保存が無いので作る" + missDetail(dir, file, key);
            } else {
                List<String> differ = TooltipStore.mismatches(snapshot.key(), key);
                if (!differ.isEmpty()) {
                    // 指紋は同じで鍵が違う(まず起きない): 信用せずに作り直す
                    outcome = "鍵が違うので作り直す(違い: " + String.join(", ", differ) + ")";
                } else if (Files.exists(TooltipStore.uncheckedMark(file))) {
                    outcome = "前の回の突き合わせが最後まで走らなかったので、保存を信用せずに作り直す";
                } else {
                    // 渡す前に印を置く(この回の突き合わせが最後まで走らなければ、次の回は信用しない)
                    Files.writeString(TooltipStore.uncheckedMark(file), "");
                    stored = snapshot.entries();
                    outcome = "鍵が同じ(" + stored.size() + " 品)";
                    touch(file);
                }
            }
        } catch (IOException | RuntimeException e) {
            // 壊れた・形が違う保存・印を置けないときは、作り置きを使わずに普通に作る(次の保存で上書きする)
            stored = Map.of();
            outcome = "保存を読めないので作り直す(" + FeatureRegistry.describe(e) + ")";
        }
        if (generation != GENERATION.get()) {
            // 鍵を作っている間に設定で止めた・動かし直した: この回は作り置きを使わない
            return;
        }
        session = new Session(generation, key, file, dir, keep, pool, stored, level.registryAccess(), mc.getConnection());
        LOGGER.info("gomacraft_utility: EMI の検索の作り置き[{}]: {}(鍵と読み込み {} ms)", pool, outcome,
                (System.nanoTime() - start) / 1_000_000L);
    }

    /**
     * 相手が NeoForge でない接続か(NeoForge が接続に付けた種類が「NeoForge でない」とはっきりしているときだけ真)。
     * 種類を読めない形なら偽にする(作り置きは鍵の照合と突き合わせで守られるので、使っても困らない)。
     */
    private static boolean nonNeoForge(ClientPacketListener listener) {
        if (listener == null) {
            return false;
        }
        try {
            return ChannelAttributes.getConnectionType(listener.getConnection()) == ConnectionType.OTHER;
        } catch (RuntimeException e) {
            LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 接続の種類を読めない(NeoForge のサーバとみなす): {}",
                    FeatureRegistry.describe(e));
            return false;
        }
    }

    private static volatile boolean legacyChecked;

    /** 前の形の 1 つだけの保存を消す(起動ごとに 1 回。理由は {@link TooltipStore#removeLegacy})。 */
    private static void removeLegacy() {
        if (legacyChecked) {
            return;
        }
        try {
            if (TooltipStore.removeLegacy(dir())) {
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 前の形の保存を消した(保存を鍵ごとに分けた。前の保存は"
                        + "この Mod の版が変わったので、もう合わない)");
            }
            // 消せた(か、無かった)ときだけ済みにする。消せなければ、次の回にまた消してみる
            legacyChecked = true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 前の形の保存を消せない(次の回にまた消してみる): {}",
                    FeatureRegistry.describe(e));
        }
    }

    /** 使った時刻を記す(数の上限で消す順のため)。記せなくても、この回の作り置きは使う。 */
    private static void touch(Path file) {
        try {
            TooltipStore.touch(file);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 使った時刻を記せない(先に消える見込み): {}",
                    FeatureRegistry.describe(e));
        }
    }

    /** 鍵の同じ保存が無いとき、いちばん新しく使った保存との鍵の違い(ログに出す。読めなければ出さない)。 */
    private static String missDetail(Path dir, Path file, Map<String, String> key) {
        List<Path> others;
        try {
            others = TooltipStore.slots(dir);
        } catch (IOException | RuntimeException e) {
            return "";
        }
        for (Path other : others) {
            if (other.equals(file)) {
                continue;
            }
            try {
                Map<String, String> otherKey = TooltipStore.readKey(other);
                if (otherKey != null) {
                    return "(いちばん新しく使った保存との違い: " + String.join(", ", TooltipStore.mismatches(otherKey, key)) + ")";
                }
            } catch (IOException | RuntimeException e) {
                // 読めない保存(壊れた・消された)は飛ばして、次に新しい保存と比べる
            }
        }
        return others.isEmpty() ? "(保存は無い)" : "";
    }

    /** ファイルの大きさ(測れなければ -1。ログのためだけ)。 */
    private static long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException | RuntimeException e) {
            return -1L;
        }
    }

    private static List<String> unavailableNames(Map<String, String> key) {
        return key.entrySet().stream()
                .filter(e -> e.getValue() == null || e.getValue().startsWith(TooltipStore.UNAVAILABLE))
                .map(Map.Entry::getKey).toList();
    }

    /** 作り置きの文(無ければ null。EMI に作らせる)。 */
    public static List<Component> lookup(EmiStack stack) {
        Session s = current();
        if (s == null) {
            return null;
        }
        s.pendingStack = stack;
        s.pendingKey = null;
        String stackKey = null;
        Entry entry = null;
        // 品(アイテム)だけを作り置く。液体などは軽く、EMI のほかの型は形を知らない
        if (stack.getClass() == ItemEmiStack.class) {
            stackKey = stackKey(s, stack);
            entry = stackKey == null ? null : s.stored.get(stackKey);
        }
        s.pendingKey = stackKey;
        if (entry != null && !entry.unstable() && entry.lines() != null) {
            s.baked.add(new Baked(stack, stackKey, entry.lines(), true, 0L, 0L));
            s.served++;
            return TooltipLines.serve(entry.lines());
        }
        // EMI が作る。作り始めの時刻(修飾キーを押していたかを、品ごとに見るため)
        s.pendingStart = System.nanoTime();
        return null;
    }

    /** EMI が作った文を覚える(保存と、作り直しの検索の木のため)。 */
    public static void record(EmiStack stack, List<Component> tooltip) {
        Session s = current();
        if (s == null) {
            return;
        }
        long end = System.nanoTime();
        boolean same = s.pendingStack == stack;
        String stackKey = same ? s.pendingKey : null;
        long start = same ? s.pendingStart : end;
        s.pendingStack = null;
        s.pendingKey = null;
        s.baked.add(new Baked(stack, stackKey, TooltipLines.capture(tooltip), false, start, end));
    }

    /** 今の回のセッション(設定で止めた・動かし直した後の、前の回のセッションは使わない)。 */
    private static Session current() {
        Session s = session;
        return s != null && s.generation == GENERATION.get() ? s : null;
    }

    /** 焼き付けの終わり。 */
    public static void finish() {
        Session s = session;
        session = null;
        if (s == null || s.generation != GENERATION.get()) {
            return;
        }
        Set<EmiStack> baked = EmiSearch.bakedStacks;
        long bakeEnd = System.nanoTime();
        if (s.served == 0) {
            startThread("save", () -> {
                resolveBakeTaint(s, bakeEnd);
                Map<String, Entry> entries = entries(s, Map.of(), Set.of(), Set.of());
                save(s, entries, "作り直した " + entries.size() + " 品");
            });
            return;
        }
        LOGGER.info("gomacraft_utility: EMI の検索の作り置き: {} 品を読み直した。裏で突き合わせる", s.served);
        startThread("check", () -> {
            // 修飾キーを押していたかを決められなくても、突き合わせは続ける(保存だけを止める)
            resolveBakeTaint(s, bakeEnd);
            new Checker(s, baked).check();
        });
    }

    /**
     * 焼き付けで EMI が作った品のうち、修飾キーを押していたかもしれない間に作った品を決めて覚える(焼き付けの後の tick を
     * 待ってから。区間の記録は古いものから捨てるので、保存の時まで待たずに、ここで 1 回だけ決める)。決められなければ
     * (tick を待つ間に回が変わった)、この回の保存を止める。
     */
    private static void resolveBakeTaint(Session s, long bakeEnd) {
        if (!waitObserved(bakeEnd, () -> s.generation != GENERATION.get() || !Features.registry().isOn(ID), "焼き付けの後の修飾キーの確かめ")) {
            s.saveBlocked = true;
            return;
        }
        for (Baked b : s.baked) {
            if (!b.served && MODIFIERS.touched(b.start, b.end)) {
                s.bakeTainted.add(b);
            }
        }
    }

    private static void startThread(String what, Runnable body) {
        Thread thread = new Thread(() -> Features.guard(ID, body), "gomacraft_utility emi search cache " + what);
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /**
     * {@code time} の後に描画のスレッドの tick が来るまで待つ。時間では切らず、{@code stale} が真になったら切る
     * (切ったら warn を出して false。押していたかを決められない)。
     */
    private static boolean waitObserved(long time, BooleanSupplier stale, String what) {
        while (!MODIFIERS.observedAfter(time)) {
            if (stale.getAsBoolean() || !sleep(50L)) {
                LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: {}の待ちを切った(描画の tick の前に、回が変わった・機能が止まった・抜けた・止めた)",
                        what);
                return false;
            }
        }
        return true;
    }

    private static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // ---- 保存 ----

    /**
     * 保存する品の文。鍵の無い品(液体など・components を書き出せない品)と、修飾キーを押していたかもしれない間に
     * 焼き付けで作った品は入れない(次の回にまた作る)。
     *
     * @param fresh      突き合わせで作り直した文(品の鍵 → 文)
     * @param unstable   不安定の印を付ける品の鍵
     * @param unverified 作り置きから渡したが、突き合わせで確かめられなかった品の鍵(保存しない。次の回にまた作る —— 保存の
     *                   中身は全部、確かめたか EMI が作ったものにする)
     */
    private static Map<String, Entry> entries(Session s, Map<String, String[]> fresh, Set<String> unstable,
            Set<String> unverified) {
        Map<String, Entry> out = new LinkedHashMap<>();
        for (Baked b : s.baked) {
            if (b.stackKey == null || (b.served && unverified.contains(b.stackKey))) {
                continue;
            }
            String[] lines = fresh.containsKey(b.stackKey) ? fresh.get(b.stackKey) : b.lines;
            if (!TooltipStore.fits(b.stackKey, lines)) {
                // 保存の上限を越える品は保存しない(1 品のために全体の保存を止めない)
                continue;
            }
            Entry before = s.stored.get(b.stackKey);
            if (unstable.contains(b.stackKey) || (before != null && before.unstable())) {
                // 前から不安定な品は、鍵が同じ間は不安定のまま(鍵が変われば stored は空なので消える)
                out.put(b.stackKey, Entry.unstableEntry());
            } else if (fresh.containsKey(b.stackKey)) {
                out.put(b.stackKey, Entry.of(fresh.get(b.stackKey)));
            } else if (b.served || !s.bakeTainted.contains(b)) {
                out.put(b.stackKey, Entry.of(b.lines));
            }
        }
        return out;
    }

    /**
     * 保存する。書けたら、突き合わせの済んでいない印を消す(保存の中身は全部、確かめたか EMI が作ったもの)。
     * 修飾キーを押していたかを決められなかった回は保存しない(印は残り、次の回は作り直す)。
     */
    private static void save(Session s, Map<String, Entry> entries, String what) {
        synchronized (WRITE_LOCK) {
            if (s.generation != GENERATION.get() || !Features.registry().isOn(ID)) {
                return;
            }
            if (s.file == null) {
                // 鍵の値を取れなかった回(begin がログに出した)
                return;
            }
            if (s.saveBlocked) {
                LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 修飾キーを押していたかを決められなかったので保存しない"
                        + "(次の回は作り直す)");
                return;
            }
            long start = System.nanoTime();
            try {
                TooltipStore.write(s.file, s.key, entries);
                clearUncheckedMark(s.file);
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き[{}]: 保存した({}。{} バイト。{} ms)", s.pool, what,
                        sizeOf(s.file), (System.nanoTime() - start) / 1_000_000L);
            } catch (IOException e) {
                // 保存できなくても EMI は困らない(次の起動で作り直す)
                LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 保存できない: {}", FeatureRegistry.describe(e));
                try {
                    Files.deleteIfExists(TooltipStore.tmpFile(s.file));
                } catch (IOException ignored) {
                    // 一時のファイルは次の保存で上書きされる
                }
                return;
            }
            // 数の上限を越えた保存を、いちばん長く使っていないものから消す。消せなくても機能は止めない(次の保存でまた消す。
            // Windows では開いているファイルを消せない)
            try {
                List<Path> removed = TooltipStore.prune(s.dir, s.keep, s.file);
                if (!removed.isEmpty()) {
                    LOGGER.info("gomacraft_utility: EMI の検索の作り置き[{}]: 長く使っていない保存と置き去りのファイルを {} 個消した(残すのは {} 個まで)",
                            s.pool, removed.size(), s.keep);
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 古い保存を消せない: {}", FeatureRegistry.describe(e));
            }
        }
    }

    // ---- 突き合わせ(裏のスレッド) ----

    /**
     * 作り置きから渡した品の文を作り直して突き合わせる。違えば検索の木のツールチップの部分を作り直して差し替え、保存を書き直す。
     *
     * <ul>
     *   <li>⚠ EMI の {@code ItemStackMixin} は、焼き付けの外では、ツールチップの終わりに Mod の名前の行を足す
     *       ({@code appendItemModId} と {@code appendModId} が入のとき)。焼き付けは足さないよう全体の旗を切るが、ここで旗を
     *       切ると遊んでいる人のツールチップからも Mod の名前が消えるので、旗には触らず、足された 1 行を取り除いてから比べる
     *       ({@link #withoutModName})。</li>
     *   <li>違った品は、もう 1 回作って確かめる。2 回で違えば、作るたびに変わる文(時刻・描画のスレッドとの取り合いで揺れる
     *       Mod の文 —— 訳の表を一時に切り替える Mod がある)なので、文は前回のまま置き、不安定の印だけ付ける。</li>
     *   <li>修飾キーを押していたかもしれない間に作った品は、キーが離れてから作り直す(回数に上限。確かめられなかった品は、
     *       この回の検索では前回の文のまま置き、保存からは外す)。</li>
     *   <li>ワールドから抜けた・EMI が読み込み直し始めた・機能を止めたら、何も変えずにやめ、warn を出す(抜けた後は品の文を
     *       作れず、例外を「品の不具合」と取り違えるので)。待ちは時間では切らない。やめた回は、突き合わせの済んでいない印
     *       ({@link TooltipStore#uncheckedMark})が残り、次の回はその保存を信用せずに作り直す。</li>
     * </ul>
     */
    private static final class Checker {
        private final Session session;
        private final Set<EmiStack> baked;

        Checker(Session session, Set<EmiStack> baked) {
            this.session = session;
            this.baked = baked;
        }

        private boolean stale() {
            Minecraft mc = Minecraft.getInstance();
            return session.generation != GENERATION.get() || EmiSearch.bakedStacks != baked
                    || mc.level == null || mc.getConnection() != session.connection
                    || !EmiReloadManager.isLoaded() || !Features.registry().isOn(ID);
        }

        /** 読み込みの終わりを待つ間に、待つ意味が無くなったか(読み込みが失敗した・抜けた・回が変わった・止めた)。 */
        private boolean waitingStale() {
            Minecraft mc = Minecraft.getInstance();
            int status = EmiReloadManager.getStatus();
            return session.generation != GENERATION.get() || (status != 1 && status != 2)
                    || mc.level == null || mc.getConnection() != session.connection
                    || !Features.registry().isOn(ID);
        }

        /**
         * 途中でやめた。warn を出す。突き合わせの済んでいない印は残るので、次の回はこの回の保存を信用せずに作り直す
         * (この回の検索は、作り置きの文のまま)。
         */
        private void abort(String where) {
            LOGGER.warn("gomacraft_utility: EMI の検索の作り置き: 突き合わせを{}でやめた(回が変わった・抜けた・EMI が読み込み直した・"
                    + "止めた)。この回の検索は作り置きの文のまま。次の回は作り直す", where);
        }

        void check() {
            // 時間では切らない(EMI の読み込みが長い回もある)。待つ意味が無くなったら切る
            while (!EmiReloadManager.isLoaded()) {
                if (waitingStale() || !sleep(200L)) {
                    abort("EMI の読み込みの終わりを待つ間");
                    return;
                }
            }
            long start = System.nanoTime();
            Map<String, String[]> fresh = new HashMap<>();
            Set<String> changed = new HashSet<>();
            Set<String> failed = new HashSet<>();
            Set<String> wobbly = new HashSet<>();
            List<Baked> queue = session.baked.stream().filter(Baked::served).toList();
            int checked = queue.size();
            int rounds = 0;
            while (!queue.isEmpty() && rounds++ < MAX_ROUNDS) {
                if (rounds > 1 && !waitKeysUp()) {
                    if (stale()) {
                        abort("修飾キーが離れるのを待つ間");
                        return;
                    }
                    // キーが離れないまま待ちきれない: 確かめた分は使い、残りは保存から外す(次の回にまた作る)
                    break;
                }
                List<Result> results = new ArrayList<>(queue.size());
                int n = 0;
                for (Baked b : queue) {
                    if ((n++ & 255) == 0 && stale()) {
                        abort("作り直しの途中");
                        return;
                    }
                    results.add(generate(b));
                }
                long last = System.nanoTime();
                if (stale() || !waitObserved(last, this::stale, "突き合わせの修飾キーの確かめ")) {
                    abort("作り直しの後");
                    return;
                }
                List<Baked> retry = new ArrayList<>();
                for (Result r : results) {
                    if (MODIFIERS.touched(r.start, r.end)) {
                        retry.add(r.baked);
                    } else if (r.failed) {
                        failed.add(r.baked.stackKey);
                    } else if (!Arrays.equals(r.first, r.second)) {
                        wobbly.add(r.baked.stackKey);
                    } else if (!Arrays.equals(r.first, r.baked.lines)) {
                        changed.add(r.baked.stackKey);
                        fresh.put(r.baked.stackKey, r.first);
                    }
                }
                queue = retry;
            }
            if (stale()) {
                abort("終わり");
                return;
            }
            long millis = (System.nanoTime() - start) / 1_000_000L;
            boolean many = changed.size() + failed.size() > Math.max(MANY_CHANGED, checked * MANY_CHANGED_RATIO);
            if (changed.isEmpty() && failed.isEmpty()) {
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 突き合わせた {} 品は同じ(作るたびに変わる品 {}、"
                        + "修飾キーで確かめられなかった品 {})({} ms)", checked, wobbly.size(), queue.size(), millis);
            } else {
                LOGGER.info("gomacraft_utility: EMI の検索の作り置き: 突き合わせた {} 品のうち {} 品が違い、{} 品が例外、"
                                + "{} 品が作るたびに変わる、{} 品は修飾キーで確かめられなかった({} ms)。検索の木を作り直す。{}。例: {}",
                        checked, changed.size(), failed.size(), wobbly.size(), queue.size(), millis,
                        many ? "多いので、鍵に無い何か(設定・サーバのデータ)が変わったとみて全部を書き直す"
                                : "違った品は以後作り置きにしない",
                        changed.stream().limit(5).toList());
                rebuild(fresh, failed);
            }
            Set<String> unverified = new HashSet<>();
            for (Baked b : queue) {
                unverified.add(b.stackKey);
            }
            boolean newStacks = session.baked.stream().anyMatch(b -> !b.served && b.stackKey != null
                    && !session.stored.containsKey(b.stackKey));
            if (!changed.isEmpty() || !failed.isEmpty() || !wobbly.isEmpty() || !unverified.isEmpty() || newStacks
                    || session.saveBlocked) {
                Set<String> unstable = new HashSet<>(failed);
                unstable.addAll(wobbly);
                if (!many) {
                    unstable.addAll(changed);
                }
                // 書けたら印を消す。書けない回(修飾キーを決められなかった)は印が残り、次の回は作り直す
                save(session, entries(session, fresh, unstable, unverified), "突き合わせの後");
            } else {
                // 全部確かめて同じだった: 保存はそのまま信用できる
                clearUncheckedMark(session.file);
            }
        }

        /** 修飾キーが {@link #KEYS_UP_NANOS} の間離れているのを待つ(待ちきれない・回が変わったら false)。 */
        private boolean waitKeysUp() {
            long deadline = System.currentTimeMillis() + WAIT_KEYS_UP_MILLIS;
            while (MODIFIERS.downNow() || System.nanoTime() - MODIFIERS.lastTouched() < KEYS_UP_NANOS) {
                if (stale() || System.currentTimeMillis() > deadline || !sleep(200L)) {
                    return false;
                }
            }
            return true;
        }

        private Result generate(Baked b) {
            long t0 = System.nanoTime();
            try {
                String[] first = freshLines(b.stack);
                String[] second = Arrays.equals(first, b.lines) ? first : freshLines(b.stack);
                return new Result(b, first, second, false, t0, System.nanoTime());
            } catch (RuntimeException e) {
                // EMI の焼き付けなら、この品はツールチップの木に入らない(EMI が例外を拾う)。抜けた後の例外は stale() が見る
                return new Result(b, null, null, true, t0, System.nanoTime());
            }
        }

        /** 検索の木のツールチップの部分を、作り直した文で作り直して差し替える(名前・Mod 名・別名の木はそのまま)。 */
        private void rebuild(Map<String, String[]> fresh, Set<String> failed) {
            SuffixArray<SearchStack> tooltips = new SuffixArray<>();
            for (Baked b : session.baked) {
                String[] lines = b.lines;
                if (b.served) {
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
                if (!stale()) {
                    EmiSearch.tooltips = tooltips;
                    // 今の検索語の結果は、木を引いた時点で決まるので引き直す(空の検索語はツールチップを引かないので、ページを動かさない)
                    var search = EmiScreenManager.search;
                    if (search != null && !search.getValue().isEmpty()) {
                        EmiSearch.update();
                    }
                }
            }));
        }
    }

    /** 突き合わせの 1 品の結果。 */
    private record Result(Baked baked, String[] first, String[] second, boolean failed, long start, long end) {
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
     * 外れたときにログに出る)。数えて 0 になるはずの無いもの(訳・登録)が 0 なら、取れなかったとみて毎回違う値にする
     * (取れないまま同じ値になり、変わったのに気付かない形にしない)。
     *
     * <p>鍵に入れないもの: 設定のフォルダ(検索の履歴・統計など、遊ぶたびに書き換わるファイルがあり、入れると毎回外れる)・
     * KubeJS のスクリプト・Mod が独自に同期するデータ。これらの変化は、裏の突き合わせが見つけて直す。
     */
    static Map<String, String> currentKey(Minecraft mc, ClientLevel level) {
        Map<String, String> key = new LinkedHashMap<>();
        key.put("format", Integer.toString(TooltipStore.FORMAT));
        key.put("minecraft", SharedConstants.getCurrentVersion().getName());
        // Mod の組と版(EMI とこの Mod を含む)
        key.put("mods", TooltipStore.fingerprint(ModList.get().getMods().stream()
                .map(m -> m.getModId() + "@" + m.getVersion())));
        // 版の同じ作り直しにも気付くよう、jar の名前・大きさ・更新の時刻も(中身の指紋は、全部の jar を読むので取らない)。
        // 大きさと時刻はふつうのファイルのときだけ(TooltipStore#describeModFile)。⚠ 名前に IModFile#getFileName を
        // 使わない(パスの名前をそのまま読むので、ファイルシステムの根を渡されると例外になる —— TooltipStore#modFileName)
        key.put("mod_files", TooltipStore.fingerprint(ModList.get().getModFiles().stream()
                .map(f -> {
                    Path path = f.getFile().getFilePath();
                    return TooltipStore.describeModFile(TooltipStore.modFileName(path,
                            f.getMods().stream().map(m -> m.getModId()).toList()), path);
                })));
        key.put("language", mc.getLanguageManager().getSelected());
        // 訳の中身(資源のパック・Mod・KubeJS の訳を含む、読み込まれた後の表)と、表を包む Mod の有無
        Language language = Language.getInstance();
        key.put("translations", nonEmpty(language.getClass().getName() + " " + TooltipStore.fingerprint(
                language.getLanguageData().entrySet().stream().map(e -> e.getKey() + "\u0000" + e.getValue()))));
        key.put("resource_packs", String.join("\n", mc.getResourcePackRepository().getSelectedIds()));
        // 同じ名前のまま中身を差し替えた資源のパックにも気付くよう、フォルダの中の名前・大きさ・更新の時刻も
        key.put("resource_pack_files", resourcePackFiles());
        key.put("server", TooltipStore.digest(serverIdentity(mc)));
        RegistryAccess access = level.registryAccess();
        key.put("registries", nonEmpty(TooltipStore.fingerprint(access.registries()
                .flatMap(e -> e.value().keySet().stream().map(id -> e.key().location() + " " + id)))));
        key.put("tags", TooltipStore.fingerprint(access.registries().flatMap(e -> tagLines(e.value()))));
        key.put("recipes", TooltipStore.fingerprint(level.getRecipeManager().getRecipes().stream()
                .map(r -> r.id().toString())));
        return key;
    }

    /** 指紋が 0 個のものなら、取れなかったとみて毎回違う値にする。 */
    private static String nonEmpty(String fingerprint) {
        return fingerprint.contains(" 0:") || fingerprint.startsWith("0:")
                ? TooltipStore.UNAVAILABLE + System.nanoTime()
                : fingerprint;
    }

    private static <T> Stream<String> tagLines(Registry<T> registry) {
        String name = registry.key().location().toString();
        return registry.getTags().flatMap(pair -> {
            HolderSet.Named<T> set = pair.getSecond();
            String tag = name + " #" + pair.getFirst().location();
            return set.stream().map(h -> tag + " " + h.unwrapKey().map(k -> k.location().toString()).orElse("?"));
        });
    }

    private static String resourcePackFiles() {
        Path dir = FMLPaths.GAMEDIR.get().resolve("resourcepacks");
        if (!Files.isDirectory(dir)) {
            return "none";
        }
        try (Stream<Path> files = Files.list(dir)) {
            return TooltipStore.fingerprint(files.map(TooltipCacheClient::describeFile).toList().stream());
        } catch (IOException | RuntimeException e) {
            return TooltipStore.UNAVAILABLE + System.nanoTime();
        }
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

    /**
     * 焼き付けで EMI に渡した文。並びは焼き付けの並び。
     *
     * @param served 作り置きから渡したか(false なら EMI が作り、{@code start}〜{@code end} がその時刻)
     */
    private record Baked(EmiStack stack, String stackKey, String[] lines, boolean served, long start, long end) {
    }

    private static final class Session {
        final int generation;
        final Map<String, String> key;
        /** この鍵の保存(鍵の値を取れなかった回は null。保存しない)。 */
        final Path file;
        /** この回の保存の置き場・残す数・ログの枠の名前(Mod のサーバと NeoForge でないサーバで別)。 */
        final Path dir;
        final int keep;
        final String pool;
        final Map<String, Entry> stored;
        final RegistryOps<Tag> ops;
        final ClientPacketListener connection;
        final List<Baked> baked = new ArrayList<>();
        /** 焼き付けで EMI が作った品のうち、修飾キーを押していたかもしれない間に作った品({@link #resolveBakeTaint})。 */
        final Set<Baked> bakeTainted = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        /** 修飾キーを押していたかを決められなかった(この回は保存しない)。 */
        volatile boolean saveBlocked;
        int served;
        /** {@link #lookup} が見た品(続く {@link #record} が同じ品なら、その鍵と作り始めの時刻を使う)。 */
        EmiStack pendingStack;
        String pendingKey;
        long pendingStart;

        Session(int generation, Map<String, String> key, Path file, Path dir, int keep, String pool,
                Map<String, Entry> stored, RegistryAccess access, ClientPacketListener connection) {
            this.generation = generation;
            this.key = key;
            this.file = file;
            this.dir = dir;
            this.keep = keep;
            this.pool = pool;
            this.stored = stored;
            this.ops = access.createSerializationContext(NbtOps.INSTANCE);
            this.connection = connection;
        }
    }
}
