package gomacraft.utility.features.merrymaking_shape_cache;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.feature.Requirement;
import java.util.List;

/**
 * Mama's Merrymaking のブロックの形(当たり判定)の計算を、Mod の組み立ての間だけ使い回して軽くする(#84)。
 *
 * <p>なぜ: Merrymaking 1.21.1-17 の {@code MenorahBlock}・{@code MkekaWithKinaraBlock}・{@code KinaraBlock}・
 * {@code MantelBlock} など(木の種類・色違いの登録を含む)は、作るときに形の表をいくつも持つ。表ごとに部品の箱を 4 方向へ回した並びを 1 回だけ作り、
 * その後、ブロックの全部の状態について、向き({@code DIRECTION})で選んだ部品を {@code MMHShapes.combineShapes}
 * で合わせ直す(部品の数だけ {@code Shapes.joinUnoptimized}、最後に {@code optimize})。状態から読むのは向きだけで、
 * 同じ向きなら渡す部品は同じ instance なので、表 1 つの答えは 4 通りしかないのに、状態の数だけ合わせ直している
 * (どれも jar を javap で読んで確かめた)。Java Flight Recorder の記録では、起動の Mod の組み立ての中の形の計算
 * 10.96 秒のうち 6.5 秒がここだった。
 *
 * <p>形: {@code combineShapes} の答えを、渡された部品の並び(同じ instance が同じ順)ごとに覚え({@link JoinMemo})、
 * 同じ並びが来たら覚えた答えを返す。{@code VoxelShape} は作った後に中身を変えない(バニラも 1 つの形を多くの状態で
 * 共有する)ので、同じ instance を返してよい。答えを作るのはいつも Merrymaking の処理で、この Mod は形の計算を
 * 写さない(呼ぶだけ)。
 *
 * <p>覚えるのは Mod の組み立ての間だけ。組み立てが済んだら({@code FMLLoadCompleteEvent})表を捨て、以後は元の処理
 * だけを呼ぶ。電飾のブロック({@code Connecting*})は遊んでいる間にも状態ごとに新しい部品で形を作るので、覚え
 * 続けると表が育つだけで当たらない。
 *
 * <p>⚠ 前提: {@code combineShapes} の答えが、渡された部品だけで決まること(1.21.1-17 は空の形から順に OR で
 * 合わせて {@code optimize} するだけ)。版の範囲は読んで確かめた版だけに絞る(パックが上げたら、
 * この前提と、形の表の作り(向きだけで決まること)を読み直してから広げる)。1.21.1-20 は、{@code MMHShapes} と
 * 形の表を持つブロックのクラスが 1.21.1-17 と同じ中身であることを確かめて足した(18・19 は読んでいない)。
 *
 * <p>ブロックの登録はサーバとクライアントの両方で走るので、両方で効かせる。
 */
public final class MerrymakingShapeCache implements Feature {
    public static final String ID = "merrymaking_shape_cache";

    @Override
    public String id() {
        return ID;
    }

    /**
     * Merrymaking の版は {@code <Minecraft の版>-<番号>}。読んで確かめた版だけで効かせる(パックが上げたら、前提を
     * 確かめ直して範囲を広げるまで止まる)。
     */
    @Override
    public List<Requirement> requirements() {
        return List.of(Requirement.of("merrymaking", "[1.21.1-17,1.21.1-18),[1.21.1-20,1.21.1-21)"));
    }

    /**
     * 組み立てが済んだら表を捨てる。⚠ 機能の定義のクラスは mixin の当否を決める早い時点で読まれるので、
     * ゲームの型({@code VoxelShape}・event)は {@link ShapeMemo} の側にだけ置く。
     */
    @Override
    public void init(FeatureContext context) {
        ShapeMemo.closeOnLoadComplete(context.modBus());
    }
}
