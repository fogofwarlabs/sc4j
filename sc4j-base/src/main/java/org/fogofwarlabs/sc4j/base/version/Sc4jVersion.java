package org.fogofwarlabs.sc4j.base.version;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * Holds the version of this SC4J build, the one place the engine, the runtime, the launcher and the catalog read it from.
 */
public final class Sc4jVersion {
    /**
     * The version of this SC4J build, such as {@code 0.1.0-SNAPSHOT}: the version that the build writes into this module.
     */
    public static final @NotNull SemanticVersion CURRENT;

    private static final @NotNull String VERSION_RESOURCE = "sc4j-version.properties";
    private static final @NotNull String VERSION_KEY = "version";

    static {
        CURRENT = SemanticVersion.parse(readVersion());
    }

    /**
     * Reads the version text that the build writes into this module.
     *
     * @return the version text, such as {@code 0.1.0-SNAPSHOT}
     * @throws IllegalStateException if the resource is missing, unreadable or names no version
     */
    static @NotNull String readVersion() {
        Properties properties = new Properties();

        try (InputStream input = Sc4jVersion.class.getResourceAsStream(VERSION_RESOURCE)) {
            if (input == null) {
                throw Exceptions.newIllegalStateException("Missing resource {0} of {1}", VERSION_RESOURCE, Sc4jVersion.class.getName());
            }

            properties.load(input);
        } catch (IOException exception) {
            throw Exceptions.newIllegalStateException(exception, "Unreadable resource {0} of {1}", VERSION_RESOURCE, Sc4jVersion.class.getName());
        }

        String version = properties.getProperty(VERSION_KEY);

        if (version == null) {
            throw Exceptions.newIllegalStateException("The resource {0} names no {1}", VERSION_RESOURCE, VERSION_KEY);
        }

        return version;
    }


    private Sc4jVersion() {
    }
}
