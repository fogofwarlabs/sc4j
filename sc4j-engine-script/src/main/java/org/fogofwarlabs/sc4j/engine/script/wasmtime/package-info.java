/**
 * Holds the binding of the wasmtime C API through the Java FFM API: the loaded library ({@link WasmtimeLibrary}), the engine with the
 * deterministic configuration of the script host ({@link WasmtimeEngine}), modules with their function imports ({@link WasmtimeModule}),
 * instances with their host functions, calls, memory, globals and fuel ({@link WasmtimeInstance}), and the stack of a thread that runs Wasm
 * code ({@link NativeStackUtils}). Every object of an instance is used on one thread at a time.
 * <p>
 * Internal ({@code @ApiStatus.Internal}): not part of the engine API ({@code docs/api-policy.md}); it may change or disappear in any version
 * without notice.
 */
@ApiStatus.Internal
package org.fogofwarlabs.sc4j.engine.script.wasmtime;

import org.jetbrains.annotations.ApiStatus;
