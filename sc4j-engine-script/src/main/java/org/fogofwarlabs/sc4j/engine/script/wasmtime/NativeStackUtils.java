package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.util.Locale;

/**
 * Prepares the stack of a thread that runs Wasm code. On Windows it commits the stack down to near its bottom, moves the stack limit of the
 * thread information block there and puts a guard page below; on other systems it does nothing.
 */
@ApiStatus.Internal
public final class NativeStackUtils {
    /**
     * The lowest part of a thread stack that stays as it is, with the guard zones of the JVM.
     */
    private static final long BOTTOM_RESERVE = 1024L * 1024;
    private static final long PAGE_SIZE = 4096;

    private static final @NotNull String OPERATING_SYSTEM_PROPERTY = "os.name";
    private static final @NotNull String WINDOWS_PREFIX = "windows";

    /**
     * Binds the system functions on the first commit.
     */
    private static final class Kernel {
        private static final @NotNull String KERNEL_LIBRARY = "kernel32.dll";
        private static final @NotNull String NT_LIBRARY = "ntdll.dll";

        private static final int MEM_COMMIT = 0x1000;
        private static final int PAGE_READWRITE = 0x04;
        private static final int PAGE_GUARD = 0x100;

        private static final int THREAD_BASIC_INFORMATION = 0;
        private static final int THREAD_BASIC_INFORMATION_SIZE = 48;
        private static final long TEB_ADDRESS_OFFSET = 8;
        /**
         * The offsets of {@code StackBase} and {@code StackLimit} in the {@code NT_TIB} at the start of the thread environment block.
         */
        private static final long STACK_BASE_OFFSET = 0x08;
        private static final long STACK_LIMIT_OFFSET = 0x10;

        private static final @NotNull MethodHandle STACK_LIMITS;
        private static final @NotNull MethodHandle VIRTUAL_ALLOC;
        private static final @NotNull MethodHandle CURRENT_THREAD;
        private static final @NotNull MethodHandle QUERY_THREAD;

        static {
            SymbolLookup kernel = loadLibrary(KERNEL_LIBRARY);
            SymbolLookup nt = loadLibrary(NT_LIBRARY);

            STACK_LIMITS   = bindFunction(kernel, "GetCurrentThreadStackLimits", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            VIRTUAL_ALLOC  = bindFunction(kernel, "VirtualAlloc",
                                          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG,
                                                                ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
            CURRENT_THREAD = bindFunction(kernel, "GetCurrentThread", FunctionDescriptor.of(ValueLayout.ADDRESS));
            QUERY_THREAD   = bindFunction(nt, "NtQueryInformationThread", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                                                                                                ValueLayout.JAVA_INT, ValueLayout.ADDRESS,
                                                                                                ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        }

        @SuppressWarnings("restricted")
        private static @NotNull SymbolLookup loadLibrary(@NotNull String name) {
            return SymbolLookup.libraryLookup(name, Arena.global());
        }

        @SuppressWarnings("restricted")
        private static @NotNull MethodHandle bindFunction(@NotNull SymbolLookup library, @NotNull String name,
                                                          @NotNull FunctionDescriptor descriptor) {
            MemorySegment function = library.find(name).orElse(null);

            if (function == null) {
                throw Exceptions.newIllegalStateException("The system library lacks the function {0}", name);
            }

            return Linker.nativeLinker().downcallHandle(function, descriptor);
        }
    }

    /**
     * Commits the stack of the current thread on Windows down to near its bottom, with its stack limit and a guard page below; does nothing
     * on other systems or when the stack is committed that far already.
     *
     * @throws IllegalStateException if the stack cannot be committed
     */
    public static void commitCurrentThreadStack() {
        if (!System.getProperty(OPERATING_SYSTEM_PROPERTY, "").toLowerCase(Locale.ROOT).startsWith(WINDOWS_PREFIX)) {
            return;
        }

        try (Arena arena = Arena.ofConfined()) {
            MemorySegment lowOutput = arena.allocate(ValueLayout.JAVA_LONG);
            MemorySegment highOutput = arena.allocate(ValueLayout.JAVA_LONG);

            Kernel.STACK_LIMITS.invokeExact(lowOutput, highOutput);

            long bottom = lowOutput.get(ValueLayout.JAVA_LONG, 0) + BOTTOM_RESERVE;
            MemorySegment threadInfo = findThreadInformationBlock(arena);

            if (threadInfo.get(ValueLayout.JAVA_LONG, Kernel.STACK_BASE_OFFSET) != highOutput.get(ValueLayout.JAVA_LONG, 0)) {
                throw Exceptions.newIllegalStateException("The thread information block of {0} names another stack",
                                                          Thread.currentThread().getName());
            }

            long limit = threadInfo.get(ValueLayout.JAVA_LONG, Kernel.STACK_LIMIT_OFFSET);

            if (bottom >= limit) {
                return;
            }

            commitPages(bottom, limit - bottom, Kernel.PAGE_READWRITE);
            commitPages(bottom - PAGE_SIZE, PAGE_SIZE, Kernel.PAGE_READWRITE | Kernel.PAGE_GUARD);

            threadInfo.set(ValueLayout.JAVA_LONG, Kernel.STACK_LIMIT_OFFSET, bottom);
        } catch (Throwable throwable) {
            throw WasmtimeLibrary.propagate(throwable);
        }
    }

    @SuppressWarnings("restricted")
    private static @NotNull MemorySegment findThreadInformationBlock(@NotNull Arena arena) throws Throwable {
        MemorySegment information = arena.allocate(Kernel.THREAD_BASIC_INFORMATION_SIZE, Long.BYTES);
        MemorySegment thread = (MemorySegment) Kernel.CURRENT_THREAD.invokeExact();

        int status = (int) Kernel.QUERY_THREAD.invokeExact(thread, Kernel.THREAD_BASIC_INFORMATION, information, Kernel.THREAD_BASIC_INFORMATION_SIZE,
                                                           MemorySegment.NULL);

        if (status != 0) {
            throw Exceptions.newIllegalStateException("The thread information of {0} cannot be read: status {1}", Thread.currentThread().getName(),
                                                      Integer.toHexString(status));
        }

        return information.get(ValueLayout.ADDRESS, Kernel.TEB_ADDRESS_OFFSET).reinterpret(Kernel.STACK_LIMIT_OFFSET + Long.BYTES);
    }

    private static void commitPages(long address, long size, int protection) throws Throwable {
        MemorySegment committed = (MemorySegment) Kernel.VIRTUAL_ALLOC.invokeExact(MemorySegment.ofAddress(address), size, Kernel.MEM_COMMIT,
                                                                                   protection);

        if (committed.address() == 0) {
            throw Exceptions.newIllegalStateException("The stack of the thread {0} cannot be committed", Thread.currentThread().getName());
        }
    }

    private NativeStackUtils() {
    }
}
