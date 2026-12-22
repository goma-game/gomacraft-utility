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
     * JourneyMap がウェイポイントとして読む)。次のときは同じ文を返す: 共有の文が無い・その次元の地図が無い・もう
     * リンクが在る・座標の値も入らない長さ。
     *
     * @param dimension 今いる次元(文に dim が無いときに使う)
     */
    public static String append(String message, MapLinks links, String dimension) {
        if (links.maps().isEmpty() || message.contains(links.base() + "#")) {
            return message;
        }
        Matcher shared = SHARED.matcher(message);
        if (!shared.find()) {
            return message;
        }
        int x = Integer.parseInt(shared.group(1));
        int y = Integer.parseInt(shared.group(2));
        int z = Integer.parseInt(shared.group(3));
        String link = links.link(shared.group(4) == null ? dimension : shared.group(4), x, y, z);
        return link == null ? message : fit(message, " " + x + " " + y + " " + z, link);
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
