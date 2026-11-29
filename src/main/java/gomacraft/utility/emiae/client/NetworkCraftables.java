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
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.registry.EmiStackList;
import dev.emi.emi.runtime.EmiFavorite;
import dev.emi.emi.runtime.EmiReloadManager;
import dev.emi.emi.screen.EmiScreenManager;
import gomacraft.utility.Features;
import gomacraft.utility.emiae.EmiAeFeatures;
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
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * AE2 のクラフト端末を開いている間、EMI の「作れるもの」の判定に、ネットワークの在庫を数える(#72)。
 *
 * <p>EMI は {@code EmiScreenManager#updateCraftables} で、50〜400 ms ごとに手持ち({@code EmiPlayerInventory.of})を
 * 作り直して前と比べ、違えば「作れるもの」を作り直す(手持ちの全部の品の {@code getRecipesByInput} の和集合を、
 * handler の判定で絞る)。ネットワークの中身をそのまま手持ちに入れると、在庫の数が 1 つ動くたびに作り直しが走る
 * (AE2 の設定 {@code exposeNetworkInventoryToEmi} がこの形)。ここでは、次の形で回数と重さを抑える。
 *
 * <ul>
 *   <li>端末の写しを読むのは {@link #CHECK_INTERVAL_MS} に 1 回まで(手持ちの欄が変わったときは待たない)。
 *       その間は同じ手持ちの実体を返し、{@link NetworkInventory#isEqual} が実体で比べるので、EMI は作り直さない。</li>
 *   <li>作り直すかは、数を作業台の 1 回分({@link #CAP} 個)で頭打ちにして比べて決める。品が現れた・消えた・頭打ちの
 *       線をまたいだときだけ作り直す。数えるのはアイテムだけ(作業台のレシピの材料)。</li>
 *   <li>和集合と判定は別の糸で回し、そろってから画面の糸で EMI に渡す(それまでは前の答えのまま)。作れるレシピの
 *       組が前と同じなら、すぐには渡し直さない(欄の並べ直しを起こさない)。</li>
 *   <li>EMI に渡す手持ちの数は、頭打ちにしない本当の在庫の数(レシピツリーや一括のお気に入りの進み具合も、この手持ちを
 *       読むので)。作れるレシピの組が変わらないまま数だけが動いたときは、{@link #AMOUNT_REFRESH_MS} に 1 回まで
 *       渡し直す(進み具合の古さと、欄の並べ直しの回数の釣り合い)。</li>
 * </ul>
 *
 * <p>判定は、AE2 のクラフト端末の handler と同じ線: 作業台のレシピ(category が CRAFTING —— AE2 の
 * {@code EmiUseCraftingRecipeHandler#supportsRecipe})を、手持ちの数で引く(作れるものの判定での
 * {@code canCraft} は EMI の既定のまま、手持ちを引くだけ)。自動クラフトできる品は材料として数えない
 * (在庫が 1 以上の品だけ。AE2 の設定と同じ線)。
 *
 * <p>⚠ 別の糸では画面を読まない。手持ちの実体は画面の糸で作り({@code EmiPlayerInventory} の constructor は画面の
 * カーソルの品を足すので、その中身は捨てて空の表にする)、別の糸は自分で作った品の写しだけを表へ足す。手持ちの欄の
 * 品(handler の答え。カーソルの品も入っている)は、画面の糸で写してから渡す(EMI の表は品の実体に数を足し込むので、
 * 写さないと元の手持ちの数まで書き換わる)。
 */
public final class NetworkCraftables {
    /** 端末の写しを読む間隔の下限。 */
    static final long CHECK_INTERVAL_MS = 1000;
    /** 作れるレシピの組が変わらないまま数だけが動いたときに、EMI へ渡し直す間隔の下限。 */
    static final long AMOUNT_REFRESH_MS = 10_000;
    /**
     * 比べるときの数の頭打ち(個)。作業台のレシピの 1 回分に足りる量: EMI の作業台のレシピは欄ごとに材料 1 個で、
     * 欄は 9 つまで(作れるものの判定は 1 回分を引く —— {@code EmiPlayerInventory#canCraft(EmiRecipe)})。
     */
    static final long CAP = 9;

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
    private static AbstractContainerMenu menu;
    private static Object repo;
    private static EmiPlayerInventory lastBase;
    private static Map<AEKey, Long> lastCapped;
    private static Map<AEKey, Long> lastAmounts;
    private static long checkedAt;
    private static NetworkInventory current;
    private static long publishedAt;
    /** {@link #current} を作ったときの EMI のレシピの一覧(EMI が読み直したら current を捨てる)。 */
    private static EmiRecipeManager currentManager;
    private static Set<EmiRecipe> currentRecipes = Set.of();
    private static int generation;
    private static boolean computing;
    private static final AtomicReference<Result> READY = new AtomicReference<>();

    private NetworkCraftables() {
    }

    public static void init() {
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.guard(EmiAeFeatures.CRAFTABLES, NetworkCraftables::reset));
        // 止めた・動かし直した: 作っておいたものを捨て、EMI に作り直させる(止めたなら元の手持ちで)
        Features.registry().onActiveChange(EmiAeFeatures.CRAFTABLES, active -> {
            reset();
            EmiScreenManager.lastPlayerInventory = null;
        });
    }

    private static void reset() {
        generation++;
        menu = null;
        repo = null;
        lastBase = null;
        lastCapped = null;
        lastAmounts = null;
        current = null;
        currentManager = null;
        currentRecipes = Set.of();
        computing = false;
        READY.set(null);
    }

    /**
     * {@code updateCraftables} の中の {@code EmiPlayerInventory.of} の答え({@code base})を差し替える(mixin)。
     * クラフト端末を開いていなければ、{@code base} のまま。
     */
    public static EmiPlayerInventory inventory(EmiPlayerInventory base) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof CraftingTermMenu term)
                || AEConfig.instance().isExposeNetworkInventoryToEmi()) {
            // 端末の外・AE2 自身がネットワークを足している(二重に数えない)
            if (menu != null) {
                reset();
            }
            return base;
        }
        IClientRepo clientRepo = term.getClientRepo();
        if (base == null || clientRepo == null || !EmiReloadManager.isLoaded()) {
            return current != null && term == menu ? current : base;
        }
        if (term != menu || clientRepo != repo
                || (current != null && currentManager != EmiApi.getRecipeManager())) {
            // 別の端末・別の写し・EMI が読み直した: 作っておいたものを捨てる
            reset();
            menu = term;
            repo = clientRepo;
        }
        long now = System.currentTimeMillis();
        publishReady(now);
        boolean baseChanged = lastBase == null || !base.isEqual(lastBase);
        if (!computing && (baseChanged || now - checkedAt >= CHECK_INTERVAL_MS)) {
            checkedAt = now;
            Map<AEKey, Long> amounts = amounts(clientRepo);
            if (amounts != null) {
                Map<AEKey, Long> capped = capped(amounts);
                boolean amountsDue = now - publishedAt >= AMOUNT_REFRESH_MS && !amounts.equals(lastAmounts);
                if (baseChanged || !capped.equals(lastCapped) || amountsDue) {
                    lastBase = base;
                    lastCapped = capped;
                    lastAmounts = amounts;
                    submit(baseCopies(base), amounts);
                }
            }
        }
        return current != null ? current : base;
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

    private static Map<AEKey, Long> capped(Map<AEKey, Long> amounts) {
        Map<AEKey, Long> capped = new HashMap<>(amounts.size() * 2);
        for (Map.Entry<AEKey, Long> e : amounts.entrySet()) {
            capped.put(e.getKey(), Math.min(CAP, e.getValue()));
        }
        return capped;
    }

    private static void submit(List<EmiStack> baseStacks, Map<AEKey, Long> amounts) {
        int gen = generation;
        EmiRecipeManager manager = EmiApi.getRecipeManager();
        // 実体は画面の糸で作る(constructor が画面を読む)。別の糸は空の表に足すだけ
        NetworkInventory inventory = new NetworkInventory();
        computing = true;
        WORKER.execute(() -> {
            try {
                for (EmiStack stack : baseStacks) {
                    inventory.add(stack);
                }
                for (Map.Entry<AEKey, Long> e : amounts.entrySet()) {
                    EmiStack stack = EmiStackHelper.toEmiStack(new GenericStack(e.getKey(), e.getValue()));
                    if (stack != null) {
                        inventory.add(stack);
                    }
                }
                READY.set(new Result(gen, manager, inventory, craftableRecipes(manager, inventory), null));
            } catch (Throwable t) {
                READY.set(new Result(gen, manager, null, null, t));
            }
        });
    }

    /** EMI の {@code EmiPlayerInventory#getCraftables} と同じ集め方で、AE2 のクラフト端末の handler の線で絞る。 */
    private static List<EmiRecipe> craftableRecipes(EmiRecipeManager manager, NetworkInventory inventory) {
        Set<EmiRecipe> candidates = new HashSet<>();
        for (EmiStack stack : inventory.inventory.keySet()) {
            candidates.addAll(manager.getRecipesByInput(stack));
        }
        List<EmiRecipe> recipes = new ArrayList<>();
        for (EmiRecipe recipe : candidates) {
            if (!recipe.hideCraftable() && VanillaEmiRecipeCategories.CRAFTING.equals(recipe.getCategory())
                    && !recipe.getOutputs().isEmpty() && inventory.canCraft(recipe)) {
                recipes.add(recipe);
            }
        }
        return recipes;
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
        Set<EmiRecipe> recipes = new HashSet<>(r.recipes());
        if (current != null && recipes.equals(currentRecipes) && now - publishedAt < AMOUNT_REFRESH_MS) {
            // 作れるレシピの組が同じで、前に渡してから間もない: 今の手持ちのまま(EMI に作り直させない)。
            // 数の変化は、次の渡し直しの間隔が来たときに拾う
            lastAmounts = null;
            return;
        }
        // 並べ方は EMI の getCraftables と同じ(一覧の並び → 1 回で作れる数)
        List<EmiFavorite.Craftable> sorted = new ArrayList<>(r.recipes().size());
        for (EmiRecipe recipe : r.recipes()) {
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
