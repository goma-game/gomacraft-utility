package gomacraft.utility.location;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 座標の共有の文を作る(機能 {@code location_share})。Minecraft に依らない。
 *
 * <p>座標は「123 64 -456」(空白で区切り、カンマなし)で書く: {@code /tp} や Discord にそのまま写せる。リンクは
 * {@code < >} で囲む: Discord へ流したときに埋め込みが出ず、{@code chat_link} の URL の切れ目にもなる。
 */
public final class LocationText {
    /** 発言の長さの上限(バニラの {@code ServerboundChatPacket}。越えた文は送る側で例外になる)。 */
    public static final int MAX_CHAT = 256;
    private static final String NETHER = "minecraft:the_nether";

    /**
     * JourneyMap の共有の文({@code [name:"家", x:123, y:64, z:-456, dim:minecraft:overworld]}。
     * {@code ClientWaypointImpl#toChatString}、6.0.9)。name と dim は無いことがある。
     */
    private static final Pattern SHARED = Pattern.compile("\\[(?:name:\"[^\"\\]]*\",\\s*)?"
            + "x:(-?\\d{1,8}),\\s*y:(-?\\d{1,8}),\\s*z:(-?\\d{1,8})(?:,\\s*dim:([a-z0-9_./:-]+))?]");

    private LocationText() {
    }

    /**
     * 送る発言に JourneyMap の共有の文が在れば、後ろに座標の値と地図のリンクを足す。{@code […]} は残す(受け手の
     * JourneyMap がウェイポイントとして読む)。その次元の地図が無ければ、座標の値だけを足す。次のときは同じ文を返す:
     * 共有の文が無い・ネザーと他の次元をまたぐ共有・もう座標の値が在る(送った文を写して送り直したとき)・座標の値も
     * 入らない長さ。
     *
     * <p>⚠ ネザーをまたぐ共有(地上のウェイポイントをネザーから送る、など)には足さない。JourneyMap 6.0.9 は x と z を
     * <b>今いる次元</b>の値(8 分の 1 か 8 倍)で書き、dim はウェイポイントの次元のままにするので、組にすると違う場所を
     * 指す。値を戻す計算はしない(JourneyMap が書き方を直した版で、黙って逆にずれる)。
     *
     * @param dimension 今いる次元(文に dim が無いときに使う)
     */
    public static String append(String message, MapLinks links, String dimension) {
        Matcher shared = SHARED.matcher(message);
        if (!shared.find()) {
            return message;
        }
        String target = shared.group(4) == null ? dimension : shared.group(4);
        if (NETHER.equals(target) != NETHER.equals(dimension)) {
            return message;
        }
        int x = Integer.parseInt(shared.group(1));
        int y = Integer.parseInt(shared.group(2));
        int z = Integer.parseInt(shared.group(3));
        String place = " " + x + " " + y + " " + z;
        return hasPlace(message, shared.end(), place) ? message : fit(message, place, links.link(target, x, y, z));
    }

    /** 共有の文より後ろに、同じ座標の値が在るか(続く数字の途中までの一致は数えない)。 */
    private static boolean hasPlace(String message, int from, String place) {
        for (int at = message.indexOf(place, from); at >= 0; at = message.indexOf(place, at + 1)) {
            int end = at + place.length();
            if (end == message.length() || !Character.isDigit(message.charAt(end))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 今いる場所の文: {@code 123 64 -456 (地上) <リンク>}。地図の無い次元・サーバではリンクを付けない。
     *
     * @param label 次元の名前(短い語)
     */
    public static String here(int x, int y, int z, String dimension, String label, MapLinks links) {
        return fit("", x + " " + y + " " + z + " (" + label + ")", links.link(dimension, x, y, z));
    }

    /** 上限に入る分だけ足す: リンクまで → 座標まで → 何も足さない。 */
    private static String fit(String message, String place, String link) {
        String full = message + place + (link == null ? "" : " <" + link + ">");
        if (full.length() <= MAX_CHAT) {
            return full;
        }
        return message.length() + place.length() <= MAX_CHAT ? message + place : message;
    }
}
