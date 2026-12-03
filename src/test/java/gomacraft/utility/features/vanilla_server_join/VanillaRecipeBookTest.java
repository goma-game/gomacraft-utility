package gomacraft.utility.features.vanilla_server_join;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.inventory.RecipeBookType;
import net.neoforged.fml.common.asm.enumextension.ExtensionInfo;
import net.neoforged.fml.common.asm.enumextension.NetworkedEnum;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.Test;

/**
 * NeoForge でないサーバから来たレシピ帳の設定を、素の種類の分だけ読むこと(vanilla_server_join、#155)。
 *
 * <p>残す理由: ここが黙って壊れると、Mod がレシピ帳の種類を足したパックのクライアントが、NeoForge でないサーバへ入った直後に
 * 通信の読み違いで切断され、何も赤くならない。
 *
 * <p>試験の環境では enum の拡張が効かない({@link RecipeBookType} は素の種類だけ)ので、Mod の種類が在るときの数は、拡張の情報を
 * 合成して {@link VanillaRecipeBook#vanillaTypeCount(ExtensionInfo, int)} で見る。
 */
class VanillaRecipeBookTest {
    private static final List<ResourceLocation> RECIPES = List.of(
            ResourceLocation.withDefaultNamespace("000341"), ResourceLocation.withDefaultNamespace("000342"));

    private static RegistryFriendlyByteBuf buffer(ConnectionType type) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, type);
    }

    @Test
    void connectionTypeOfBufferDecides() {
        assertTrue(VanillaRecipeBook.readsVanillaOnly(buffer(ConnectionType.OTHER)));
        // NeoForge の接続と、遊びの段の buffer でないものは、元の処理(NeoForge の読み方)
        assertFalse(VanillaRecipeBook.readsVanillaOnly(buffer(ConnectionType.NEOFORGE)));
        assertFalse(VanillaRecipeBook.readsVanillaOnly(new FriendlyByteBuf(Unpooled.buffer())));
    }

    @Test
    void vanillaCountExcludesModTypes() {
        // Mod が 8 種類を足した形: 読むのも送るのも前の 4 つだけ
        ExtensionInfo extended = new ExtensionInfo(true, 4, 12, NetworkedEnum.NetworkCheck.CLIENTBOUND);
        assertEquals(4, VanillaRecipeBook.vanillaTypeCount(extended, 12));
        assertTrue(VanillaRecipeBook.isVanillaOrdinal(3, 4));
        assertFalse(VanillaRecipeBook.isVanillaOrdinal(4, 4));
        // 拡張が無いと vanillaCount は 0 になるので、全部の数を使う
        ExtensionInfo none = new ExtensionInfo(false, 0, 0, null);
        assertEquals(4, VanillaRecipeBook.vanillaTypeCount(none, 4));
        // 実物の種類(試験の環境では全部が素の種類)は、全部を送ってよい
        for (RecipeBookType type : RecipeBookType.values()) {
            assertTrue(VanillaRecipeBook.isVanillaType(type));
        }
    }

    @Test
    void readsVanillaShapeToTheEnd() {
        // 素のサーバの形: 素の種類ごとに真偽 2 つ(開いている・絞る)、続いてレシピの名前のリスト
        RegistryFriendlyByteBuf buf = buffer(ConnectionType.OTHER);
        int vanilla = VanillaRecipeBook.vanillaTypeCount();
        for (int i = 0; i < vanilla; i++) {
            buf.writeBoolean(i % 2 == 0);
            buf.writeBoolean(i == 1);
        }
        buf.writeCollection(RECIPES, FriendlyByteBuf::writeResourceLocation);

        RecipeBookSettings settings = VanillaRecipeBook.read(buf);

        assertEquals(RECIPES, buf.readList(FriendlyByteBuf::readResourceLocation));
        assertEquals(0, buf.readableBytes());
        assertTrue(settings.isOpen(RecipeBookType.CRAFTING));
        assertFalse(settings.isOpen(RecipeBookType.FURNACE));
        assertTrue(settings.isFiltering(RecipeBookType.FURNACE));
        assertFalse(settings.isFiltering(RecipeBookType.SMOKER));
    }
}
