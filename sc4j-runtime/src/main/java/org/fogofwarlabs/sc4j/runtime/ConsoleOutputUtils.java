package org.fogofwarlabs.sc4j.runtime;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.NotNull;

import java.io.Console;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Sets the standard output and error of the process to UTF-8 on Windows, to a console as to a file or another process, and restores a changed
 * console code page at shutdown. The other systems keep their streams.
 */
final class ConsoleOutputUtils {
    /**
     * The UTF-8 code page.
     */
    private static final int UTF8_CODE_PAGE = 65001;
    /**
     * The system library of the console code-page functions.
     */
    private static final @NotNull String KERNEL_LIBRARY = "kernel32";
    /**
     * The function that reads the console output code page.
     */
    private static final @NotNull String GET_CODE_PAGE_FUNCTION = "GetConsoleOutputCP";
    /**
     * The function that sets the console output code page.
     */
    private static final @NotNull String SET_CODE_PAGE_FUNCTION = "SetConsoleOutputCP";
    /**
     * The name of the shutdown thread that restores the previous code page.
     */
    private static final @NotNull String RESTORE_THREAD_NAME = "console-code-page";

    /**
     * Sets the standard output and error to UTF-8, unless the console cannot show it.
     */
    static void install() {
        if (!OperatingSystemUtils.isCurrentSystemWindows()) {
            return;
        }

        Console console = System.console();

        if (console != null && console.isTerminal() && !useUtf8CodePage()) {
            return;
        }

        System.setOut(new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8));
        System.setErr(new PrintStream(new FileOutputStream(FileDescriptor.err), true, StandardCharsets.UTF_8));
    }

    /**
     * Sets the code page of the console output to UTF-8 and restores the previous one at shutdown. Native access must be enabled for this module
     * to bind the system's code page functions.
     *
     * @return {@code true} if the console output code page is UTF-8, either already or after a successful switch, {@code false} otherwise
     */
    @SuppressWarnings("restricted")
    private static boolean useUtf8CodePage() {
        try {
            Linker linker = Linker.nativeLinker();
            SymbolLookup kernel = SymbolLookup.libraryLookup(KERNEL_LIBRARY, Arena.global());
            Optional<MemorySegment> getterSymbol = kernel.find(GET_CODE_PAGE_FUNCTION);
            Optional<MemorySegment> setterSymbol = kernel.find(SET_CODE_PAGE_FUNCTION);

            if (getterSymbol.isEmpty() || setterSymbol.isEmpty()) {
                return false;
            }

            MethodHandle codePageGetter = linker.downcallHandle(getterSymbol.get(), FunctionDescriptor.of(ValueLayout.JAVA_INT));
            MethodHandle codePageSetter = linker.downcallHandle(setterSymbol.get(),
                                                                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
            int previous = (int) codePageGetter.invokeExact();

            if (previous == UTF8_CODE_PAGE) {
                return true;
            }

            if ((int) codePageSetter.invokeExact(UTF8_CODE_PAGE) == 0) {
                return false;
            }

            if (previous != 0) {
                Runtime.getRuntime().addShutdownHook(new Thread(() -> restore(codePageSetter, previous), RESTORE_THREAD_NAME));
            }

            return true;
        } catch (Throwable exception) {
            return false;
        }
    }

    /**
     * Restores the console code page after flushing the standard streams; a failure is ignored.
     *
     * @param codePageSetter the bound code-page setter
     * @param codePage       the code page to restore
     */
    private static void restore(@NotNull MethodHandle codePageSetter, int codePage) {
        System.out.flush();
        System.err.flush();

        try {
            int ignored = (int) codePageSetter.invokeExact(codePage);
        } catch (Throwable exception) {
            // The console is gone; nothing to restore.
        }
    }


    private ConsoleOutputUtils() {
    }
}
