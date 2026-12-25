package gomacraft.utility.features.screenshot_clipboard;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Windows のクリップボードに画像を入れる。Minecraft に依らない。Windows の API を {@code java.lang.foreign} で直接呼ぶ。
 *
 * <p>⚠ ゲームを落とさないための決まり:
 * <ul>
 *   <li>渡す物は、クリップボードを開く前に全部作る(開いている間は、入れるだけ)。</li>
 *   <li>開けたら、必ず同じスレッドで閉じる。</li>
 *   <li>自分の見えない窓で開き、閉じたらすぐ消す。窓なしで開くと、ほかの窓なしの相手と区別されず、途中で閉じられる。残すと、
 *       次にクリップボードを使うアプリが、知らせに答えないこの窓を待つ。</li>
 *   <li>メモリの持ち主: {@code SetClipboardData} が成功した物は Windows の物になる(触らない・解放しない)。それ以外は、
 *       どの道を通っても 1 度だけ解放する。</li>
 *   <li>API の失敗は全部、戻り値で受ける(例外にも、異常終了にもしない)。</li>
 * </ul>
 */
public final class WindowsClipboard {
    /** 結果。 */
    public enum Result {
        DONE,
        /** 途中で要らなくなった(次の 1 枚が来た)。 */
        SKIPPED,
        /** ほかのアプリが使っていて、開けなかった。 */
        BUSY,
        /** 開けたが、1 つも入れられなかった。 */
        REFUSED,
        /** 渡すメモリを取れなかった。 */
        NO_MEMORY
    }

    private static final int CF_DIB = 8;
    private static final int GMEM_MOVEABLE = 2;
    private static final MemorySegment HWND_MESSAGE = MemorySegment.ofAddress(-3);
    private static final int TRIES = 10;
    private static final long WAIT_MS = 50;

    /** BOOL と UINT は int、HANDLE は address、SIZE_T は long(64 bit の Windows だけを相手にする)。 */
    private static final ValueLayout INT = ValueLayout.JAVA_INT;
    private static final ValueLayout HANDLE = ValueLayout.ADDRESS;

    private final MethodHandle createWindow;
    private final MethodHandle destroyWindow;
    private final MethodHandle openClipboard;
    private final MethodHandle emptyClipboard;
    private final MethodHandle setClipboardData;
    private final MethodHandle closeClipboard;
    private final MethodHandle globalAlloc;
    private final MethodHandle globalLock;
    private final MethodHandle globalUnlock;
    private final MethodHandle globalFree;
    /** 登録名「PNG」の番号(0 なら登録できなかった。DIB だけを入れる)。 */
    private final int png;

    /** 入れる物 1 つ。{@code memory} は、入れるのに成功するまでこちらの物。 */
    private record Item(int format, MemorySegment memory) {
    }

    /** API を引く。引けなければ例外(起動時に、この機能だけが止まる)。 */
    public WindowsClipboard() {
        SymbolLookup user32 = SymbolLookup.libraryLookup("user32.dll", Arena.global());
        SymbolLookup kernel32 = SymbolLookup.libraryLookup("kernel32.dll", Arena.global());
        createWindow = link(user32, "CreateWindowExW", HANDLE, INT, HANDLE, HANDLE, INT, INT, INT, INT, INT, HANDLE, HANDLE,
                HANDLE, HANDLE);
        destroyWindow = link(user32, "DestroyWindow", INT, HANDLE);
        openClipboard = link(user32, "OpenClipboard", INT, HANDLE);
        emptyClipboard = link(user32, "EmptyClipboard", INT);
        setClipboardData = link(user32, "SetClipboardData", HANDLE, INT, HANDLE);
        closeClipboard = link(user32, "CloseClipboard", INT);
        globalAlloc = link(kernel32, "GlobalAlloc", HANDLE, INT, ValueLayout.JAVA_LONG);
        globalLock = link(kernel32, "GlobalLock", HANDLE, HANDLE);
        globalUnlock = link(kernel32, "GlobalUnlock", INT, HANDLE);
        globalFree = link(kernel32, "GlobalFree", HANDLE, HANDLE);
        MethodHandle register = link(user32, "RegisterClipboardFormatW", INT, HANDLE);
        try (Arena arena = Arena.ofConfined()) {
            png = (int) register.invokeExact(arena.allocateFrom("PNG", StandardCharsets.UTF_16LE));
        } catch (Throwable t) {
            throw new IllegalStateException("RegisterClipboardFormatW", t);
        }
    }

    private static MethodHandle link(SymbolLookup library, String name, MemoryLayout result, MemoryLayout... arguments) {
        return Linker.nativeLinker().downcallHandle(library.findOrThrow(name), FunctionDescriptor.of(result, arguments));
    }

    /**
     * 画像を入れる。前の中身は消える(開けなかったときは、前の中身のまま)。ほかのアプリが使っている間は少し待って試し直すので、
     * 描画のスレッドでは呼ばない。
     *
     * @param dib   {@link Dib} の形
     * @param png   PNG のファイルの中身
     * @param stale もう要らなくなったか(待っている間に問う)
     */
    public Result put(byte[] dib, byte[] png, BooleanSupplier stale) throws InterruptedException {
        List<Item> mine = new ArrayList<>();
        try {
            // 先に入れた形を先に見る相手がいるので、くずれの無い PNG を先に
            if (this.png == 0 || add(mine, this.png, png)) {
                if (add(mine, CF_DIB, dib)) {
                    MemorySegment window = createWindow();
                    try {
                        return put(window, mine, stale);
                    } finally {
                        if (window.address() != 0) {
                            call(destroyWindow, window);
                        }
                    }
                }
            }
            return Result.NO_MEMORY;
        } finally {
            // 渡した物は、もう mine に無い
            mine.forEach(this::free);
        }
    }

    private Result put(MemorySegment window, List<Item> mine, BooleanSupplier stale) throws InterruptedException {
        for (int i = 0; !call(openClipboard, window); i++) {
            if (i + 1 >= TRIES) {
                return Result.BUSY;
            }
            Thread.sleep(WAIT_MS);
            if (stale.getAsBoolean()) {
                return Result.SKIPPED;
            }
        }
        try {
            if (!call(emptyClipboard)) {
                return Result.REFUSED;
            }
            boolean any = false;
            while (!mine.isEmpty()) {
                // ⚠ 渡す前に手元から外す(渡した後で何が起きても、Windows の物を解放しない)
                Item item = mine.removeFirst();
                if (give(item)) {
                    any = true;
                } else {
                    free(item);
                }
            }
            return any ? Result.DONE : Result.REFUSED;
        } finally {
            call(closeClipboard);
        }
    }

    /** 渡すメモリを作って {@code data} を写す。取れなければ false(作りかけは残さない)。 */
    private boolean add(List<Item> mine, int format, byte[] data) {
        MemorySegment memory;
        try {
            memory = (MemorySegment) globalAlloc.invokeExact(GMEM_MOVEABLE, (long) data.length);
        } catch (Throwable t) {
            throw new IllegalStateException("GlobalAlloc", t);
        }
        if (memory.address() == 0) {
            return false;
        }
        mine.add(new Item(format, memory));
        MemorySegment start = address(globalLock, memory);
        if (start.address() == 0) {
            return false;
        }
        MemorySegment.copy(data, 0, start.reinterpret(data.length), ValueLayout.JAVA_BYTE, 0, data.length);
        call(globalUnlock, memory);
        return true;
    }

    /** 画面にも一覧にも出ない窓(HWND_MESSAGE の子)。作れなければ NULL で、そのまま窓なしで開く。 */
    private MemorySegment createWindow() {
        try (Arena arena = Arena.ofConfined()) {
            return (MemorySegment) createWindow.invokeExact(0, arena.allocateFrom("STATIC", StandardCharsets.UTF_16LE),
                    MemorySegment.NULL, 0, 0, 0, 0, 0, HWND_MESSAGE, MemorySegment.NULL, MemorySegment.NULL,
                    MemorySegment.NULL);
        } catch (Throwable t) {
            throw new IllegalStateException("CreateWindowExW", t);
        }
    }

    /** 入れる。成功したら、メモリは Windows の物になる。 */
    private boolean give(Item item) {
        try {
            return ((MemorySegment) setClipboardData.invokeExact(item.format(), item.memory())).address() != 0;
        } catch (Throwable t) {
            throw new IllegalStateException("SetClipboardData", t);
        }
    }

    private void free(Item item) {
        address(globalFree, item.memory());
    }

    private static boolean call(MethodHandle handle) {
        try {
            return (int) handle.invokeExact() != 0;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static boolean call(MethodHandle handle, MemorySegment argument) {
        try {
            return (int) handle.invokeExact(argument) != 0;
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }

    private static MemorySegment address(MethodHandle handle, MemorySegment memory) {
        try {
            return (MemorySegment) handle.invokeExact(memory);
        } catch (Throwable t) {
            throw new IllegalStateException(t);
        }
    }
}
