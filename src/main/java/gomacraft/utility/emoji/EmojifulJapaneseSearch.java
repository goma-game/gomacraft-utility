package gomacraft.utility.emoji;

import gomacraft.utility.emoji.client.EmojifulSearch;
import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Emojiful の絵文字の一覧の検索で、ふつうの絵文字を日本語でも探せるようにする(#216)。チャットと、スクリーンショットの
 * 確認画面の両方に効く(どちらも Emojiful の同じ部品)。中身は {@code client/EmojifulSearch}。
 *
 * <p>クライアントだけの機能。遊ぶ人には見せない(英語の検索は変わらず、見つかる物が増えるだけ)。設定のファイルでは切れる。
 */
public final class EmojifulJapaneseSearch implements Feature {
    public static final String ID = "emojiful_japanese_search";

    @Override
    public String id() {
        return ID;
    }

    /** 版は問わない: Emojiful の形が変わっていれば、mixin が当たらず、この機能だけが FAILED になる(元の検索のまま)。 */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("emojiful"));
    }

    @Override
    public boolean clientOnly() {
        return true;
    }

    @Override
    public boolean shownInClientSettings() {
        return false;
    }

    @Override
    public void init(FeatureContext context) {
        if (context.dist().isClient()) {
            EmojifulSearch.init();
        }
    }
}
