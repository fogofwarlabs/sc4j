package org.fogofwarlabs.sc4j.example;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;

/**
 * Names the build outputs of the example that its tests use.
 */
public final class ExampleTestResources {
    /**
     * The system property, set by the example's build for every test task, that names the built mod jar {@code example.jar}.
     */
    public static final @NotNull String MOD_JAR_PROPERTY = "sc4j.example.jar";

    /**
     * @return the built mod jar of the example
     * @throws IllegalStateException if the build did not name the jar
     */
    public static @NotNull Path getModJar() {
        String jar = System.getProperty(MOD_JAR_PROPERTY, "");

        if (jar.isBlank()) {
            throw Exceptions.newIllegalStateException("The example tests need the system property {0} of the example's build.", MOD_JAR_PROPERTY);
        }

        return Path.of(jar);
    }

    private ExampleTestResources() {
    }
}
