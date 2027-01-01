package org.fogofwarlabs.sc4j.runtime;

import org.fogofwarlabs.sc4j.base.system.OperatingSystemUtils;
import org.jetbrains.annotations.NotNull;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.nio.charset.Charset;
import java.nio.charset.CharsetEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the program arguments of the process with every character on Windows. The Java launcher converts its command line to the ANSI code page of
 * the system, replaces the characters outside of it and then expands wildcards.
 */
final class ProgramArgumentUtils {
    /**
     * The system property with the charset in which the Java launcher reads its command line.
     */
    private static final @NotNull String ARGUMENT_CHARSET_PROPERTY = "sun.jnu.encoding";
    /**
     * The system library of the function that returns the command line.
     */
    private static final @NotNull String KERNEL_LIBRARY = "kernel32";
    /**
     * The system library of the function that splits a command line.
     */
    private static final @NotNull String SHELL_LIBRARY = "shell32";
    /**
     * The function that returns the command line of the process in UTF-16.
     */
    private static final @NotNull String GET_COMMAND_LINE_FUNCTION = "GetCommandLineW";
    /**
     * The function that splits a command line in UTF-16 into its arguments.
     */
    private static final @NotNull String SPLIT_FUNCTION = "CommandLineToArgvW";

    /**
     * Returns the arguments that follow the main class on the command line of the process if one of them has a character that the Java launcher
     * cannot read. Wildcards in them are not expanded. Otherwise, and if the command line cannot be read or does not name the main class, returns
     * the arguments of the Java launcher.
     *
     * @param mainClass the main class of the process
     * @param arguments the arguments that the Java launcher passed to the main class
     * @return the program arguments
     */
    static @NotNull String @NotNull [] restore(@NotNull Class<?> mainClass, @NotNull String @NotNull [] arguments) {
        Charset charset = Charset.forName(System.getProperty(ARGUMENT_CHARSET_PROPERTY, ""), StandardCharsets.UTF_8);

        if (!OperatingSystemUtils.isCurrentSystemWindows() || arguments.length == 0 || charset.equals(StandardCharsets.UTF_8)) {
            return arguments;
        }

        List<String> commandLine = readCommandLine();
        int mainClassIndex = commandLine.indexOf(mainClass.getName());

        if (mainClassIndex < 0) {
            return arguments;
        }

        List<String> written = commandLine.subList(mainClassIndex + 1, commandLine.size());
        CharsetEncoder encoder = charset.newEncoder();

        return written.stream().allMatch(encoder::canEncode) ? arguments : written.toArray(String[]::new);
    }

    /**
     * Reads the command line of the process. Native access must be enabled for this module to bind the functions of the system.
     *
     * @return the program and its arguments, or an empty list if the system does not return them
     */
    @SuppressWarnings("restricted")
    private static @NotNull List<@NotNull String> readCommandLine() {
        try (Arena arena = Arena.ofConfined()) {
            Linker linker = Linker.nativeLinker();
            MemorySegment getterSymbol = SymbolLookup.libraryLookup(KERNEL_LIBRARY, arena).findOrThrow(GET_COMMAND_LINE_FUNCTION);
            MemorySegment splitterSymbol = SymbolLookup.libraryLookup(SHELL_LIBRARY, arena).findOrThrow(SPLIT_FUNCTION);
            MethodHandle commandLineGetter = linker.downcallHandle(getterSymbol, FunctionDescriptor.of(ValueLayout.ADDRESS));
            MethodHandle splitter = linker.downcallHandle(splitterSymbol,
                                                          FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));

            MemorySegment count = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment commandLine = (MemorySegment) commandLineGetter.invokeExact();
            // The process keeps the split command line until it ends.
            MemorySegment split = (MemorySegment) splitter.invokeExact(commandLine, count);

            if (split.equals(MemorySegment.NULL)) {
                return List.of();
            }

            int argumentCount = count.get(ValueLayout.JAVA_INT, 0);
            MemorySegment addresses = split.reinterpret(argumentCount * ValueLayout.ADDRESS.byteSize());
            List<String> arguments = new ArrayList<>(argumentCount);

            for (int index = 0; index < argumentCount; index++) {
                MemorySegment argument = addresses.getAtIndex(ValueLayout.ADDRESS, index).reinterpret(Long.MAX_VALUE);

                arguments.add(argument.getString(0, StandardCharsets.UTF_16LE));
            }

            return arguments;
        } catch (Throwable exception) {
            return List.of();
        }
    }


    private ProgramArgumentUtils() {
    }
}
