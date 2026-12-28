package gomacraft.utility.oresurvey.client;

import gomacraft.utility.Features;
import gomacraft.utility.oresurvey.OreCharts;
import gomacraft.utility.oresurvey.OreSurvey;
import gomacraft.utility.oresurvey.OreSurveyPayload;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * 画面の側: 今のサーバから届いた数を持つ。EMI のクラスを使わない(EMI が無くても読まれる)。
 *
 * <p>サーバは、レシピの通信より先に送る。EMI はレシピとタグがそろってから読み直すので、読み直しのときには届いている。
 */
public final class OreSurveyClient {
    /** EMI の読み直しの thread から読む。 */
    private static volatile OreSurveyPayload received;

    private OreSurveyClient() {
    }

    public static void init() {
        // 前のサーバの数を、数を渡さないサーバへ持ち込まない(プロキシの中の移動ではログアウトの event が来ないことがあるので、入る側でも消す)
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class,
                event -> Features.registry().guardLoaded(OreSurvey.ID, () -> received = null));
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class,
                event -> Features.registry().guardLoaded(OreSurvey.ID, () -> received = null));
        // 設定の入り切りは、EMI を読み直して効かせる(出すページが無ければ、重い読み直しをしない)
        Features.registry().onActiveChange(OreSurvey.ID, active -> {
            OreSurveyPayload payload = received;
            if (payload != null && !payload.dimensions().isEmpty() && Minecraft.getInstance().level != null
                    && ModList.get().isLoaded("emi")) {
                OreSurveyEmi.reload();
            }
        });
    }

    public static void receive(OreSurveyPayload payload) {
        received = payload;
    }

    /** 届いた分のページ。無ければ空。 */
    static List<OreCharts.Chart> charts() {
        OreSurveyPayload payload = received;
        List<OreCharts.Chart> out = new ArrayList<>();
        if (payload == null) {
            return out;
        }
        for (OreSurveyPayload.Dim dim : payload.dimensions()) {
            List<OreCharts.Ore> ores = new ArrayList<>();
            for (OreSurveyPayload.Ore ore : dim.ores()) {
                // こちらに無いブロック(構成の違うサーバ)は並べない
                if (BuiltInRegistries.BLOCK.containsKey(ore.block())) {
                    ores.add(new OreCharts.Ore(ore.block().toString(),
                            ore.drops().stream().map(ResourceLocation::toString).toList(),
                            ore.firstBin(), ore.perChunk()));
                }
            }
            out.addAll(OreCharts.of(dim.id().toString(), dim.chunks(), ores, OreSurveyClient::kind));
        }
        return out;
    }

    private static String kind(String block) {
        List<String> tags = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(block)).builtInRegistryHolder().tags()
                .map(tag -> tag.location())
                .filter(id -> id.getNamespace().equals("c"))
                .map(ResourceLocation::getPath)
                .toList();
        return OreCharts.kind(block, tags);
    }
}
