package org.fogofwarlabs.sc4j.engine.client.lwjgl.windows;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.fogofwarlabs.sc4j.engine.client.host.HostTickClock;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;

/**
 * Reads the Windows uptime clock through {@code GetTickCount} of {@code kernel32.dll}, and on x64 also from the shared user data, the read-only
 * page that Windows maps at one address into every process.
 */
@ApiStatus.Internal
public final class WindowsHostTickClock implements HostTickClock {
    private static final @NotNull String KERNEL_LIBRARY = "kernel32.dll";
    private static final @NotNull String GET_TICK_COUNT_FUNCTION = "GetTickCount";

    private static final @NotNull String ARCHITECTURE_PROPERTY = "os.arch";
    private static final @NotNull String X64_ARCHITECTURE = "amd64";

    private static final long SHARED_USER_DATA_ADDRESS = 0x7FFE0000L;
    private static final int SHARED_USER_DATA_BYTE_SIZE = 0x328;

    /**
     * The offsets of the timer interrupt count and of its fixed-point milliseconds multiplier in the shared user data.
     */
    private static final int TICK_COUNT_OFFSET = 0x320;
    private static final int TICK_MULTIPLIER_OFFSET = 4;
    /**
     * The fraction bits of the multiplier.
     */
    private static final int TICK_MULTIPLIER_SHIFT = 24;

    /**
     * Creates a {@link WindowsHostTickClock} instance on Windows.
     *
     * @return the created {@link WindowsHostTickClock} instance, or {@code null} on another platform, without {@code GetTickCount} or without native access
     */
    @SuppressWarnings("restricted")
    public static @Nullable WindowsHostTickClock create() {
        if (!OperatingSystemUtils.isCurrentSystemWindows()) {
            return null;
        }

        try {
            MemorySegment function = SymbolLookup.libraryLookup(KERNEL_LIBRARY, Arena.global()).find(GET_TICK_COUNT_FUNCTION).orElse(null);

            if (function == null) {
                return null;
            }

            MemorySegment userData = null;

            if (X64_ARCHITECTURE.equals(System.getProperty(ARCHITECTURE_PROPERTY))) {
                userData = MemorySegment.ofAddress(SHARED_USER_DATA_ADDRESS).reinterpret(SHARED_USER_DATA_BYTE_SIZE).asReadOnly();
            }

            return new WindowsHostTickClock(Linker.nativeLinker().downcallHandle(function, FunctionDescriptor.of(ValueLayout.JAVA_INT)), userData);
        } catch (IllegalArgumentException | IllegalCallerException exception) {
            return null;
        }
    }


    private final @NotNull MethodHandle tickCount;
    private final @Nullable MemorySegment userData;

    /**
     * Creates a {@link WindowsHostTickClock} instance.
     *
     * @param tickCount the bound {@code GetTickCount} function
     * @param userData  the shared user data, or {@code null} on another processor than x64
     */
    private WindowsHostTickClock(@NotNull MethodHandle tickCount, @Nullable MemorySegment userData) {
        this.tickCount = tickCount;
        this.userData  = userData;
    }

    /**
     * Reads the tick counter.
     *
     * @return the milliseconds counter, wrapping at {@code 2^32}
     * @throws IllegalStateException if the platform call fails
     */
    @Override
    public int readTicks() {
        try {
            return (int) this.tickCount.invokeExact();
        } catch (Throwable exception) {
            throw Exceptions.newIllegalStateException(exception, "Windows GetTickCount invocation failed.");
        }
    }

    /**
     * Reads how far the tick counter is ahead of an earlier reading of the same clock: the tick count of the shared user data on x64, otherwise
     * one taken just before.
     *
     * @return the wrapped 32-bit difference in milliseconds, usually {@code 0}
     * @throws IllegalStateException if the platform call fails
     */
    @Override
    public int readElapsedTicks() {
        if (this.userData == null) {
            return HostTickClock.super.readElapsedTicks();
        }

        long multiplier = Integer.toUnsignedLong(this.userData.get(ValueLayout.JAVA_INT, TICK_MULTIPLIER_OFFSET));
        int earlier = (int) (this.userData.get(ValueLayout.JAVA_LONG, TICK_COUNT_OFFSET) * multiplier >>> TICK_MULTIPLIER_SHIFT);

        return this.readTicks() - earlier;
    }
}
