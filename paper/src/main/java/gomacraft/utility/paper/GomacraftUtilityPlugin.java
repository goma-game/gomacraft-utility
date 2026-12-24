package gomacraft.utility.paper;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import gomacraft.utility.feature.FeatureState;
import gomacraft.utility.feature.FeatureStatus;
import gomacraft.utility.feature.StatusLine;
import gomacraft.utility.location.MapLinks;
import gomacraft.utility.screenshot.direct.UploadConfig;
import gomacraft.utility.screenshot.direct.UploadTicket;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Function;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRegisterChannelEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Paper 版: 入った人のクライアントの Mod へ、サーバが決める値を渡すだけのプラグイン。渡す物は 3 種類。
 *
 * <ul>
 *   <li>投稿先のチャンネルの名前。Bot がコマンドで知らせた物を渡す({@link #onCommand})。</li>
 *   <li>入ったときに 1 回渡す物({@link #GIFTS})。設定のファイル 1 つを、通信 1 つにして渡す。足すときは表に 1 行足す。</li>
 *   <li>スクリーンショットの直送りの切符({@code screenshot_upload})。人ごとに作り、期限が来る前に渡し直す
 *       (forge 版の {@code UploadTickets} と同じ動き)。</li>
 * </ul>
 *
 * <p>設定は {@code plugins/gomacraft_utility/} の下に、forge 版と同じ名前・同じ形で置く。ファイルが無い機能は動かない。
 *
 * <p>⚠ 送る口だけを開き、受ける口は開かない。クライアントは、サーバが画像の切れ端の口を名乗るかで「サーバを通して
 * 送れるか」を決めるので、この名乗りが増えると、受ける相手の居ない道へ画像を流す。
 */
public final class GomacraftUtilityPlugin extends JavaPlugin implements Listener {
    /**
     * 入ったときに 1 回渡す物。
     *
     * @param feature 機能の名前(起動時の 1 行に出す)
     * @param encode  設定の文 → 通信の中身。渡す物が無ければ null。形が違えば {@link IllegalArgumentException}
     *                (⚠ 文に値を含めない)
     */
    private record Gift(String feature, String file, String channel, Function<String, byte[]> encode) {
    }

    private static final List<Gift> GIFTS = List.of(
            new Gift("map_links", MapLinks.FILE_NAME, Payloads.MAP_LINKS_CHANNEL,
                    text -> Payloads.mapLinks(MapLinks.parse(text))),
            new Gift("emoji_list", "gomacraft_utility-emoji_list.json", Payloads.EMOJI_CHANNEL, Payloads::emojiList));

    private static final String UPLOAD = "screenshot_upload";
    /** 渡し直しの間。⚠ 切符の寿命(10 分)の半分。 */
    private static final long RENEW_NANOS = TimeUnit.MINUTES.toNanos(5);

    /** 口 → 渡す中身。 */
    private final Map<String, byte[]> gifts = new HashMap<>();
    private UploadConfig upload = UploadConfig.OFF;
    private long renewedAt;

    @Override
    public void onEnable() {
        List<FeatureStatus> statuses = new ArrayList<>();
        for (Gift gift : GIFTS) {
            statuses.add(start(gift.feature(), gift.file(), gift.channel(),
                    text -> gifts.put(gift.channel(), gift.encode().apply(text))));
        }
        statuses.add(start(UPLOAD, UploadConfig.FILE_NAME, Payloads.TICKET_CHANNEL, text -> {
            upload = UploadConfig.parse(text);
            renewedAt = System.nanoTime();
            // ⚠ 5 分は時計で数える(tick で数えると、重いときに切符の期限を越える)
            getServer().getScheduler().runTaskTimer(this, this::renew, 20, 20);
        }));
        if (statuses.getLast().state() == FeatureState.ON && !upload.enabled()) {
            // 設定は在るが、場所が空(次の読み直しで場所が入れば、そこから配り始める)
            statuses.set(statuses.size() - 1, new FeatureStatus(UPLOAD, FeatureState.OFF, "no url"));
        }
        getServer().getMessenger().registerOutgoingPluginChannel(this, Payloads.NAMES_CHANNEL);
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info(StatusLine.render(statuses));
    }

    /** 設定を読んで始める。読めなければ、その機能だけを FAILED にする(入れたのに、黙って動かない形にしない)。 */
    private FeatureStatus start(String feature, String file, String channel, Consumer<String> starter) {
        Path path = getDataPath().resolve(file);
        if (!Files.exists(path)) {
            return new FeatureStatus(feature, FeatureState.OFF, "no config");
        }
        try {
            starter.accept(Files.readString(path, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            // 読む側(MapLinks・UploadConfig)が、値を含まない文にしている
            return new FeatureStatus(feature, FeatureState.FAILED, e.getMessage());
        } catch (IOException e) {
            return new FeatureStatus(feature, FeatureState.FAILED, e.getClass().getSimpleName());
        }
        getServer().getMessenger().registerOutgoingPluginChannel(this, channel);
        return new FeatureStatus(feature, FeatureState.ON, null);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        gifts.keySet().forEach(channel -> give(event.getPlayer(), channel));
        give(event.getPlayer(), Payloads.TICKET_CHANNEL);
    }

    /** ⚠ Fabric のクライアントは入った後に口を名乗るので、入ったときだけでは届かない(NeoForge は入る前に名乗る)。 */
    @EventHandler
    public void onChannel(PlayerRegisterChannelEvent event) {
        if (event.getPlayer().isOnline()) {
            give(event.getPlayer(), event.getChannel());
        }
    }

    /**
     * 投稿先のチャンネルの名前を受けて、入っている人と、これから入る人へ渡す。名前は Discord の側が正なので、設定には
     * 書かない(Bot が、サーバの起動・名前の変更のたびに知らせる)。
     */
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (sender instanceof Player) {
            sender.sendMessage("console only");
            return true;
        }
        String json = String.join(" ", args);
        if (!isChannelNames(json)) {
            sender.sendMessage("names: wrong format");
            return true;
        }
        gifts.put(Payloads.NAMES_CHANNEL, Payloads.text(json));
        getServer().getOnlinePlayers().forEach(player -> give(player, Payloads.NAMES_CHANNEL));
        sender.sendMessage("ok");
        return true;
    }

    /** 名前の文の形か({@code {"chat":"…","screenshot":"…"}}。長さの上限はクライアントが受ける長さ)。 */
    private static boolean isChannelNames(String json) {
        try {
            JsonObject names = JsonParser.parseString(json).getAsJsonObject();
            return json.length() <= 300 && names.get("chat").getAsString().length() <= 100
                    && names.get("screenshot").getAsString().length() <= 100;
        } catch (RuntimeException wrong) {
            return false;
        }
    }

    private void give(Player player, String channel) {
        byte[] gift = gifts.get(channel);
        if (gift != null) {
            // 口を名乗っていない相手(この Mod が無い人)へは、Paper が送らずに捨てる
            player.sendPluginMessage(this, channel, gift);
        } else if (channel.equals(Payloads.TICKET_CHANNEL) && upload.enabled()) {
            giveTicket(player);
        }
    }

    /** 期限が来る前に渡し直す。設定も読み直す(場所を空にすれば、サーバを止めなくても全員が使うのをやめる)。 */
    private void renew() {
        if (System.nanoTime() - renewedAt < RENEW_NANOS) {
            return;
        }
        renewedAt = System.nanoTime();
        boolean before = upload.enabled();
        try {
            upload = UploadConfig.parse(
                    Files.readString(getDataPath().resolve(UploadConfig.FILE_NAME), StandardCharsets.UTF_8));
        } catch (IOException | IllegalArgumentException e) {
            // ⚠ 例外の種類だけを出す(読めない行の中身や鍵をログに残さない)
            getLogger().warning("スクリーンショットの受け口の設定を読めないので、直送りをやめる: "
                    + e.getClass().getSimpleName());
            upload = UploadConfig.OFF;
        }
        if (before || upload.enabled()) {
            getServer().getOnlinePlayers().forEach(this::giveTicket);
        }
    }

    /** 今の設定の切符を渡す。使わない設定なら、取りやめを渡す。 */
    private void giveTicket(Player player) {
        if (!player.getListeningPluginChannels().contains(Payloads.TICKET_CHANNEL)) {
            return;
        }
        String ticket = "";
        if (upload.enabled()) {
            // 名前と誰かは接続から決める(クライアントの値は使わない)
            Optional<String> skin = player.getPlayerProfile().getProperties().stream()
                    .filter(property -> property.getName().equals("textures")).map(ProfileProperty::getValue)
                    .findFirst().flatMap(UploadTicket::skinId);
            try {
                ticket = UploadTicket.create(upload, player.getName(), player.getUniqueId(), skin,
                        Instant.now().getEpochSecond());
            } catch (IllegalArgumentException unusableName) {
                // その人だけ、投稿できないまま
                return;
            }
        }
        player.sendPluginMessage(this, Payloads.TICKET_CHANNEL, Payloads.ticket(upload.url(), ticket));
    }
}
