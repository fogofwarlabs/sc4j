package org.fogofwarlabs.sc4j.engine.resource.text;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;

/**
 * Reads a font file into an {@link OutlineFont}. The client platform gives one reader for every font of a client
 * ({@code ClientPlatform.getOutlineFontReader()}); {@link AwtOutlineFont#read} reads with the JDK alone.
 */
@FunctionalInterface
public interface OutlineFontReader {
    /**
     * Reads a font file.
     *
     * @param contents the complete TrueType or OpenType file, or a collection file whose first font is read
     * @return the read font, closed by the caller
     * @throws IOException if the file's format is not one the reader reads, or the file is malformed
     */
    @NotNull OutlineFont read(byte @NotNull [] contents) throws IOException;
}
