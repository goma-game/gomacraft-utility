package gomacraft.utility.features.transparent_block_entities;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import gomacraft.utility.features.transparent_block_entities.client.MissedRenders;
import java.util.List;

/**
 * Sodium が在ると見えない、Draconic Evolution のリアクターのコアなどを描く(#254)。
 *
 * <p>なぜ: Brandon's Core は、半透明の部分を持つブロック({@code BlockEntityRendererTransparent})を粒子の後の段で
 * 描く。そのとき Minecraft の「見えている区画」と「いつも描くブロック」の一覧をたどるが、Sodium は自分の一覧を使うので、
 * どちらも空のまま。1 つも描かれない(上流の Issue と直しの案は #254 に書いた)。
 *
 * <p>形: Minecraft と Sodium のどちらもブロックの描画で通る振り分けの所で、この描き方を持つものを控えておく。
 * Brandon's Core の段が終わったところで、その回にまだ描かれていないものだけを描く。描いたかどうかは
 * Brandon's Core 自身の描く口で数えるので、上流が直ればここでは何も描かず、二重にならない。
 *
 * <p>⚠ 影のパックを使っている間は、描いても見えない。Iris は、パックの使用中に知らないシェーダーの色の書き込みを止める
 * (既定。コアは専用のシェーダーを使う)。ほかの Mod の描画まで変わるので、ここではその決まりに触らない。
 *
 * <p>⚠ 版の限り: 中身は Brandon's Core 3.2.1.309 を読んで決めた。版の範囲を 3.2 の系列に絞る。当て先が変わっていれば、
 * この機能だけが FAILED になる。Brandon's Core のコードも、上流の直しの案のコードも写していない。
 *
 * <p>クライアントだけの機能。
 */
public final class TransparentBlockEntities implements Feature {
    public static final String ID = "transparent_block_entities";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("brandonscore", "[3.2,3.3)"), Requirement.of("sodium"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    @Override
    public void init(FeatureContext context) {
        MissedRenders.init();
    }
}
