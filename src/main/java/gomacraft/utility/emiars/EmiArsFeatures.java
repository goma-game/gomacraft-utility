package gomacraft.utility.emiars;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * EMI と Ars Nouveau の保管の書見台の機能(#97)。AE2 の側({@code emiae.EmiAeFeatures})・Refined Storage の側
 * ({@code emirs.EmiRsFeatures})と同じ形で、AE2 と Refined Storage のクラスには依らない(どちらも無いパックでも動く)。
 *
 * <p>⚠ ほかの側と同じく、書見台の中身を EMI の「手持ち」へ流さない。在庫の数は、描画のときに開いている書見台の写しから
 * 読むだけにする。
 */
public final class EmiArsFeatures {
    /** EMI の一覧に、Ars Nouveau の保管の書見台が見せている在庫数を出す(書見台を開いている間だけ)。 */
    public static final String STOCK = "emi_ars_stock";

    /** 当てる先の版。Ars Nouveau は 5.13.5 からの 5.13 の系列(既存の Ars の機能と同じ範囲。画面の側の写しの field を読むので、系列が変われば切る)、EMI は 1.1 の系列。 */
    static final List<Requirement> ARS_AND_EMI =
            List.of(Requirement.of("ars_nouveau", "[5.13.5,5.14)"), Requirement.of("emi", "[1.1,1.2)"));

    private EmiArsFeatures() {
    }

    public static List<Feature> all() {
        return List.of(new Feature() {
            @Override
            public void init(FeatureContext context) {
                // ⚠ 画面のクラスはここで初めて引く(定義のクラスはサーバでも読まれる)
                gomacraft.utility.emiars.client.ArsStockBadges.init();
            }

            @Override
            public String id() {
                return STOCK;
            }

            @Override
            public List<Requirement> requirements() {
                return ARS_AND_EMI;
            }

            @Override
            public boolean clientOnly() {
                return true;
            }
        });
    }
}
