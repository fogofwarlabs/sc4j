package org.fogofwarlabs.sc4j.catalog;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.version.SemanticVersion;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseException;
import org.fogofwarlabs.sc4j.catalog.github.ReleaseProblem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;

/**
 * Encodes the answers of the release service {@value #SERVICE_NAME} on the launcher link, which hands a run the launcher's own look for the
 * latest release, so the run does not read the release again. A request carries no payload; the answer is the latest release version as
 * UTF-8 text, or no bytes when the launcher's look could not read it. A launcher that has not looked answers with a failure, and the run reads
 * the release itself. Launcher and runtime run the same SC4J version, so the format carries no version of its own.
 */
public final class ReleaseCodecUtils {
    /**
     * The name of the release service on the launcher link.
     */
    public static final @NotNull String SERVICE_NAME = "release";

    private static final byte @NotNull [] NO_PAYLOAD = new byte[0];

    /**
     * Encodes a request: no payload.
     *
     * @return the request payload
     */
    public static byte @NotNull [] encodeRequest() {
        return NO_PAYLOAD.clone();
    }

    /**
     * Encodes the answer of a look for the latest release.
     *
     * @param latestVersion the version of the latest release, or {@code null} if the look could not read it
     * @return the answer payload: the version text, or no bytes
     */
    public static byte @NotNull [] encodeLatestVersion(@Nullable SemanticVersion latestVersion) {
        return latestVersion == null ? NO_PAYLOAD.clone() : latestVersion.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Decodes the answer of a look for the latest release. A look that could not read it fails with {@link ReleaseProblem#UNAVAILABLE}, a payload
     * that is not a version with {@link ReleaseProblem#INVALID_RESPONSE}.
     *
     * @param payload the answer payload
     * @return the version of the latest release
     * @throws ReleaseException if the look could not read the latest release or the payload is not a version
     */
    public static @NotNull SemanticVersion decodeLatestVersion(byte @NotNull [] payload) throws ReleaseException {
        String text = new String(payload, StandardCharsets.UTF_8);

        if (text.isEmpty()) {
            throw new ReleaseException(ReleaseProblem.UNAVAILABLE, "The launcher could not read the latest release");
        }

        try {
            return SemanticVersion.parse(text);
        } catch (IllegalArgumentException exception) {
            throw new ReleaseException(ReleaseProblem.INVALID_RESPONSE, Exceptions.format("The latest release {0} is not a version", text),
                                       exception);
        }
    }


    private ReleaseCodecUtils() {
    }
}
