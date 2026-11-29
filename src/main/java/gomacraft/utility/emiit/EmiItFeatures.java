package gomacraft.utility.emiit;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;
import java.util.function.Consumer;
import net.neoforged.bus.api.IEventBus;

/**
 * EMI と Integrated Terminals の機能(#94)。AE2 の側({@code emiae.EmiAeFeatures})・Refined Storage の側
 * ({@code emirs.EmiRsFeatures})と同じ形で、AE2 と Refined Storage のクラスには依らない(どちらも無いパックでも動く)。
 *
 * <p>⚠ ほかの側と同じく、端末の中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに開いている端末の写しから
 * 読むだけにする。
 */
public final class EmiItFeatures {
    /** EMI の一覧に、Integrated Terminals の端末が見せているネットワークの在庫数と「クラフト可」の印を出す(端末を開いている間だけ)。 */
    public static final String STOCK = "emi_it_stock";

    /** 当てる先の版。Integrated Terminals は 1.11 の系列(内部のクラスを読むので、系列が変われば切る)、EMI は 1.1 の系列。 */
    static final List<Requirement> IT_AND_EMI =
            List.of(Requirement.of("integratedterminals", "[1.11,1.12)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiItFeatures() {
    }

    public static List<Feature> all() {
        // ⚠ init はラムダの中で呼ぶ(メソッド参照にすると、一覧を作る時点で画面のクラスを引く)
        return List.of(feature(STOCK, IT_AND_EMI, true, bus -> gomacraft.utility.emiit.client.ItStockBadges.init()));
    }

    private static Feature feature(String id, List<Requirement> requirements, boolean clientOnly,
            Consumer<IEventBus> init) {
        return new Feature() {
            @Override
            public void init(FeatureContext context) {
                init.accept(context.modBus());
            }

            @Override
            public String id() {
                return id;
            }

            @Override
            public List<Requirement> requirements() {
                return requirements;
            }

            @Override
            public boolean clientOnly() {
                return clientOnly;
            }
        };
    }
}
