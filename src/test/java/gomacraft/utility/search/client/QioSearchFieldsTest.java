package gomacraft.utility.search.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.InputStream;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;

/**
 * QIO の検索欄を reflection で読む欄({@link QioSearchTerminal})が、組み立ての版の Mekanism の jar に在ること。mixin の
 * accessor なら {@code MixinTargetsTest} が見るが、中の欄の型(package-private の {@code ClearingEditBox})を名指せないので
 * accessor にできない。ここで代わりに見る(版を上げて欄が消えたら、ゲームの中で黙って FAILED になる前にここで落とす)。
 * 画面のクラスは試験の中では読み込めない(Mekanism はアクセスの変換が前提)ので、{@code MixinTargetsTest} と同じく
 * クラスの中身を ASM で読む。
 */
class QioSearchFieldsTest {
    private static ClassNode read(String internalName) throws Exception {
        try (InputStream in = QioSearchFieldsTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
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

    private static boolean extendsClass(String internalName, String ancestor) throws Exception {
        for (String c = internalName; c != null; ) {
            if (c.equals(ancestor)) {
                return true;
            }
            if (c.startsWith("java/")) {
                return false;
            }
            c = read(c).superName;
        }
        return false;
    }

    @Test
    void searchFieldsExistWithTheExpectedTypes() throws Exception {
        assertEquals("Lmekanism/client/gui/element/text/GuiTextField;",
                fieldDesc(read("mekanism/client/gui/qio/GuiQIOItemViewer"), QioSearchTerminal.SEARCH_FIELD));
        String inner = fieldDesc(read("mekanism/client/gui/element/text/GuiTextField"), QioSearchTerminal.TEXT_FIELD);
        assertNotNull(inner, "GuiTextField に " + QioSearchTerminal.TEXT_FIELD + " が無い");
        String innerName = inner.substring(1, inner.length() - 1);
        assertEquals(true, extendsClass(innerName, "net/minecraft/client/gui/components/EditBox"),
                "中の欄が EditBox の子でない: " + innerName);
    }
}
