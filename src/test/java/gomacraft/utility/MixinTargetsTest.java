package gomacraft.utility;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * mixin の当て先が、組み立ての版の Mod(gradle.properties の版)に在るかを、class ファイルを ASM で読んで確かめる。
 *
 * <p>クライアントの画面に当てる機能は、起動の自己検査(gametest のサーバ)では当たるかを見られない(サーバに当て先の
 * クラスが無い)。本当に当たったかは、配布側のクライアントの起動の検証が、起動時の 1 行の FAILED で見る。
 * ここはその手前で、版を上げたときに当て先が消えたことを CI で先に知るためのもの。
 *
 * <p>見るもの: 当て先のクラス、injector の {@code method}(名前と、書いてあれば descriptor)、{@code @At} の
 * INVOKE・FIELD の当て先がそのメソッドの中に在ること、{@code @Shadow}・{@code @Accessor} の field とメソッド。
 * {@code @At} に {@code ordinal = N} があれば、INVOKE・FIELD・RETURN の当たりがそのメソッドの中に N + 1 回以上あること
 * (#131。足りないと Mixin は当て損ねるか、別の当たりに当たる)。FIELD に {@code opcode} があれば、その命令だけを数える。
 * ⚠ {@code @Slice} で範囲を絞った当たりは、メソッド全体で数える(絞った範囲の数より多いので、見逃しはあっても誤って
 * 落とすことは無い。今の mixin に {@code @Slice} と {@code ordinal} を一緒に使うものは無い)。
 * ⚠ 知らない {@code @At} の種類・知らない注釈の形は落とす(黙って見ないことにしない)。
 */
class MixinTargetsTest {
    private static final String MIXIN = "Lorg/spongepowered/asm/mixin/Mixin;";
    private static final String SHADOW = "Lorg/spongepowered/asm/mixin/Shadow;";
    private static final String ACCESSOR = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    private static final String INVOKER = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
    private static final String WRAP_METHOD = "Lcom/llamalad7/mixinextras/injector/wrapmethod/WrapMethod;";
    private static final String INJECT = "Lorg/spongepowered/asm/mixin/injection/Inject;";
    private static final String CALLBACK_INFO = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";
    private static final String CALLBACK_INFO_RETURNABLE =
            "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;";

    @Test
    void everyTargetExistsInTheBuildVersions() throws Exception {
        int checked = 0;
        for (String name : mixinClasses()) {
            String feature = gomacraft.utility.mixinsupport.GomacraftMixinPlugin.featureOf(name);
            // わざと壊した機能(自己検査のため)は、当て先が無いのが正しい
            if (Features.SELFTEST_FEATURES.contains(feature)) {
                continue;
            }
            // 開発用の機能(長時間の確かめの保持)の当て先は、組み立ての依存に無い(mc-runtime-test は Maven に無い)。
            // 当たったかは、配布側の箱が保持の 1 行で見る
            if (Features.DEV_FEATURES.contains(feature)) {
                continue;
            }
            ClassNode mixin = read(name.replace('.', '/'));
            assertNotNull(mixin, "mixin の class が無い: " + name);
            List<String> targets = targets(mixin);
            assertTrue(!targets.isEmpty(), name + ": @Mixin の当て先を読めない");
            for (String target : targets) {
                ClassNode node = read(target);
                assertNotNull(node, name + ": 当て先のクラスが無い: " + target);
                checkMembers(name, mixin, node);
                checked++;
            }
        }
        assertTrue(checked > 0, "確かめた当て先が 0(一覧を読めていない)");
    }

    private static void checkMembers(String name, ClassNode mixin, ClassNode target) {
        for (FieldNode field : mixin.fields) {
            if (has(field.visibleAnnotations, SHADOW) || has(field.invisibleAnnotations, SHADOW)) {
                assertTrue(target.fields.stream().anyMatch(f -> f.name.equals(field.name) && f.desc.equals(field.desc)),
                        name + ": @Shadow の field " + field.name + " が " + target.name + " に無い");
            }
        }
        for (MethodNode method : mixin.methods) {
            for (AnnotationNode a : annotations(method)) {
                String where = name + "#" + method.name;
                if (a.desc.equals(SHADOW)) {
                    assertTrue(target.methods.stream().anyMatch(m -> m.name.equals(method.name) && m.desc.equals(method.desc)),
                            where + ": @Shadow のメソッドが " + target.name + " に無い");
                } else if (a.desc.equals(ACCESSOR)) {
                    String fieldName = (String) value(a, "value");
                    assertNotNull(fieldName, where + ": @Accessor に field の名前を書く(名前からの推測に頼らない)");
                    // 読む口は返す型、書く口(戻りが void で引数 1 つ)は引数の型が field の型
                    Type[] args = Type.getArgumentTypes(method.desc);
                    Type returned = Type.getReturnType(method.desc);
                    Type type = returned.getSort() == Type.VOID && args.length == 1 ? args[0] : returned;
                    assertTrue(target.fields.stream().anyMatch(f -> f.name.equals(fieldName) && f.desc.equals(type.getDescriptor())),
                            where + ": @Accessor の field " + fieldName + " が " + target.name + " に無い");
                } else if (a.desc.equals(INVOKER)) {
                    String methodName = (String) value(a, "value");
                    assertNotNull(methodName, where + ": @Invoker にメソッドの名前を書く");
                    assertTrue(target.methods.stream().anyMatch(m -> m.name.equals(methodName) && m.desc.equals(method.desc)),
                            where + ": @Invoker のメソッド " + methodName + " が " + target.name + " に無い");
                } else if (MixinContractTest.isInjector(a.desc)) {
                    checkInjector(where, a, method, target);
                }
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void checkInjector(String where, AnnotationNode injector, MethodNode handler, ClassNode target) {
        List<String> selectors = (List<String>) value(injector, "method");
        assertNotNull(selectors, where + ": injector に method が無い");
        List<AnnotationNode> ats = new ArrayList<>();
        Object at = value(injector, "at");
        if (at instanceof AnnotationNode node) {
            ats.add(node);
        } else if (at instanceof List<?> list) {
            for (Object o : list) {
                ats.add((AnnotationNode) o);
            }
        } else if (at == null && injector.desc.equals(WRAP_METHOD)) {
            // MixinExtras の @WrapMethod はメソッドごと包むので @At を持たない(当て先のメソッドだけを見る)
        } else {
            fail(where + ": @At を読めない");
        }
        for (String selector : selectors) {
            int paren = selector.indexOf('(');
            String methodName = paren < 0 ? selector : selector.substring(0, paren);
            String desc = paren < 0 ? null : selector.substring(paren);
            List<MethodNode> found = target.methods.stream()
                    .filter(m -> m.name.equals(methodName) && (desc == null || m.desc.equals(desc)))
                    .toList();
            assertTrue(!found.isEmpty(), where + ": 当て先のメソッド " + selector + " が " + target.name + " に無い");
            if (injector.desc.equals(INJECT)) {
                checkCallbackInfo(where, selector, handler, found);
            }
            for (AnnotationNode a : ats) {
                String kind = (String) value(a, "value");
                String atTarget = (String) value(a, "target");
                Integer opcode = (Integer) value(a, "opcode");
                // ordinal は当て先のメソッドの中で何番目(0 から)の当たりに当てるか(書いていなければ全部)
                Integer ordinal = (Integer) value(a, "ordinal");
                int needed = ordinal == null || ordinal < 0 ? 1 : ordinal + 1;
                String nth = ordinal == null || ordinal < 0 ? "" : "(ordinal = " + ordinal + " なので " + needed + " 回以上)";
                switch (kind) {
                    case "HEAD", "TAIL" -> {
                    }
                    case "RETURN" -> {
                        if (ordinal != null && ordinal >= 0) {
                            assertTrue(found.stream().anyMatch(m -> returns(m) >= needed),
                                    where + ": " + selector + " の中に return が足りない" + nth);
                        }
                    }
                    case "INVOKE" -> assertTrue(found.stream().anyMatch(m -> calls(m, atTarget) >= needed),
                            where + ": " + selector + " の中に呼び出し " + atTarget + " が無い" + nth);
                    case "FIELD" -> assertTrue(found.stream().anyMatch(m -> touches(m, atTarget, opcode) >= needed),
                            where + ": " + selector + " の中に field " + atTarget
                                    + (opcode == null ? "" : "(opcode " + opcode + ")") + " が無い" + nth);
                    default -> fail(where + ": この試験が知らない @At の種類 " + kind + "(ここに見方を足す)");
                }
            }
        }
    }

    /**
     * {@code @Inject} の受け手の型が、当て先の戻り値に合うこと。値を返す当て先には {@code CallbackInfoReturnable}、
     * 返さない当て先には {@code CallbackInfo}。⚠ 合わなければ、Mixin は当て先のクラスを読み込んだ時点で
     * InvalidInjectionException(「CallbackInfoReturnable is required!」など)を投げ、同じクラスに当てるほかの機能まで
     * 当たらない。クライアントの mixin は起動の自己検査(サーバ)では読まれないので、ここで先に落とす(#19 のレビュー)。
     */
    static void checkCallbackInfo(String where, String selector, MethodNode handler, List<MethodNode> found) {
        List<String> params = new ArrayList<>();
        for (Type type : Type.getArgumentTypes(handler.desc)) {
            params.add(type.getDescriptor());
        }
        for (MethodNode m : found) {
            boolean returnsValue = Type.getReturnType(m.desc).getSort() != Type.VOID;
            String expected = returnsValue ? CALLBACK_INFO_RETURNABLE : CALLBACK_INFO;
            String wrong = returnsValue ? CALLBACK_INFO : CALLBACK_INFO_RETURNABLE;
            assertTrue(params.contains(expected) && !params.contains(wrong),
                    where + ": " + selector + m.desc + " は" + (returnsValue ? "値を返す" : "値を返さない")
                            + "ので、受け手は " + expected + " を受ける(" + handler.desc + ")");
        }
    }

    /** メソッドの中の、その呼び出しの数(Mixin の INVOKE の ordinal はこの順で数える)。 */
    static int calls(MethodNode method, String target) {
        int n = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call
                    && target.equals("L" + call.owner + ";" + call.name + call.desc)) {
                n++;
            }
        }
        return n;
    }

    /** メソッドの中の、その field への触れの数({@code opcode} を書いていれば、その命令だけを数える)。 */
    static int touches(MethodNode method, String target, Integer opcode) {
        int n = 0;
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof FieldInsnNode f && target.equals("L" + f.owner + ";" + f.name + ":" + f.desc)
                    && (opcode == null || opcode < 0 || f.getOpcode() == opcode)) {
                n++;
            }
        }
        return n;
    }

    /** メソッドの中の return の命令の数(RETURN の ordinal はこの順で数える)。 */
    static int returns(MethodNode method) {
        int n = 0;
        for (AbstractInsnNode insn : method.instructions) {
            int op = insn.getOpcode();
            if (op >= Opcodes.IRETURN && op <= Opcodes.RETURN) {
                n++;
            }
        }
        return n;
    }

    private static List<String> targets(ClassNode mixin) {
        List<String> out = new ArrayList<>();
        for (AnnotationNode a : annotations(mixin)) {
            if (!a.desc.equals(MIXIN)) {
                continue;
            }
            Object value = value(a, "value");
            if (value instanceof List<?> types) {
                for (Object t : types) {
                    out.add(((Type) t).getInternalName());
                }
            }
            Object names = value(a, "targets");
            if (names instanceof List<?> list) {
                for (Object n : list) {
                    out.add(((String) n).replace('.', '/'));
                }
            }
        }
        return out;
    }

    private static List<String> mixinClasses() throws IOException {
        JsonObject config;
        try (InputStream in = MixinTargetsTest.class.getClassLoader().getResourceAsStream("gomacraft_utility.mixins.json")) {
            assertNotNull(in, "mixin の設定が無い");
            config = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
        String pkg = config.get("package").getAsString() + ".";
        List<String> names = new ArrayList<>();
        for (String list : List.of("mixins", "client", "server")) {
            JsonArray array = config.has(list) ? config.getAsJsonArray(list) : new JsonArray();
            for (JsonElement e : array) {
                names.add(pkg + e.getAsString());
            }
        }
        return names;
    }

    private static ClassNode read(String internalName) {
        try (InputStream in = MixinTargetsTest.class.getClassLoader().getResourceAsStream(internalName + ".class")) {
            if (in == null) {
                return null;
            }
            ClassNode node = new ClassNode();
            new ClassReader(in).accept(node, 0);
            return node;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<AnnotationNode> annotations(ClassNode node) {
        List<AnnotationNode> out = new ArrayList<>();
        if (node.visibleAnnotations != null) {
            out.addAll(node.visibleAnnotations);
        }
        if (node.invisibleAnnotations != null) {
            out.addAll(node.invisibleAnnotations);
        }
        return out;
    }

    private static List<AnnotationNode> annotations(MethodNode node) {
        List<AnnotationNode> out = new ArrayList<>();
        if (node.visibleAnnotations != null) {
            out.addAll(node.visibleAnnotations);
        }
        if (node.invisibleAnnotations != null) {
            out.addAll(node.invisibleAnnotations);
        }
        return out;
    }

    private static boolean has(List<AnnotationNode> list, String desc) {
        return list != null && list.stream().anyMatch(a -> a.desc.equals(desc));
    }

    private static Object value(AnnotationNode annotation, String key) {
        if (annotation.values == null) {
            return null;
        }
        for (int i = 0; i + 1 < annotation.values.size(); i += 2) {
            if (key.equals(annotation.values.get(i))) {
                return annotation.values.get(i + 1);
            }
        }
        return null;
    }
}
