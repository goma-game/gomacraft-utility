package gomacraft.utility.features.dh_server_switch;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Distant Horizons のクライアントが覚えている、サーバの名札(level key)の始末(#214)。
 *
 * <p>なぜ要るか: プロキシの裏のサーバの間を移ると、DH(3.3.2 で確かめた。3.5.0 も同じコード)は前のサーバの遠景の置き場を
 * 使い続けることがある。DH が前のサーバの名札を消すのは、新しい世界の {@code handleLogin} の終わり。その前に DH の別のスレッドの
 * タイマー(0.1 秒ごと)が新しい世界を問い合わせると、前の名札のついた包み({@code ClientLevelWrapper})が弱い参照の表に残り、
 * 名札を消した後も使われる。Mod が多く {@code handleLogin} が長いほど起きやすい。
 * 移り先の遠景に前のサーバの地形が出て、移り先の地形が前のサーバの置き場に書かれる。
 *
 * <p>直し方: 新しい世界が見える前に、DH の名札の係に消させる(DH が後で行うことを早めるだけ)。⚠ DH の切断の処理を丸ごと
 * 呼ぶ形でも直るが、スレッドの作り直しなどが走り、サーバを移るのが 1〜2 秒遅くなった。
 *
 * <p>DH の公開の API には口が無いので、内部の名前で呼ぶ。⚠ 名前が無ければ {@link #find} が例外を投げ、起動時の 1 行で
 * この機能だけが FAILED になる(DH の版が上がって名前が変わったことに、そこで気付く)。
 */
public final class DhLevelKeys {
    private static final String CORE = "com.seibel.distanthorizons.core.";

    private final Field injector;
    private final Method get;
    private final Class<?> keyManager;
    private final Method disable;

    private DhLevelKeys(Field injector, Method get, Class<?> keyManager, Method disable) {
        this.injector = injector;
        this.get = get;
        this.keyManager = keyManager;
        this.disable = disable;
    }

    /** ⚠ クラスは初期化しない(DH が自分の部品をそろえる前に初期化すると、DH が壊れうる)。 */
    public static DhLevelKeys find() throws ReflectiveOperationException {
        ClassLoader loader = DhLevelKeys.class.getClassLoader();
        Class<?> injector = Class.forName(CORE + "dependencyInjection.SingletonInjector", false, loader);
        Class<?> keyManager = Class.forName(CORE + "level.IKeyedClientLevelManager", false, loader);
        return new DhLevelKeys(injector.getField("INSTANCE"), injector.getMethod("get", Class.class), keyManager,
                keyManager.getMethod("disable"));
    }

    /** 前のサーバの名札を忘れる。次のサーバが名札を渡せば、DH はそれを使う。 */
    public void forget() {
        try {
            disable.invoke(get.invoke(injector.get(null), keyManager));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Distant Horizons: " + keyManager.getName(), e);
        }
    }
}
