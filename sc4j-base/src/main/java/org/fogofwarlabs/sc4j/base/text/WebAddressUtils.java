package org.fogofwarlabs.sc4j.base.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.net.URI;
import java.net.URISyntaxException;

/**
 * Provides checks of the web addresses that a program opens in the system browser.
 */
public final class WebAddressUtils {
    private static final @NotNull String PLAIN_SCHEME = "http";
    private static final @NotNull String SECURE_SCHEME = "https";

    /**
     * Parses a web address: an {@code http} or {@code https} address with a host and without a user name, which could pass for the host.
     *
     * @param address the address
     * @return the parsed address
     * @throws IllegalArgumentException if the text is no such address
     */
    public static @NotNull URI parse(@NotNull String address) {
        URI uri;

        try {
            uri = new URI(address);
        } catch (URISyntaxException exception) {
            throw Exceptions.newIllegalArgumentException(exception, "Not a web address: {0}", address);
        }

        boolean web = PLAIN_SCHEME.equalsIgnoreCase(uri.getScheme()) || SECURE_SCHEME.equalsIgnoreCase(uri.getScheme());

        if (!web || uri.getHost() == null || uri.getRawUserInfo() != null) {
            throw Exceptions.newIllegalArgumentException("Not a web address: {0}", address);
        }

        return uri;
    }


    private WebAddressUtils() {
    }
}
