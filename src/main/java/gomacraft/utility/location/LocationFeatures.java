package gomacraft.utility.location;

import gomacraft.utility.feature.Feature;
import gomacraft.utility.feature.FeatureContext;
import gomacraft.utility.location.client.LocationClient;
import gomacraft.utility.location.server.MapLinksServer;
import java.util.List;

/**
 * 座標の共有(#183)。JourneyMap の共有の文に、写しやすい座標の値と Web の地図のリンクを足す。今いる場所を共有する
 * キーも持つ。地図の場所は、つないだサーバが渡したものだけを使う。
 */
public final class LocationFeatures {
    /** クライアント: 送る発言に座標とリンクを足す・今いる場所のキー。 */
    public static final String SHARE = "location_share";
    /** サーバ: 地図の場所をクライアントへ渡す。⚠ 既定は切(地図の在るサーバだけが設定で入れる)。 */
    public static final String MAP_LINKS = "map_links";

    private LocationFeatures() {
    }

    public static List<Feature> all() {
        return List.of(new Share(), new Links());
    }

    private static final class Share implements Feature {
        @Override
        public String id() {
            return SHARE;
        }

        @Override
        public boolean clientOnly() {
            return true;
        }

        @Override
        public void init(FeatureContext context) {
            if (context.dist().isClient()) {
                MapLinksNet.register(context.modBus(), id());
                LocationClient.init(context.modBus());
            }
        }
    }

    private static final class Links implements Feature {
        @Override
        public String id() {
            return MAP_LINKS;
        }

        @Override
        public boolean enabledByDefault() {
            return false;
        }

        @Override
        public boolean serverOnly() {
            return true;
        }

        @Override
        public void init(FeatureContext context) throws Exception {
            if (context.dist().isDedicatedServer()) {
                // 設定を読めなければ例外で、この機能だけが FAILED になる(入にしたのに、黙って地図なしで動かない)
                MapLinksServer.init();
                MapLinksNet.register(context.modBus(), id());
            }
        }
    }
}
