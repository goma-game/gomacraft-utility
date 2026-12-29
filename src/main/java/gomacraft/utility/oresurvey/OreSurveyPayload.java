package gomacraft.utility.oresurvey;

import gomacraft.utility.GomacraftUtility;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * 数えた鉱石(サーバ → クライアント。入ったときと {@code /reload} のとき)。上限を越える分は、送る側
 * ({@link OreSurveyServer})が落としてから組む。
 */
public record OreSurveyPayload(List<Dim> dimensions) implements CustomPacketPayload {
    public static final int MAX_ORES = 1024;
    public static final int MAX_DROPS = 8;
    /** 高さの段の上限(Minecraft のワールドの高さの上限は 4064 ブロック)。 */
    public static final int MAX_BINS = 512;

    /** 1 つのディメンション。{@code chunks} は数えたチャンクの数。 */
    public record Dim(ResourceLocation id, int chunks, List<Ore> ores) {
        static final StreamCodec<ByteBuf, Dim> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Dim::id,
                ByteBufCodecs.VAR_INT, Dim::chunks,
                Ore.CODEC.apply(ByteBufCodecs.list(MAX_ORES)), Dim::ores,
                Dim::new);
    }

    /** 1 つのブロック。{@code perChunk} は {@code firstBin} の段から上へ、1 チャンクあたりの数。 */
    public record Ore(ResourceLocation block, List<ResourceLocation> drops, int firstBin, List<Float> perChunk) {
        static final StreamCodec<ByteBuf, Ore> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Ore::block,
                ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_DROPS)), Ore::drops,
                ByteBufCodecs.VAR_INT, Ore::firstBin,
                ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list(MAX_BINS)), Ore::perChunk,
                Ore::new);
    }

    public static final Type<OreSurveyPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(GomacraftUtility.MOD_ID, "ore_survey"));
    public static final StreamCodec<ByteBuf, OreSurveyPayload> CODEC = StreamCodec.composite(
            Dim.CODEC.apply(ByteBufCodecs.list(OreTally.MAX_DIMENSIONS)), OreSurveyPayload::dimensions,
            OreSurveyPayload::new);

    @Override
    public Type<OreSurveyPayload> type() {
        return TYPE;
    }
}
