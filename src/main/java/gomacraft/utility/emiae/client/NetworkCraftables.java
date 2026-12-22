package gomacraft.utility.emiae.client;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.core.AEConfig;
import appeng.integration.modules.emi.EmiStackHelper;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.IClientRepo;
import appeng.menu.me.items.CraftingTermMenu;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiPlayerInventory;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeManager;
import dev.emi.emi.api.recipe.VanillaEmiRecipeCategories;
import dev.emi.emi.api.recipe.handler.EmiRecipeHandler;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.registry.EmiRecipeFiller;
import dev.emi.emi.registry.EmiStackList;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.CraftablesSettings;
import gomacraft.utility.emiae.EmiAeFeatures;
import gomacraft.utility.netlist.NetworkListChannel;
import gomacraft.utility.netlist.NetworkLists;
import gomacraft.utility.netlist.client.RemoteLists;
import gomacraft.utility.settings.Settings;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * EMI の「作れるもの」の判定に、ネットワークの在庫を数える。数え方の元は 2 つ。
 *
 * <ul>
 *   <li>AE2 のクラフト端末を開いている間(#72): その端末の写し。判定は AE2 のクラフト端末の handler と同じ線: 作業台の
 *       レシピ(category が CRAFTING —— AE2 の {@code EmiUseCraftingRecipeHandler#supportsRecipe})。</li>
 *   <li>それ以外の画面で、今つながるワイヤレスの端末を持っている間(#93。設定 {@link CraftablesSettings#WIRELESS}):
 *       サーバから受け取った網の在庫の一覧({@link RemoteLists}。どの網をどう数えるかは {@link NetworkLists#counted})。
 *       判定は、その画面の EMI の handler の線のまま(EMI が手持ちだけで「作れるもの」を出すときと同じ —— 持ち物の画面なら
 *       2×2 に収まるレシピ、作業台なら 3×3)。材料に網の在庫を足すだけ。網の数は {@link #CAP} で頭打ちで届くので、
 *       EMI のレシピツリーやお気に入りの進み具合に見える網の分の数も、頭打ちの数になる。</li>
 * </ul>
 *
 * <p>EMI は {@code EmiScreenManager#updateCraftables} で、50〜400 ms ごとに手持ち({@code EmiPlayerInventory.of})を
 * 作り直して前と比べ、違えば「作れるもの」を作り直す(手持ちの全部の品の {@code getRecipesByInput} の和集合を、
 * handler の判定で絞る)。ネットワークの中身をそのまま手持ちに入れると、在庫の数が 1 つ動くたびに作り直しが走る
 * (AE2 の設定 {@code exposeNetworkInventoryToEmi} がこの形)。ここでは、次の形で回数と重さを抑える。
 *
 * <ul>
 *   <li>端末の写しを読むのは {@link #CHECK_INTERVAL_MS} に 1 回まで(手持ちの欄が変わったときは待たない)。網の一覧は、
 *       中身が変わったときだけ読み直す(変わらない間は {@link RemoteLists} が同じ実体を返す)。その間は同じ手持ちの実体を
 *       返し、{@link NetworkInventory#isEqual} が実体で比べるので、EMI は作り直さない。</li>
 *   <li>作り直すかは、数を作業台の 1 回分({@link #CAP} 個)で頭打ちにして比べて決める。品が現れた・消えた・頭打ちの
 *       線をまたいだときだけ作り直す。数えるのはアイテムだけ(作業台のレシピの材料)。</li>
 *   <li>和集合と判定は別の糸で回し、そろってから画面の糸で EMI に渡す(それまでは前の答えのまま)。作れるレシピの
 *       組が前と同じなら、すぐには渡し直さない(欄の並べ直しを起こさない)。</li>
 *   <li>端末の写しから EMI に渡す手持ちの数は、頭打ちにしない本当の在庫の数(レシピツリーや一括のお気に入りの進み具合も、
 *       この手持ちを読むので)。作れるレシピの組が変わらないまま数だけが動いたときは、{@link #AMOUNT_REFRESH_MS} に 1 回
 *       まで渡し直す(進み具合の古さと、欄の並べ直しの回数の釣り合い)。</li>
 * </ul>
 *
 * <p>自動クラフトできる品は材料として数えない(在庫が 1 以上の品だけ。AE2 の設定と同じ線)。
 *
 * <p>⚠ 別の糸では画面を読まない。手持ちの実体は画面の糸で作り({@code EmiPlayerInventory} の constructor は画面の
 * カーソルの品を足すので、その中身は捨てて空の表にする)、別の糸は自分で作った品の写しだけを表へ足す。手持ちの欄の
 * 品(handler の答え。カーソルの品も入っている)は、画面の糸で写してから渡す(EMI の表は品の実体に数を足し込むので、
 * 写さないと元の手持ちの数まで書き換わる)。画面の handler は画面の糸で引き、別の糸では {@code supportsRecipe}
 * (レシピだけで決まり、画面を引数に取らない)だけを前段の絞りとして問う。そろった答えは、画面の糸で EMI と同じ判定
 * ({@code EmiPlayerInventory#getPredicate}。handler の {@code canCraft} を含む)で絞り直す({@link #byScreenLine})。
 */
public final class NetworkCraftables {
    /** 端末の写しを読む間隔の下限。 */
    static final long CHECK_INTERVAL_MS = 1000;
    /** 作れるレシピの組が変わらないまま数だけが動いたときに、EMI へ渡し直す間隔の下限。 */
    static final long AMOUNT_REFRESH_MS = 10_000;
    /** 比べるときの数の頭打ち(個)。理由は {@link NetworkLists#CAP}。 */
    static final long CAP = NetworkLists.CAP;

    /** 端末の写しのときの判定の線(AE2 のクラフト端末の handler と同じ)。 */
    private static final Predicate<EmiRecipe> TERMINAL_LINE =
            recipe -> VanillaEmiRecipeCategories.CRAFTING.equals(recipe.getCategory());

    /**
     * ネットワークの在庫を足した手持ち。「作れるもの」は作っておいたものを返し、比べるのは実体で
     * (同じ実体を返している間、EMI は作り直さない)。
     */
    static final class NetworkInventory extends EmiPlayerInventory {
        private List<EmiIngredient> craftables = List.of();

        /** 画面の糸で作る。constructor が足すカーソルの品は捨て、空の表にする(中身は別の糸が {@link #add} で足す)。 */
        NetworkInventory() {
            super(List.of());
            inventory = new HashMap<>();
        }

        /** EMI の {@code addStack} と同じ足し方(同じ品は数を足す)。品は呼び手が写したものを渡す。 */
        void add(EmiStack stack) {
            if (!stack.isEmpty()) {
                inventory.merge(stack, stack, (a, b) -> a.setAmount(a.getAmount() + b.getAmount()));
            }
        }

        @Override
        public List<EmiIngredient> getCraftables() {
            return craftables;
        }

        @Override
        public boolean isEqual(EmiPlayerInventory other) {
            return other == this;
        }
    }

    /** 別の糸の答え。{@code error} が在れば、画面の糸で投げ直して機能を FAILED にする。 */
    private record Result(int generation, EmiRecipeManager manager, NetworkInventory inventory, List<EmiRecipe> recipes,
            Throwable error) {
    }

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "gomacraft_utility emi_ae_craftables");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    // ここから下は画面の糸だけが触る(READY だけは別の糸が書く)
    /** 今の数え方の元: 開いている端末(写しから)か、画面の handler の組(網の一覧から)。 */
    private static Object source;
    /** 端末の写し(端末から数えるとき)。 */
    private static Object repo;
    /** 最後に読んだ網の一覧の実体(網の一覧から数えるとき。変わらない間は読み直さない)。 */
    private static Object lastRemote;
    private static EmiPlayerInventory lastBase;
    private static Map<?, Long> lastCapped;
    private static Map<?, Long> lastAmounts;
    private static long checkedAt = Long.MIN_VALUE / 2;
    private static NetworkInventory current;
    private static long publishedAt = Long.MIN_VALUE / 2;
    /** {@link #current} を作ったときの EMI のレシピの一覧(EMI が読み直したら current を捨てる)。 */
    private static EmiRecipeManager currentManager;
    private static Set<EmiRecipe> currentRecipes = Set.of();
    private static int generation;
    private static boolean computing;
    private static final AtomicReference<Result> READY = new AtomicReference<>();
    /**
     * 別の糸が仕事を持っているか(積んでから終わるまで)。⚠ {@link #computing} は {@link #reset} で戻るので、それだけを
     * 見ると、捨てた答えの計算が走っている間に次を積み、列が伸びる。列には 1 本までしか積まない。
     */
    private static final AtomicBoolean WORKER_BUSY = new AtomicBoolean();

    private NetworkCraftables() {
    }

    public static void init() {
        Settings.client().register(CraftablesSettings.WIRELESS);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiAeFeatures.CRAFTABLES, () -> {
                    reset();
                    RemoteLists.clear();
                }));
        // 止めた・動かし直した: 作っておいたものを捨て、EMI に作り直させる(止めたなら元の手持ちで)
        Features.registry().onActiveChange(EmiAeFeatures.CRAFTABLES, active -> {
            reset();
            RemoteLists.clear();
            EmiScreenManager.lastPlayerInventory = null;
        });
    }

    private static void reset() {
        generation++;
        source = null;
        repo = null;
        lastRemote = null;
        lastBase = null;
        lastCapped = null;
        lastAmounts = null;
        current = null;
        currentManager = null;
        currentRecipes = Set.of();
        computing = false;
        READY.set(null);
    }

    /** 数えていたなら捨てる(EMI は元の手持ちとの違いを見て、1 回作り直す)。 */
    private static EmiPlayerInventory fallBack(EmiPlayerInventory base) {
        if (source != null) {
            reset();
        }
        return base;
    }

    /**
     * {@code updateCraftables} の中の {@code EmiPlayerInventory.of} の答え({@code base})を差し替える(mixin)。
     * 数える網が無ければ、{@code base} のまま。
     */
    public static EmiPlayerInventory inventory(EmiPlayerInventory base) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return fallBack(base);
        }
        if (mc.player.containerMenu instanceof CraftingTermMenu term) {
            if (AEConfig.instance().isExposeNetworkInventoryToEmi()) {
                // AE2 自身がネットワークを足している(二重に数えない)
                return fallBack(base);
            }
            return fromTerminal(base, term);
        }
        return fromNetworkLists(base);
    }

    /** AE2 のクラフト端末を開いている: その写しから数える(#72)。 */
    private static EmiPlayerInventory fromTerminal(EmiPlayerInventory base, CraftingTermMenu term) {
        IClientRepo clientRepo = term.getClientRepo();
        if (base == null || clientRepo == null || !EmiReloadManager.isLoaded()) {
            return current != null && term == source ? current : base;
        }
        if (term != source || clientRepo != repo
                || (current != null && currentManager != EmiApi.getRecipeManager())) {
            // 別の端末・別の写し・数え方の元が替わった・EMI が読み直した: 作っておいたものを捨てる
            reset();
            source = term;
            repo = clientRepo;
        }
        long now = Util.getMillis();
        publishReady(now);
        boolean baseChanged = lastBase == null || !base.isEqual(lastBase);
        if (!computing && !WORKER_BUSY.get() && (baseChanged || now - checkedAt >= CHECK_INTERVAL_MS)) {
            checkedAt = now;
            Map<AEKey, Long> amounts = amounts(clientRepo);
            if (amounts != null) {
                consider(base, baseChanged, now, amounts,
                        (key, amount) -> EmiStackHelper.toEmiStack(new GenericStack(key, amount)), TERMINAL_LINE);
            }
        }
        return current != null ? current : base;
    }

    /** 端末を開いていない: 今つながるワイヤレスの端末の網の一覧から数える(#93)。 */
    private static EmiPlayerInventory fromNetworkLists(EmiPlayerInventory base) {
        if (!Settings.client().get(CraftablesSettings.WIRELESS)) {
            return fallBack(base);
        }
        AbstractContainerScreen<?> screen = EmiApi.getHandledScreen();
        if (screen == null) {
            return fallBack(base);
        }
        List<EmiRecipeHandler<?>> handlers = List.copyOf(EmiRecipeFiller.getAllHandlers(screen));
        if (handlers.isEmpty()) {
            // この画面では EMI も「作れるもの」を出さない(サーバへも問わない)
            return fallBack(base);
        }
        if (exposesNetwork(handlers.get(0))) {
            // EMI の手持ちを作る handler が、もう網の中身を足している(二重に数えない)
            return fallBack(base);
        }
        long now = Util.getMillis();
        // EMI の画面が開いている間だけここを通るので、問うのもその間だけ
        Map<NetworkListChannel.ItemKey, Long> amounts = RemoteLists.counted(now);
        if (amounts == null) {
            return fallBack(base);
        }
        // ⚠ handler の実体では比べない。EMI は handler の登録の無い画面(作る欄だけを持つ画面)で、引くたびに新しい
        // handler を作る(EMI 1.1.24 の CoercedRecipeHandler。equals を持たない)ので、実体で比べると毎回作り直しになる
        RemoteSource remote = new RemoteSource(screen.getMenu(), handlerClasses(handlers));
        if (base == null || !EmiReloadManager.isLoaded()) {
            return current != null && remote.equals(source) ? current : base;
        }
        if (!remote.equals(source) || (current != null && currentManager != EmiApi.getRecipeManager())) {
            // 判定の線が替わった(別の画面へ移った)・数え方の元が替わった・EMI が読み直した
            reset();
            source = remote;
        }
        publishReady(now);
        boolean baseChanged = lastBase == null || !base.isEqual(lastBase);
        // 作れるレシピの組が同じで渡し直しを見送った後(lastAmounts が null)は、間隔が来たら数だけを渡し直す
        boolean amountsDue = lastAmounts == null && now - publishedAt >= AMOUNT_REFRESH_MS;
        if (!computing && !WORKER_BUSY.get() && (baseChanged || amounts != lastRemote || amountsDue)) {
            lastRemote = amounts;
            consider(base, baseChanged, now, amounts,
                    (key, amount) -> EmiStack.of(key.item(), key.components(), amount),
                    recipe -> supported(handlers, recipe));
        }
        return current != null ? current : base;
    }

    /** 網の一覧から数えるときの数え方の元: 画面のメニューと、その handler の種類。 */
    private record RemoteSource(Object menu, List<Class<?>> handlerClasses) {
        @Override
        public boolean equals(Object o) {
            return o instanceof RemoteSource other && other.menu == menu && other.handlerClasses.equals(handlerClasses);
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(menu) * 31 + handlerClasses.hashCode();
        }
    }

    private static List<Class<?>> handlerClasses(List<EmiRecipeHandler<?>> handlers) {
        List<Class<?>> out = new ArrayList<>(handlers.size());
        for (EmiRecipeHandler<?> h : handlers) {
            out.add(h.getClass());
        }
        return out;
    }

    /**
     * EMI の手持ちを作る handler(EMI は画面の最初の handler の {@code getInventory} で手持ちを作る)が、もう網の中身を
     * 足しているか。
     *
     * <ul>
     *   <li>AE2: {@code appeng.integration.modules.emi.AbstractRecipeHandler}(クラフト端末・パターンの端末)は、AE2 の設定
     *       {@code exposeNetworkInventoryToEmi} が入のとき、網の中身を手持ちに足す(AE2 19.2.18 の jar で確かめた)。</li>
     *   <li>Refined Storage: EMI の連携の Mod の {@code CraftingGridEmiRecipeHandler}(作業台の格子)は、設定に依らず
     *       格子の網の中身を手持ちに足す(refinedstorage-emi-integration v1.0.0 の source で確かめた。パターンの格子の
     *       handler は足さない)。</li>
     * </ul>
     *
     * <p>どちらも包みの外から見えないクラスなので、名前で見る(当てる先の Mod を組み立てに入れずに済む)。
     */
    static boolean exposesNetwork(EmiRecipeHandler<?> handler) {
        for (Class<?> c = handler.getClass(); c != null; c = c.getSuperclass()) {
            String name = c.getName();
            if (name.equals("appeng.integration.modules.emi.AbstractRecipeHandler")) {
                return AEConfig.instance().isExposeNetworkInventoryToEmi();
            }
            if (name.equals("com.refinedmods.refinedstorage.emi.common.CraftingGridEmiRecipeHandler")) {
                return true;
            }
        }
        return false;
    }

    /**
     * その画面の handler のどれかが扱うレシピか(別の糸で問う。前段の絞り。EMI と同じ判定への絞り直しは
     * {@link #byScreenLine})。⚠ 他の Mod の handler が投げたら、扱わないと数える
     * (投げ直すと機能ごと FAILED になり、端末を開いている間の分まで止まる)。
     */
    private static boolean supported(List<EmiRecipeHandler<?>> handlers, EmiRecipe recipe) {
        for (EmiRecipeHandler<?> handler : handlers) {
            try {
                if (handler.supportsRecipe(recipe)) {
                    return true;
                }
            } catch (RuntimeException e) {
                // 次の handler へ
            }
        }
        return false;
    }

    /** 頭打ちにした数で前と比べ、変わっていれば作り直しを頼む。 */
    private static <K> void consider(EmiPlayerInventory base, boolean baseChanged, long now, Map<K, Long> amounts,
            BiFunction<K, Long, EmiStack> toStack, Predicate<EmiRecipe> line) {
        Map<K, Long> capped = capped(amounts);
        boolean amountsDue = now - publishedAt >= AMOUNT_REFRESH_MS && !amounts.equals(lastAmounts);
        if (baseChanged || !capped.equals(lastCapped) || amountsDue) {
            lastBase = base;
            lastCapped = capped;
            lastAmounts = amounts;
            submit(baseCopies(base), amounts, toStack, line);
        }
    }

    /** 手持ちの欄の品(カーソルの品を含む)の写し。EMI の表は品の実体に数を足し込むので、元の実体を渡さない。 */
    private static List<EmiStack> baseCopies(EmiPlayerInventory base) {
        List<EmiStack> copies = new ArrayList<>(base.inventory.size());
        for (EmiStack stack : base.inventory.values()) {
            copies.add(stack.copy());
        }
        return copies;
    }

    /** 端末の写しの、在庫が 1 以上のアイテム → 在庫の数。写しの更新とぶつかったら null(次の回に回す)。 */
    private static Map<AEKey, Long> amounts(IClientRepo clientRepo) {
        Map<AEKey, Long> amounts = new HashMap<>();
        try {
            for (GridInventoryEntry entry : clientRepo.getAllEntries()) {
                AEKey key = entry.getWhat();
                long stored = entry.getStoredAmount();
                if (!(key instanceof AEItemKey) || stored <= 0) {
                    continue;
                }
                amounts.merge(key, stored, Long::sum);
            }
        } catch (ConcurrentModificationException e) {
            return null;
        }
        return amounts;
    }

    private static <K> Map<K, Long> capped(Map<K, Long> amounts) {
        Map<K, Long> capped = new HashMap<>(amounts.size() * 2);
        for (Map.Entry<K, Long> e : amounts.entrySet()) {
            capped.put(e.getKey(), Math.min(CAP, e.getValue()));
        }
        return capped;
    }

    private static <K> void submit(List<EmiStack> baseStacks, Map<K, Long> amounts,
            BiFunction<K, Long, EmiStack> toStack, Predicate<EmiRecipe> line) {
        int gen = generation;
        EmiRecipeManager manager = EmiApi.getRecipeManager();
        // 実体は画面の糸で作る(constructor が画面を読む)。別の糸は空の表に足すだけ
        NetworkInventory inventory = new NetworkInventory();
        computing = true;
        WORKER_BUSY.set(true);
        WORKER.execute(() -> {
            try {
                for (EmiStack stack : baseStacks) {
                    inventory.add(stack);
                }
                for (Map.Entry<K, Long> e : amounts.entrySet()) {
                    EmiStack stack = toStack.apply(e.getKey(), e.getValue());
                    if (stack != null) {
                        inventory.add(stack);
                    }
                }
                READY.set(new Result(gen, manager, inventory, craftableRecipes(manager, inventory, line), null));
            } catch (Throwable t) {
                READY.set(new Result(gen, manager, null, null, t));
            } finally {
                WORKER_BUSY.set(false);
            }
        });
    }

    /** EMI の {@code EmiPlayerInventory#getCraftables} と同じ集め方で、判定の線({@code line})で絞る。 */
    private static List<EmiRecipe> craftableRecipes(EmiRecipeManager manager, NetworkInventory inventory,
            Predicate<EmiRecipe> line) {
        Set<EmiRecipe> candidates = new HashSet<>();
        for (EmiStack stack : inventory.inventory.keySet()) {
            candidates.addAll(manager.getRecipesByInput(stack));
        }
        List<EmiRecipe> recipes = new ArrayList<>();
        for (EmiRecipe recipe : candidates) {
            if (!recipe.hideCraftable() && line.test(recipe)
                    && !recipe.getOutputs().isEmpty() && inventory.canCraft(recipe)) {
                recipes.add(recipe);
            }
        }
        return recipes;
    }

    /**
     * 網の一覧から数えるとき: 別の糸が前段で絞った答えを、画面の糸で EMI と同じ判定で絞り直す。EMI 1.1.24 の
     * {@code EmiPlayerInventory#getPredicate} は、画面の handler のうち最初に {@code supportsRecipe} が真になった handler の
     * {@code canCraft}(作れるものの判定の文脈)を答えにする。handler によっては {@code supportsRecipe} が広く、
     * {@code canCraft} で絞る(例: AE2 のパターンの端末の handler は、どのレシピも扱うが、作れるものの判定では偽)ので、
     * 前段だけでは EMI と違う線になる。{@code canCraft} は画面を読むことがあるので、画面の糸で問う。
     */
    private static List<EmiRecipe> byScreenLine(Result r) {
        Predicate<EmiRecipe> predicate = r.inventory().getPredicate();
        if (predicate == null) {
            return List.of();
        }
        List<EmiRecipe> out = new ArrayList<>(r.recipes().size());
        for (EmiRecipe recipe : r.recipes()) {
            try {
                if (predicate.test(recipe)) {
                    out.add(recipe);
                }
            } catch (RuntimeException e) {
                // 他の Mod の handler が投げた: そのレシピは出さない(機能ごと止めない)
            }
        }
        return out;
    }

    /** 別の糸の答えがそろっていれば、EMI に渡す形にして、次から返す手持ちにする。 */
    private static void publishReady(long now) {
        Result r = READY.getAndSet(null);
        if (r == null) {
            return;
        }
        if (r.generation() != generation) {
            return;
        }
        computing = false;
        if (r.error() != null) {
            throw new IllegalStateException("craftables computation failed", r.error());
        }
        if (r.manager() != EmiApi.getRecipeManager()) {
            // 途中で EMI が読み直した: 古いレシピの答えは捨て、次の回に作り直す
            lastBase = null;
            return;
        }
        List<EmiRecipe> found = source instanceof RemoteSource ? byScreenLine(r) : r.recipes();
        Set<EmiRecipe> recipes = new HashSet<>(found);
        if (current != null && recipes.equals(currentRecipes) && now - publishedAt < AMOUNT_REFRESH_MS) {
            // 作れるレシピの組が同じで、前に渡してから間もない: 今の手持ちのまま(EMI に作り直させない)。
            // 数の変化は、次の渡し直しの間隔が来たときに拾う
            lastAmounts = null;
            return;
        }
        // 並べ方は EMI の getCraftables と同じ(一覧の並び → 1 回で作れる数)
        List<EmiFavorite.Craftable> sorted = new ArrayList<>(found.size());
        for (EmiRecipe recipe : found) {
            sorted.add(new EmiFavorite.Craftable(recipe));
        }
        sorted.sort(Comparator.<EmiFavorite.Craftable>comparingInt(c -> EmiStackList.getIndex(c.getStack()))
                .thenComparingLong(EmiFavorite::getAmount));
        r.inventory().craftables = new ArrayList<>(sorted);
        current = r.inventory();
        currentManager = r.manager();
        currentRecipes = recipes;
        publishedAt = now;
    }
}
