package gomacraft.utility.screenshot.client;

import com.mojang.brigadier.arguments.StringArgumentType;
import gomacraft.utility.Features;
import gomacraft.utility.screenshot.ScreenshotFeatures;
import gomacraft.utility.screenshot.ChannelNames;
import gomacraft.utility.screenshot.ImageFit;
import gomacraft.utility.screenshot.ScreenshotRules;
import gomacraft.utility.screenshot.ScreenshotRules.Result;
import gomacraft.utility.screenshot.ScreenshotRules.Target;
import gomacraft.utility.screenshot.ShareDrafts;
import gomacraft.utility.screenshot.ShareFlow;
import gomacraft.utility.screenshot.ShareSettings;
import gomacraft.utility.screenshot.direct.UploadLedger;
import gomacraft.utility.screenshot.direct.UploadReply;
import gomacraft.utility.screenshot.direct.UploadSender;
import gomacraft.utility.screenshot.direct.UploadSpeed;
import gomacraft.utility.screenshot.net.ScreenshotPayloads;
import gomacraft.utility.screenshot.net.UploadTicketPayload;
import gomacraft.utility.settings.ClientSettings;
import gomacraft.utility.settings.Settings;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongPredicate;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.ScreenshotEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * クライアントの側: 撮ったときのチャット欄の行に「投稿」の文字を足し、押された 1 枚だけを送る。
 *
 * <p>送る道は 2 つ。サーバから切符({@link UploadTicketPayload})を受けていれば、受け口へ HTTPS で直に送る(画像は
 * サーバを通らない)。切符が無いときと、Discord へ流れていないと分かって断られたときだけ、サーバを通す道で送る。
 *
 * <p>⚠ 同意は 1 枚ごとのクリック。押さなければ何も送らない(本人が {@code auto_post} を入れている間は、撮った
 * 1 枚をすぐに送る。送れなかったときは、同じ行のボタンで押し直せる)。送れるのはこの起動の中で撮ったものだけ
 * (押した文字は乱数の札を持ち、札 → ファイルの表は手元のメモリだけ。1 枚 1 回)。
 * 文字を出すのは、つないだサーバが受ける口を開いているときだけ(シングルや Mod の無いサーバでは出ない)。
 */
public final class ShareClient {
    /** 押した文字が打つ、手元だけのコマンド(NeoForge がチャットのクリックからも手元のコマンドへ回す)。 */
    static final String COMMAND = "gomacraft_utility_screenshot";
    /** 札の数の上限(古いものから忘れる)。 */
    private static final int MAX_TOKENS = 32;
    /**
     * 1 tick に送る切れ端の上限。⚠ 実際の絞りは送りの列の空き: 各 tick の頭の
     * {@code channel().bytesBeforeUnwritable()}(既定の高水位 64 KiB)に収まる分だけを積む。だから速い回線でも
     * 1 tick に約 2 個(約 1.2 MB/s)、遅い回線では列が空くまで積まない(keepalive などが並ぶのは多くて
     * 約 64 KiB の後ろ)。⚠ 固定の 300 KB/s に絞っていたときは、7.8 MB の PNG に 26 秒かかった
     * (実機での実測)。
     */
    private static final int MAX_CHUNKS_PER_TICK = 8;
    /** 断られた 1 枚を送り直すまでの間(秒)。 */
    private static final int RETRY_SECONDS = 3;
    /** サーバを移って捨てたことを、移った先で知らせる長さ(ミリ秒)。 */
    private static final long DROPPED_MILLIS = 30_000;

    /** PNG の終わりの印(長さ 0 の IEND の塊)。 */
    private static final byte[] PNG_END = HexFormat.of().parseHex("0000000049454e44ae426082");
    private static final long WRITE_WAIT_NANOS = 10_000_000_000L;

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger LOGGER = LoggerFactory.getLogger(gomacraft.utility.GomacraftUtility.MOD_ID);
    /** この Mod の版(受け口への要求に載せる)。 */
    private static final String VERSION = net.neoforged.fml.ModList.get()
            .getModContainerById(gomacraft.utility.GomacraftUtility.MOD_ID)
            .map(c -> c.getModInfo().getVersion().toString()).orElse("unknown");
    private static final Map<String, Path> TOKENS = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Path> eldest) {
            return size() > MAX_TOKENS;
        }
    };

    /** 受け取られた札(古いものから忘れる)。押し直したときに、投稿済みと知らせる。主スレッドだけが触る。 */
    private static final Set<String> POSTED = Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
            return size() > MAX_TOKENS;
        }
    });

    /** 確かめの画面の書きかけ(主スレッドだけが触る)。 */
    private static final ShareDrafts DRAFTS = new ShareDrafts(MAX_TOKENS);

    /** 途中の 1 枚と返事の待ち(主スレッドだけが触る)。押したときの接続に結び付く。 */
    private static final ShareFlow FLOW = new ShareFlow();
    /** サーバを移って、自動で並べた分を捨てた時刻(知らせたら null。主スレッドだけが触る)。 */
    private static Long droppedAt;
    /** 受け口へ直に送るための切符と、送りの番号(主スレッドだけが触る)。 */
    private static final UploadLedger LEDGER = new UploadLedger();
    /** 受け口へ直に送る速さ(主スレッドだけが触る)。 */
    private static final UploadSpeed SPEED = new UploadSpeed();

    /** 各自の手元の設定(普通に押したときの行き先・確かめの画面を出す修飾キー)。 */
    private static ShareSettings settings = ShareSettings.defaults();
    /** 撮ったらすぐに投稿するか(各自の手元の設定)。 */
    private static boolean autoPost;
    /** ふつうに押したとき・撮ってすぐのときに、確かめの画面を開くか(各自の手元の設定)。 */
    private static boolean confirmClick;
    private static boolean confirmAutoPost;
    /** 投稿先のチャンネルの名前と、それを受けた接続(主スレッドだけが触る)。 */
    private static ChannelNames names;
    private static ClientPacketListener namesFrom;

    private ShareClient() {
    }

    public static void init() {
        // 設定は手元の設定(gomacraft_utility-client.toml の [screenshot_share])に置く。設定の画面にも並ぶ。
        // 前の置き場(gomacraft_utility-screenshot.toml)の値は、最初に読んだときに一度だけ移す
        ClientSettings client = Settings.client();
        client.register(ShareSettings.DEFAULT_TARGET);
        client.register(ShareSettings.CHOOSER_MODIFIER);
        client.register(ShareSettings.AUTO_POST);
        client.register(ShareSettings.CONFIRM_CLICK);
        client.register(ShareSettings.CONFIRM_AUTO_POST);
        client.onChange(() -> Features.guard(ScreenshotFeatures.SHARE, () -> {
            try {
                if (ShareSettings.migrateLegacy(client, FMLPaths.CONFIGDIR.get(), LOGGER::warn)) {
                    client.save();
                }
            } catch (IOException e) {
                LOGGER.warn("gomacraft_utility: 前のスクショの投稿の設定を移せない(既定の値を使う): {}", e.toString());
            }
            read(client);
        }));
        // ほかの Mod がファイルを差し替えた後の名前を使うため、いちばん後に聞く
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ScreenshotEvent.class,
                event -> Features.guard(ScreenshotFeatures.SHARE, () -> onScreenshot(event)));
        // コマンドはワールドに入るたびに登録し直される。止めている間に入っても、動かし直したら効くように、止めているかは
        // 見ない(コマンドの中身は guard で分ける)
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class,
                event -> Features.registry().guardLoaded(ScreenshotFeatures.SHARE, () -> registerCommand(event)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class,
                event -> Features.guard(ScreenshotFeatures.SHARE, ShareClient::tick));
        // 設定の画面で止めた・動かし直した: 送っている途中・返事の待ちを捨てる(止めている間に終わった読み込みや返事は
        // guard の中で受けられず、残すと「送っている途中」のまま次を断り続ける)。動かし直したら設定を読み直す
        // (止めている間の設定の変更は、上の onChange が受けていない)
        Features.registry().onActiveChange(ScreenshotFeatures.SHARE, active -> {
            FLOW.reset();
            if (active) {
                read(client);
            }
        });
    }

    private static void read(ClientSettings client) {
        settings = ShareSettings.from(client);
        autoPost = client.get(ShareSettings.AUTO_POST);
        confirmClick = client.get(ShareSettings.CONFIRM_CLICK);
        confirmAutoPost = client.get(ShareSettings.CONFIRM_AUTO_POST);
    }

    /** サーバから切符を受けた(止めている間も覚える —— 動かし直した後に、次の渡し直しまで待たせない)。 */
    public static void onTicket(UploadTicketPayload payload) {
        if (!LEDGER.receive(Minecraft.getInstance().getConnection(), payload.url(), payload.ticket(),
                payload.maxBytes(), Util.getMillis())) {
            LOGGER.warn("gomacraft_utility: サーバの渡したスクショの切符の形が違うので、使わない");
        }
    }

    /** 今の接続で使える切符(在れば、受け口へ直に送る)。 */
    private static Optional<UploadLedger.Pass> pass() {
        return LEDGER.pass(Minecraft.getInstance().getConnection(), Util.getMillis());
    }

    /** 今の接続から投稿できるか(受け口へ直に送れるか、サーバが受けるか)。 */
    static boolean canPost() {
        return pass().isPresent() || serverAccepts();
    }

    /** つないだサーバが、コメントを受けるか(前の版のサーバは、この口を持たない)。 */
    private static boolean serverTakesComments() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        return connection != null && connection.hasChannel(ScreenshotPayloads.Comment.TYPE);
    }

    /** つないだサーバが画像を受けるか(専用サーバで、口を開いているときだけ)。 */
    static boolean serverAccepts() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        return connection != null && !mc.hasSingleplayerServer()
                && connection.hasChannel(ScreenshotPayloads.Chunk.TYPE);
    }

    private static void onScreenshot(ScreenshotEvent event) {
        if (event.isCanceled() || !canPost()) {
            return;
        }
        File file = event.getScreenshotFile();
        String token = HexFormat.of().toHexDigits(RANDOM.nextInt());
        TOKENS.put(token, file.toPath());
        Component current = event.getResultMessage();
        MutableComponent message = current != null ? current.copy() : vanillaMessage(file);
        event.setResultMessage(message.append(" ").append(button(token)));
        if (autoPost) {
            postWhenWritten(token, file.toPath());
        }
    }

    /** 撮った画像が書き終わるのを、主スレッドの外で待ってから投稿する(撮った event はファイルを書く前に来る)。 */
    private static void postWhenWritten(String token, Path file) {
        if (Files.exists(file)) {
            // 決まった名前で上書きする撮り方: 書き終わりを見分けられず、前の画像を送りうる
            sayAutoSkipped();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener taken = mc.getConnection();
        CompletableFuture.supplyAsync(() -> awaitWritten(file), Util.ioPool())
                .thenAccept(written -> mc.execute(() -> Features.guard(ScreenshotFeatures.SHARE, () -> {
                    if (written) {
                        postTaken(token, taken);
                    } else if (Files.exists(file)) {
                        // 書くのに時間がかかりすぎた(書けなかったときの知らせは、ゲームが出す)
                        sayAutoSkipped();
                    }
                })));
    }

    /**
     * 撮った 1 枚を自動で投稿する(書き終えた後に、主スレッドで)。今は送れないなら、自動では送らずにボタンを残す。
     *
     * @param taken 撮ったときの接続
     */
    private static void postTaken(String token, ClientPacketListener taken) {
        if (!autoPost || taken != Minecraft.getInstance().getConnection()) {
            // 書いている間に設定を切った・接続が替わった
            return;
        }
        if (confirmAutoPost) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen != null) {
                // ほかの画面の上に開くと、その画面(持ち物など)を閉じてしまう
                say("gomacraft_utility.screenshot.auto.screen_open",
                        "Skipped the confirmation screen while another screen was open. Use the chat button to post.");
                return;
            }
            confirm(token, taken);
            return;
        }
        post(token, settings.defaultTarget(), "", taken, true);
    }

    private static void sayAutoSkipped() {
        say("gomacraft_utility.screenshot.auto.skipped",
                "Skipped auto-posting this screenshot. Wait a moment and use the button to post it manually.");
    }

    /** バニラの「スクリーンショットを … として保存しました」(名前を押すとファイルが開く)。 */
    private static MutableComponent vanillaMessage(File file) {
        Component name = Component.literal(file.getName())
                .withStyle(ChatFormatting.UNDERLINE)
                .withStyle(s -> s.withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, file.getAbsolutePath())));
        return Component.translatable("screenshot.success", name);
    }

    private static Component button(String token) {
        // 説明の修飾キーは、各自の設定のもの(固定の「Ctrl」にしない)
        Component hover = Component.translatableWithFallback("gomacraft_utility.screenshot.button.hover",
                "Post this screenshot to Discord under your name. Hold %s and click to open the confirmation screen, add a comment, or choose channels.",
                settings.chooserModifier().label);
        return Component.translatableWithFallback("gomacraft_utility.screenshot.button", "[Post to Discord]")
                .withStyle(s -> s.withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/" + COMMAND + " " + token))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }

    private static void registerCommand(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal(COMMAND)
                .then(Commands.argument("token", StringArgumentType.word())
                        .executes(context -> {
                            String token = StringArgumentType.getString(context, "token");
                            if (Features.registry().isFailed(ScreenshotFeatures.SHARE)) {
                                say("gomacraft_utility.settings.failed", "Broken and stopped.");
                                return 1;
                            }
                            if (Features.registry().isSuspended(ScreenshotFeatures.SHARE)) {
                                // 止める前に出たボタンを押した: 黙って何もしないと、壊れたように見える
                                say("gomacraft_utility.screenshot.stopped",
                                        "Posting screenshots is turned off in the settings.");
                                return 1;
                            }
                            Features.guard(ScreenshotFeatures.SHARE, () -> choose(token));
                            return 1;
                        })));
    }

    /** 修飾キーを押しながらか、設定で決めていれば確かめの画面を出し、そうでなければ設定の既定の行き先へ送る。 */
    private static void choose(String token) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener clicked = mc.getConnection();
        // 書きかけが在るなら、見せずに投稿しない(画面で確かめてもらう)
        if (!modifierDown() && !confirmClick && !DRAFTS.differs(token, settings.defaultTarget())) {
            post(token, settings.defaultTarget(), "", clicked, false);
            return;
        }
        // チャット欄のクリックの処理が終わってから開く(チャット欄が閉じる順と重ねない)
        mc.execute(() -> Features.guard(ScreenshotFeatures.SHARE, () -> confirm(token, clicked)));
    }

    /** 確かめの画面を開く。 */
    private static void confirm(String token, ClientPacketListener clicked) {
        Minecraft mc = Minecraft.getInstance();
        if (clicked != mc.getConnection()) {
            return;
        }
        Optional<Path> file = postable(token);
        if (file.isEmpty()) {
            return;
        }
        // 片方だけ投稿できた 1 枚は、残りの側を選んでおく
        Target rest = LEDGER.remaining(token, Target.BOTH).orElse(Target.BOTH);
        mc.setScreen(new ConfirmScreen(file.get(),
                rest == Target.BOTH ? DRAFTS.target(token, settings.defaultTarget()) : rest, channelNames(),
                DRAFTS.comment(token), pass().isPresent() || serverTakesComments(),
                (target, comment) -> DRAFTS.keep(token, target, comment),
                (target, comment) -> Features.guard(ScreenshotFeatures.SHARE,
                        () -> post(token, target, comment, clicked, false))));
    }

    private static boolean modifierDown() {
        return switch (settings.chooserModifier()) {
            case CTRL -> Screen.hasControlDown();
            case ALT -> Screen.hasAltDown();
        };
    }

    /** 札の画像。もう投稿できないなら、理由を知らせて空。 */
    private static Optional<Path> postable(String token) {
        // ⚠ 札は受け付けられる(ACCEPTED)まで残す(COOLDOWN・BUSY・BROKEN のあとで押し直せるように)
        Path file = TOKENS.get(token);
        if (file == null && POSTED.contains(token)) {
            say("gomacraft_utility.screenshot.already_posted", "This screenshot has already been posted.");
            return Optional.empty();
        }
        if (file == null) {
            say("gomacraft_utility.screenshot.expired", "This screenshot can no longer be posted.");
            return Optional.empty();
        }
        if (!canPost()) {
            say("gomacraft_utility.screenshot.unavailable", "This server does not accept screenshots.");
            return Optional.empty();
        }
        return Optional.of(file);
    }

    /**
     * @param clicked   「投稿」を押した(すぐに投稿するなら、撮った)ときの接続
     * @param comment 付けるコメント(無ければ空)
     * @param auto      撮ったものを自動で投稿するか(知らせの文だけが違う)
     */
    private static void post(String token, Target target, String comment, ClientPacketListener clicked,
            boolean auto) {
        Minecraft mc = Minecraft.getInstance();
        if (clicked != mc.getConnection()) {
            // 行き先を選ぶ画面を出している間に、接続が替わった
            return;
        }
        Optional<Path> found = postable(token);
        if (found.isEmpty()) {
            return;
        }
        // 前に片方だけ投稿できた 1 枚は、残りの側だけを送る
        Optional<Target> remaining = LEDGER.remaining(token, target);
        if (remaining.isEmpty()) {
            say("gomacraft_utility.screenshot.already_posted", "This screenshot has already been posted.");
            return;
        }
        if (!FLOW.add(clicked, token, found.get(), remaining.get(), comment, auto)) {
            if (auto) {
                sayAutoSkipped();
            } else {
                say("gomacraft_utility.screenshot.busy", "Another screenshot is still being sent. Try again shortly.");
            }
            return;
        }
        // 順番を待つ間も、押したことが伝わるように、並べたときに知らせる
        if (auto) {
            say(Component.translatableWithFallback("gomacraft_utility.screenshot.auto.sending",
                    "Auto-posting screenshot (Post to: %s)...", Component.translatableWithFallback(
                            "gomacraft_utility.screenshot.choose." + remaining.get().key(), remaining.get().key())));
        } else {
            say("gomacraft_utility.screenshot.sending", "Sending the screenshot...");
        }
        startNext(clicked);
    }

    /** 順番が来ていれば、待っている次の 1 枚を始める。並べた後に変わったことは、始める直前に見直す。 */
    private static void startNext(ClientPacketListener connection) {
        boolean[] skipped = new boolean[1];
        Optional<ShareFlow.Post> next = FLOW.next(connection, Util.getMillis(), post -> {
            if (post.auto() && !autoPost) {
                // 待っている間に、自動投稿を切った
                skipped[0] = true;
                return Optional.empty();
            }
            return POSTED.contains(post.token()) ? Optional.empty() : LEDGER.remaining(post.token(), post.target());
        });
        if (skipped[0]) {
            sayAutoSkipped();
        }
        boolean direct = pass().isPresent();
        long max = direct ? LEDGER.maxBytes(connection) : ScreenshotRules.MAX_BYTES;
        // サーバを通す道は、ゲームの通信を遅らせないように自分で絞るので、速さは見ない
        LongPredicate slow = direct ? SPEED.slow(connection) : bytes -> false;
        next.ifPresent(post -> CompletableFuture
                .supplyAsync(() -> ImageFit.fit(post.file(), max, slow), Util.backgroundExecutor())
                .whenComplete((data, error) -> Minecraft.getInstance().execute(() -> Features.guard(
                        ScreenshotFeatures.SHARE,
                        () -> onLoaded(post, error == null && data != null ? data : Optional.empty())))));
    }

    /**
     * 撮った画像が書き終わる(PNG の終わりの印 IEND が在る)まで待つ。{@link #WRITE_WAIT_NANOS} を過ぎたら偽
     * (⚠ 途中の画像を送らない。{@link #load} とサーバの検査は画像の頭しか見ないので、途中でも通りうる)。
     */
    static boolean awaitWritten(Path file) {
        long start = System.nanoTime();
        while (!endsWithIend(file)) {
            if (System.nanoTime() - start > WRITE_WAIT_NANOS) {
                return false;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    private static boolean endsWithIend(Path file) {
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
            if (in.length() < PNG_END.length) {
                return false;
            }
            byte[] tail = new byte[PNG_END.length];
            in.seek(in.length() - tail.length);
            in.readFully(tail);
            return java.util.Arrays.equals(tail, PNG_END);
        } catch (IOException notYet) {
            return false;
        }
    }

    private static void onLoaded(ShareFlow.Post post, Optional<byte[]> data) {
        // 接続が替わる前・止める(動かし直す)前に始めた読み込みの終わりは、何も出さずに捨てる
        if (!FLOW.alive(Minecraft.getInstance().getConnection(), post)) {
            return;
        }
        if (data.isEmpty()) {
            FLOW.cancel();
            say("gomacraft_utility.screenshot.unreadable",
                    "Could not read the screenshot, or it is too large to post.");
            return;
        }
        Optional<UploadLedger.Pass> pass = pass();
        if (pass.isEmpty() && LEDGER.unresolved(post.token(), Util.getMillis())) {
            // 前の送りが届いていたかもしれない: サーバを通す道へ流すと、同じ 1 枚が 2 度出うる
            FLOW.cancel();
            sayUnknown();
            return;
        }
        if (pass.isEmpty() && !serverAccepts()) {
            FLOW.cancel();
            say("gomacraft_utility.screenshot.unavailable", "This server does not accept screenshots.");
            return;
        }
        if (pass.isPresent()) {
            sendDirect(post.token(), post, pass.get(), data.get());
        } else {
            sendRelayed(post, data.get());
        }
    }

    /** サーバを通す道で送る。直に送る上限のほうが大きいので、越えていれば作り直してから。 */
    private static void sendRelayed(ShareFlow.Post post, byte[] image) {
        if (image.length > ScreenshotRules.MAX_BYTES) {
            shrink(post, ScreenshotRules.MAX_BYTES, smaller -> sendRelayed(post, smaller));
            return;
        }
        warnIfCommentLost(post);
        FLOW.loaded(post, RANDOM.nextInt(Integer.MAX_VALUE), image);
    }

    /** {@code max} の内に作り直して、続ける。その間も自分の番のまま。 */
    private static void shrink(ShareFlow.Post post, long max, Consumer<byte[]> then) {
        CompletableFuture.supplyAsync(() -> ImageFit.fit(post.file(), max, bytes -> false),
                Util.backgroundExecutor()).whenComplete((data, error) -> Minecraft.getInstance().execute(
                        () -> Features.guard(ScreenshotFeatures.SHARE, () -> {
                            if (!FLOW.alive(Minecraft.getInstance().getConnection(), post)) {
                                return;
                            }
                            if (error != null || data.isEmpty()) {
                                FLOW.cancel();
                                say("gomacraft_utility.screenshot.unreadable",
                                        "Could not read the screenshot, or it is too large to post.");
                                return;
                            }
                            then.accept(data.get());
                        })));
    }

    /** この 1 枚はサーバを通す道で送るのに、サーバがコメントを受けられない。黙って落とさずに知らせる。 */
    private static void warnIfCommentLost(ShareFlow.Post post) {
        if (!post.comment().isEmpty() && !serverTakesComments()) {
            say("gomacraft_utility.screenshot.comment_lost",
                    "This server does not support comments; posting the image only.");
        }
    }

    /** サーバから投稿先のチャンネルの名前を受けた。 */
    public static void onChannelNames(String json) {
        try {
            names = ChannelNames.parse(json);
            namesFrom = Minecraft.getInstance().getConnection();
        } catch (RuntimeException wrong) {
            LOGGER.warn("gomacraft_utility: サーバの渡した投稿先の名前の形が違うので、使わない");
        }
    }

    private static Optional<ChannelNames> channelNames() {
        return namesFrom != null && namesFrom == Minecraft.getInstance().getConnection() ? Optional.of(names)
                : Optional.empty();
    }

    /** 受け口へ直に送る。応答が来るまで、流れは「読み込みの途中」のまま(次の 1 枚を始めない)。 */
    private static void sendDirect(String token, ShareFlow.Post post, UploadLedger.Pass pass, byte[] image) {
        long started = Util.getMillis();
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        UploadSender.send(pass, LEDGER.upload(token, started), post.target(), post.comment(), image, VERSION,
                        Util.ioPool())
                // 帳簿に付けるのは、送っている間に機能を止めていても行う(もう Discord に出ている 1 枚を、動かし直した
                // 後にもう一度送らない)
                .thenAccept(answer -> Minecraft.getInstance().execute(() -> Features.registry().guardLoaded(
                        ScreenshotFeatures.SHARE, () -> {
                            UploadReply reply = LEDGER.settle(token, answer, started, Util.getMillis());
                            long took = Util.getMillis() - started;
                            if (reply.kind() == UploadReply.Kind.POSTED || reply.kind() == UploadReply.Kind.PARTIAL
                                    || took >= UploadSender.timeoutSeconds(image.length) * 1_000) {
                                SPEED.sent(connection, image.length, took);
                            }
                            if (reply.kind() == UploadReply.Kind.POSTED) {
                                posted(token);
                            }
                            Features.guard(ScreenshotFeatures.SHARE, () -> onReply(post, image, reply));
                        })));
    }

    /**
     * 受け口の応答。⚠ 接続が替わった後でも、投稿できたことは覚えて知らせる(もう Discord に出ている)。替わった後に、
     * サーバを通す道では送り直さない(押したときとは別のサーバへ画像を送らない)。
     */
    private static void onReply(ShareFlow.Post post, byte[] image, UploadReply reply) {
        LOGGER.info("gomacraft_utility: screenshot upload {} {}", reply.kind(), reply.reason());
        boolean alive = FLOW.alive(Minecraft.getInstance().getConnection(), post);
        if (alive && reply.kind() == UploadReply.Kind.RELAY && serverAccepts()) {
            sendRelayed(post, image);
            return;
        }
        if (alive && reply.kind() == UploadReply.Kind.STOP && reply.reason().equals("too_large")
                && image.length > UploadLedger.REFUSED_MAX_BYTES) {
            // 受け口の上限の内なのに、Discord が大きさで断った(流れてはいない): 小さくして 1 回だけ送り直す
            // (次も断られたら、この条件に当たらないので止まる)
            ClientPacketListener connection = Minecraft.getInstance().getConnection();
            LEDGER.refusedLarge(connection);
            shrink(post, LEDGER.maxBytes(connection), smaller -> retry(post, smaller, reply));
            return;
        }
        if (alive && reply.kind() == UploadReply.Kind.RELAY && post.mayRetry()) {
            // サーバを通す道が無い所: Discord へ流れていないと言い切れる断りだけ、少し待って 1 回送り直す
            later(() -> retry(post, image, reply));
            return;
        }
        if (alive) {
            FLOW.cancel();
        }
        switch (reply.kind()) {
            case POSTED -> say("gomacraft_utility.screenshot.direct.posted", "Screenshot posted to Discord.");
            case PARTIAL -> {
                String done = reply.posted().iterator().next().key();
                say(Component.translatableWithFallback("gomacraft_utility.screenshot.direct.partial",
                        "Posted only to %s. Click the button again to post to the remaining channel.",
                        Component.translatableWithFallback("gomacraft_utility.screenshot.choose." + done, done)));
            }
            case UNKNOWN -> sayUnknown();
            case STOP -> sayStopped(reply.reason());
            case RELAY -> say("gomacraft_utility.screenshot.direct.failed",
                    "Failed to post the screenshot. Please try again shortly.");
        }
    }

    /** 送り直すまで待ってから、主スレッドで走らせる。 */
    private static void later(Runnable body) {
        CompletableFuture.delayedExecutor(RETRY_SECONDS, TimeUnit.SECONDS).execute(() -> Minecraft.getInstance()
                .execute(() -> Features.guard(ScreenshotFeatures.SHARE, body)));
    }

    private static void retry(ShareFlow.Post post, byte[] image, UploadReply refused) {
        Optional<UploadLedger.Pass> pass = pass();
        if (pass.isPresent() && FLOW.alive(Minecraft.getInstance().getConnection(), post)) {
            sendDirect(post.token(), post, pass.get(), image);
        } else {
            onReply(post, image, refused);
        }
    }

    private static void sayUnknown() {
        say("gomacraft_utility.screenshot.direct.unknown",
                "Could not confirm whether the screenshot was posted. Check Discord; if it did not appear, wait "
                        + "about 10 minutes and try again.");
    }

    private static void sayStopped(String reason) {
        switch (reason) {
            case "cooldown" -> say(Result.COOLDOWN.key(), fallback(Result.COOLDOWN));
            case "player_daily", "total_daily" -> say("gomacraft_utility.screenshot.direct.daily",
                    "Daily screenshot posting limit reached. Please try again tomorrow.");
            case "too_large" -> say(Result.TOO_LARGE.key(), fallback(Result.TOO_LARGE));
            // 待っても直らないので、「少し待って」とは言わない
            case "bad_image" -> say("gomacraft_utility.screenshot.unreadable",
                    "Could not read the screenshot, or it is too large to post.");
            default -> say("gomacraft_utility.screenshot.direct.failed",
                    "Failed to post the screenshot. Please try again shortly.");
        }
    }

    private static void tick() {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        // 接続が替わっていたら、待っている分・途中の 1 枚・返事の待ちは、ここで捨てられる
        startNext(connection);
        if (FLOW.takeDroppedAuto()) {
            droppedAt = Util.getMillis();
        }
        if (droppedAt != null && connection != null) {
            // サーバを移って捨てた分は、移った先で 1 回だけ知らせる(ゲームを抜けて、後で入り直したときには出さない)
            if (Util.getMillis() - droppedAt < DROPPED_MILLIS) {
                sayAutoSkipped();
            }
            droppedAt = null;
        }
        ShareFlow.Post current = FLOW.sending(connection).orElse(null);
        if (current == null) {
            return;
        }
        if (!serverAccepts()) {
            FLOW.cancel();
            return;
        }
        int total = current.data().length;
        int count = ScreenshotRules.chunkCount(total);
        int next = current.next();
        // ⚠ この tick に積んでよい量は、tick の頭の送りの列の空き(`bytesBeforeUnwritable`。Netty の
        // 既定の高水位は 64 KiB)だけ。主スレッドから渡した送りは、Netty の側で形になるまで水位に数えられない
        // ので、ループの中で `isWritable()` を見ても止まらない(レビューの指摘)。空きが切れ端 1 個に
        // 足りない tick は送らない —— 遅い回線では keepalive が並ぶのは多くて約 64 KiB の後ろ
        long budget = connection.getConnection().channel().bytesBeforeUnwritable();
        for (int sent = 0; sent < MAX_CHUNKS_PER_TICK && next < count
                && budget >= ScreenshotRules.chunkLength(total, next); sent++, next++) {
            budget -= ScreenshotRules.chunkLength(total, next);
            int from = next * ScreenshotRules.CHUNK_BYTES;
            byte[] piece = java.util.Arrays.copyOfRange(current.data(), from,
                    from + ScreenshotRules.chunkLength(total, next));
            if (next == 0 && !current.comment().isEmpty() && serverTakesComments()) {
                PacketDistributor.sendToServer(new ScreenshotPayloads.Comment(current.upload(), current.comment()));
            }
            PacketDistributor.sendToServer(new ScreenshotPayloads.Chunk(current.upload(), total, next,
                    current.target().ordinal(), piece));
        }
        FLOW.sent(current, next, count);
    }

    /** サーバの返事。今の接続で始めた送りの返事でなければ、何も出さない。 */
    public static void onOutcome(ScreenshotPayloads.Outcome outcome) {
        Optional<ShareFlow.Post> found = FLOW.outcome(Minecraft.getInstance().getConnection(), outcome.upload());
        if (found.isEmpty()) {
            return;
        }
        ShareFlow.Post post = found.get();
        Result result = Result.of(outcome.result());
        if (result == Result.ACCEPTED) {
            posted(post.token());
        }
        byte[] image = post.data();
        if (result == Result.BUSY && image != null && post.mayRetry() && FLOW.hold(post)) {
            // ほかの人の送りの最中: 受け取られていないと言い切れるので、少し待って 1 回送り直す
            later(() -> {
                if (!FLOW.alive(Minecraft.getInstance().getConnection(), post)) {
                    return;
                }
                if (serverAccepts()) {
                    FLOW.loaded(post, RANDOM.nextInt(Integer.MAX_VALUE), image);
                } else {
                    FLOW.cancel();
                    say(result.key(), fallback(result));
                }
            });
            return;
        }
        say(result.key(), fallback(result));
    }

    /** 受け付けられた 1 枚はもう送らない(1 枚 1 回)。 */
    private static void posted(String token) {
        TOKENS.remove(token);
        POSTED.add(token);
        DRAFTS.posted(token);
    }

    private static String fallback(Result result) {
        return switch (result) {
            case ACCEPTED -> "The server received the screenshot. Waiting to post to Discord.";
            case OFF -> "This server does not accept screenshots.";
            case BUSY -> "The server is receiving other screenshots. Try again shortly.";
            case COOLDOWN -> "Please wait a moment before posting another screenshot.";
            case TOO_LARGE -> "The screenshot is too large to post.";
            case BAD_IMAGE -> "The server could not read the screenshot.";
            case SPOOL_FULL -> "Too many screenshots are waiting to be posted. Try again later.";
            case BROKEN -> "The screenshot was not received completely. Wait a moment and try again.";
            case ERROR -> "The server could not save the screenshot.";
        };
    }

    private static void say(String key, String fallback) {
        say(Component.translatableWithFallback(key, fallback));
    }

    private static void say(MutableComponent message) {
        Minecraft mc = Minecraft.getInstance();
        mc.gui.getChat().addMessage(message.withStyle(ChatFormatting.GRAY));
    }
}
