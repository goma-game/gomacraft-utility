package gomacraft.utility.features.vanilla_server_join;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.RecipeBookSettings;
import net.minecraft.world.inventory.RecipeBookType;
import net.neoforged.neoforge.network.connection.ConnectionType;
import org.junit.jupiter.api.Test;

/**
 * NeoForge でないサーバから来たレシピ帳の設定を、素の種類の分だけ読むこと(vanilla_server_join、#155)。
 *
 * <p>残す理由: ここが黙って壊れると、Mod がレシピ帳の種類を足したパックのクライアントが、NeoForge でないサーバへ入った直後に
 * 通信の読み違いで切断され、何も赤くならない。
 *
 * <p>試験の環境では enum の拡張が効かない({@link RecipeBookType} は素の種類だけ)ので、Mod の種類が在るときの読み方は、
 * 種類の型によらない {@link VanillaRecipeBook#typesToRead} と合成の種類で見る。
 */
class VanillaRecipeBookTest {
    /** 合成の種類: 前の 4 つが素の種類、後ろの 2 つが Mod の足した種類。 */
    enum Kind { CRAFTING, FURNACE, BLAST_FURNACE, SMOKER, MOD_A, MOD_B }

    private static final int VANILLA = 4;
    private static final List<ResourceLocation> RECIPES = List.of(
            ResourceLocation.withDefaultNamespace("000341"), ResourceLocation.withDefaultNamespace("000342"));

    private static RegistryFriendlyByteBuf buffer(ConnectionType type) {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY, type);
    }

    /** 素のサーバの形: 素の種類ごとに真偽 2 つ(開いている・絞る)、続いてレシピの名前のリスト。 */
    private static void writeVanillaShape(FriendlyByteBuf buf) {
        for (int i = 0; i < VANILLA; i++) {
            buf.writeBoolean(i % 2 == 0);
            buf.writeBoolean(i == 1);
        }
        buf.writeCollection(RECIPES, FriendlyByteBuf::writeResourceLocation);
    }

    @Test
    void connectionTypeOfBufferDecides() {
        assertTrue(VanillaRecipeBook.isVanillaConnection(buffer(ConnectionType.OTHER)));
        // NeoForge の接続と、接続の種類を持たない buffer では今までどおり(NeoForge の読み方)
        assertFalse(VanillaRecipeBook.isVanillaConnection(buffer(ConnectionType.NEOFORGE)));
        assertFalse(VanillaRecipeBook.isVanillaConnection(new FriendlyByteBuf(Unpooled.buffer())));
    }

    @Test
    void readsVanillaShapeToTheEnd() {
        RegistryFriendlyByteBuf buf = buffer(ConnectionType.OTHER);
        writeVanillaShape(buf);

        RecipeBookSettings settings = VanillaRecipeBook.read(buf);

        assertEquals(RECIPES, buf.readList(FriendlyByteBuf::readResourceLocation));
        assertEquals(0, buf.readableBytes());
        assertTrue(settings.isOpen(RecipeBookType.CRAFTING));
        assertFalse(settings.isOpen(RecipeBookType.FURNACE));
        assertTrue(settings.isFiltering(RecipeBookType.FURNACE));
        assertFalse(settings.isFiltering(RecipeBookType.SMOKER));
    }

    @Test
    void readsOnlyVanillaTypesWhenModsAddTypes() {
        Kind[] read = VanillaRecipeBook.typesToRead(Kind.values(), VANILLA);
        assertArrayEquals(new Kind[] {Kind.CRAFTING, Kind.FURNACE, Kind.BLAST_FURNACE, Kind.SMOKER}, read);

        // 素の種類の分だけ読めば、後ろのリストを読み切れる
        RegistryFriendlyByteBuf buf = buffer(ConnectionType.OTHER);
        writeVanillaShape(buf);
        skipSettings(buf, read.length);
        assertEquals(RECIPES, buf.readList(FriendlyByteBuf::readResourceLocation));
        assertEquals(0, buf.readableBytes());

        // Mod の種類まで読むと(直す前の形)、後ろのリストの読みがずれる
        RegistryFriendlyByteBuf all = buffer(ConnectionType.OTHER);
        writeVanillaShape(all);
        skipSettings(all, Kind.values().length);
        assertNotEquals(RECIPES.size(), all.readVarInt());
    }

    private static void skipSettings(FriendlyByteBuf buf, int types) {
        for (int i = 0; i < types; i++) {
            buf.readBoolean();
            buf.readBoolean();
        }
    }
}
