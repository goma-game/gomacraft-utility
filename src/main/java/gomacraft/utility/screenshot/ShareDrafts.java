package gomacraft.utility.screenshot;

import gomacraft.utility.screenshot.ScreenshotRules.Target;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 確かめの画面の書きかけ(札 → コメントと投稿先)。画面は投稿の結果より先に閉じるので、断られた 1 枚を開き直したときに
 * 続きから直せるように、投稿が通るまで持つ。クライアントの主スレッドだけが触る。
 */
public final class ShareDrafts {
    /** @param target 選んでいた投稿先(どちらも外していたら null) */
    private record Draft(Target target, String comment) {
    }

    private final Map<String, Draft> drafts;

    /** @param max 持つ数の上限(古いものから忘れる) */
    public ShareDrafts(int max) {
        drafts = new LinkedHashMap<>() {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Draft> eldest) {
                return size() > max;
            }
        };
    }

    /** 画面を閉じた。 */
    public void keep(String token, Target target, String comment) {
        drafts.put(token, new Draft(target, comment));
    }

    /** 投稿が通った。 */
    public void posted(String token) {
        drafts.remove(token);
    }

    /** 書きかけのコメント(無ければ空)。 */
    public String comment(String token) {
        Draft draft = drafts.get(token);
        return draft == null ? "" : draft.comment();
    }

    /** 選んでいた投稿先(無ければ {@code usual})。 */
    public Target target(String token, Target usual) {
        Draft draft = drafts.get(token);
        return draft == null || draft.target() == null ? usual : draft.target();
    }

    /** 見せずに {@code usual} へ投稿すると、書きかけと違うものになるか(どちらの投稿先も外していたときを含む)。 */
    public boolean differs(String token, Target usual) {
        Draft draft = drafts.get(token);
        return draft != null && (!draft.comment().isEmpty() || draft.target() != usual);
    }
}
