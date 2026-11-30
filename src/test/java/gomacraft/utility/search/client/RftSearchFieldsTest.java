package gomacraft.utility.search.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;

/**
 * スキャナーの検索欄を reflection で読む欄({@link RftSearchTerminal})が、組み立ての版の RFTools Storage の jar に在ること
 * (#132)。mixin の accessor なら {@code MixinTargetsTest} が見るが、検索の 3 つの機能は mixin を持たないので、ここで代わりに
 * 見る(版を上げて欄が消えたら、ゲームの中で黙って FAILED になる前にここで落とす)。画面のクラスは試験の中では読み込まない
 * ので、{@code MixinTargetsTest} と同じくクラスの中身を ASM で読む。
 */
class RftSearchFieldsTest {
    private static ClassNode read(String internalName) throws Exception {
        try (InputStream in = RftSearchFieldsTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, internalName + " が無い");
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_CODE);
            return node;
        }
    }

    private static String fieldDesc(ClassNode node, String name) {
        for (FieldNode field : node.fields) {
            if (field.name.equals(name)) {
                return field.desc;
            }
        }
        return null;
    }

    @Test
    void searchFieldExistsWithTheExpectedType() throws Exception {
        assertEquals("Lmcjty/lib/gui/widgets/TextField;",
                fieldDesc(read("mcjty/rftoolsstorage/modules/scanner/client/GuiStorageScanner"),
                        RftSearchTerminal.SEARCH_FIELD));
    }
}
