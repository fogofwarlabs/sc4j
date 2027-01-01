package org.fogofwarlabs.sc4j.engine.script;

import org.junit.jupiter.api.Tag;

import java.lang.annotation.*;

/**
 * Marks a test that runs scripts on the full wasmtime library of this platform ({@link WasmtimeTestResources}).
 * The test runs only in the Gradle task {@code wasmtimeTest} of its module, never in {@code test}, and fails when the wasmtime folder is not
 * set.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@Tag("wasmtime")
public @interface RequiresWasmtime {
}
