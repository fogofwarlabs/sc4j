/*
 * The entry points of the SC4J QuickJS build: one runtime and one context per instance, created by sc4j_init, and the values, calls and
 * host functions of the engine's script host. Every value is a JSValue (a NaN-boxed 64-bit value on wasm32). A value returned by an entry
 * point belongs to the caller, who frees it with sc4j_free_value; a value passed to sc4j_set_property, sc4j_set_index or sc4j_throw_value
 * is taken over. Every text the host passes ends with a zero byte after its length. sc4j_eval and sc4j_call run the pending jobs before they
 * return when the host asks for it, which it does only for a call from outside the script.
 */
#include <stdint.h>
#include <stdlib.h>

#include "quickjs.h"
#include "sc4j-host.h"

#define SC4J_EXPORT(name) __attribute__((export_name(#name)))
#define SC4J_IMPORT(name) __attribute__((import_module("sc4j"), import_name(#name)))

/* The JavaScript stack limit below the top of the C stack (linked with 1 MiB); the rest is the margin of the C code below the last check. */
#define SC4J_JAVASCRIPT_STACK_SIZE (768 * 1024)

/* Calls the host function function_id with borrowed arguments; returns an owned value, or JS_EXCEPTION after sc4j_throw_error. */
SC4J_IMPORT(call_function)
JSValue sc4j_call_function(int32_t function_id, JSValueConst this_value, int32_t argument_count, JSValueConst *arguments);

/* Returns nonzero to abort the running script with an uncatchable error; QuickJS asks every 10000 polls. */
SC4J_IMPORT(interrupt)
int32_t sc4j_interrupt(void);

static JSRuntime *sc4j_runtime;
static JSContext *sc4j_context;
static uint64_t sc4j_seed;

uint64_t sc4j_context_seed(void)
{
    return sc4j_seed;
}

static int sc4j_interrupt_handler(JSContext *context, void *opaque)
{
    return sc4j_interrupt() != 0;
}

static JSValue sc4j_host_function(JSContext *context, JSValueConst this_value, int argument_count, JSValueConst *arguments, int magic)
{
    return sc4j_call_function(magic, this_value, argument_count, arguments);
}

/* Runs the pending jobs until none is left or one fails. Returns result, or JS_EXCEPTION when result is one or a job failed; the
   exception of result stays the pending exception. */
static JSValue sc4j_run_jobs(JSValue result)
{
    JSContext *job_context;
    JSValue exception;
    int status;

    exception = JS_UNINITIALIZED;
    if (JS_IsException(result))
        exception = JS_GetException(sc4j_context);
    do {
        status = JS_ExecutePendingJob(sc4j_runtime, &job_context);
    } while (status > 0);
    if (!JS_IsUninitialized(exception)) {
        if (status < 0)
            JS_FreeValue(sc4j_context, JS_GetException(sc4j_context));
        return JS_Throw(sc4j_context, exception);
    }
    if (status < 0) {
        JS_FreeValue(sc4j_context, result);
        return JS_EXCEPTION;
    }
    return result;
}

/* Creates the runtime and the context: the standard built-in objects, Date, eval, RegExp, JSON, Proxy, Map and Set, typed arrays,
   Promise, WeakRef and atob/btoa; no performance object, timers, modules loader or I/O. memory_limit is in bytes, 0 for none.
   Returns 0, or -1 if the instance already has a runtime or the creation fails. */
SC4J_EXPORT(sc4j_init)
int32_t sc4j_init(uint64_t seed, uint32_t memory_limit)
{
    if (sc4j_runtime != NULL)
        return -1;
    sc4j_seed = seed;
    sc4j_runtime = JS_NewRuntime();
    if (sc4j_runtime == NULL)
        return -1;
    JS_SetMemoryLimit(sc4j_runtime, memory_limit);
    JS_SetMaxStackSize(sc4j_runtime, SC4J_JAVASCRIPT_STACK_SIZE);
    JS_SetInterruptHandler(sc4j_runtime, sc4j_interrupt_handler, NULL);
    sc4j_context = JS_NewContextRaw(sc4j_runtime);
    if (sc4j_context == NULL ||
        JS_AddIntrinsicBaseObjects(sc4j_context) ||
        JS_AddIntrinsicDate(sc4j_context) ||
        JS_AddIntrinsicEval(sc4j_context) ||
        JS_AddIntrinsicRegExp(sc4j_context) ||
        JS_AddIntrinsicJSON(sc4j_context) ||
        JS_AddIntrinsicProxy(sc4j_context) ||
        JS_AddIntrinsicMapSet(sc4j_context) ||
        JS_AddIntrinsicTypedArrays(sc4j_context) ||
        JS_AddIntrinsicPromise(sc4j_context) ||
        JS_AddIntrinsicWeakRef(sc4j_context) ||
        JS_AddIntrinsicAToB(sc4j_context)) {
        if (sc4j_context != NULL)
            JS_FreeContext(sc4j_context);
        JS_FreeRuntime(sc4j_runtime);
        sc4j_context = NULL;
        sc4j_runtime = NULL;
        return -1;
    }
    return 0;
}

/* Allocates a host buffer outside the memory limit of the runtime. */
SC4J_EXPORT(sc4j_malloc)
void *sc4j_malloc(uint32_t size)
{
    return malloc(size);
}

SC4J_EXPORT(sc4j_free)
void sc4j_free(void *pointer)
{
    free(pointer);
}

SC4J_EXPORT(sc4j_dup_value)
JSValue sc4j_dup_value(JSValueConst value)
{
    return JS_DupValue(sc4j_context, value);
}

SC4J_EXPORT(sc4j_free_value)
void sc4j_free_value(JSValue value)
{
    JS_FreeValue(sc4j_context, value);
}

SC4J_EXPORT(sc4j_new_string)
JSValue sc4j_new_string(const char *text, uint32_t length)
{
    return JS_NewStringLen(sc4j_context, text, length);
}

/* Converts a value to UTF-8 text; stores its length in *length and returns it, to be freed with sc4j_free_string, or NULL with an
   exception pending. */
SC4J_EXPORT(sc4j_to_string)
const char *sc4j_to_string(JSValueConst value, uint32_t *length)
{
    const char *text;
    size_t size;

    text = JS_ToCStringLen(sc4j_context, &size, value);
    if (text != NULL)
        *length = size;
    return text;
}

SC4J_EXPORT(sc4j_free_string)
void sc4j_free_string(const char *text)
{
    JS_FreeCString(sc4j_context, text);
}

SC4J_EXPORT(sc4j_new_object)
JSValue sc4j_new_object(void)
{
    return JS_NewObject(sc4j_context);
}

SC4J_EXPORT(sc4j_new_array)
JSValue sc4j_new_array(void)
{
    return JS_NewArray(sc4j_context);
}

SC4J_EXPORT(sc4j_get_global)
JSValue sc4j_get_global(void)
{
    return JS_GetGlobalObject(sc4j_context);
}

SC4J_EXPORT(sc4j_get_property)
JSValue sc4j_get_property(JSValueConst object, const char *name, uint32_t length)
{
    JSAtom atom;
    JSValue value;

    atom = JS_NewAtomLen(sc4j_context, name, length);
    if (atom == JS_ATOM_NULL)
        return JS_EXCEPTION;
    value = JS_GetProperty(sc4j_context, object, atom);
    JS_FreeAtom(sc4j_context, atom);
    return value;
}

/* Returns 1 if the property was set, 0 if it was not (a read-only property) and -1 with an exception pending. */
SC4J_EXPORT(sc4j_set_property)
int32_t sc4j_set_property(JSValueConst object, const char *name, uint32_t length, JSValue value)
{
    JSAtom atom;
    int status;

    atom = JS_NewAtomLen(sc4j_context, name, length);
    if (atom == JS_ATOM_NULL) {
        JS_FreeValue(sc4j_context, value);
        return -1;
    }
    status = JS_SetProperty(sc4j_context, object, atom, value);
    JS_FreeAtom(sc4j_context, atom);
    return status;
}

SC4J_EXPORT(sc4j_get_index)
JSValue sc4j_get_index(JSValueConst object, uint32_t index)
{
    return JS_GetPropertyUint32(sc4j_context, object, index);
}

/* Returns 1 if the element was set, 0 if it was not and -1 with an exception pending. */
SC4J_EXPORT(sc4j_set_index)
int32_t sc4j_set_index(JSValueConst object, uint32_t index, JSValue value)
{
    return JS_SetPropertyUint32(sc4j_context, object, index, value);
}

/* Evaluates global code (flags 0) or a module (flags 1), optionally strict (flags 8), then runs the pending jobs if run_jobs is nonzero.
   Returns the completion value, or JS_EXCEPTION. */
SC4J_EXPORT(sc4j_eval)
JSValue sc4j_eval(const char *source, uint32_t length, const char *file_name, int32_t flags, int32_t run_jobs)
{
    JSValue result;

    result = JS_Eval(sc4j_context, source, length, file_name, flags & (JS_EVAL_TYPE_MASK | JS_EVAL_FLAG_STRICT));
    return run_jobs ? sc4j_run_jobs(result) : result;
}

/* Calls a function with borrowed arguments, then runs the pending jobs if run_jobs is nonzero. Returns the result, or JS_EXCEPTION. */
SC4J_EXPORT(sc4j_call)
JSValue sc4j_call(JSValueConst function, JSValueConst this_value, int32_t argument_count, JSValueConst *arguments, int32_t run_jobs)
{
    JSValue result;

    result = JS_Call(sc4j_context, function, this_value, argument_count, arguments);
    return run_jobs ? sc4j_run_jobs(result) : result;
}

/* Returns the pending exception and clears it; JS_UNINITIALIZED when none is pending. */
SC4J_EXPORT(sc4j_take_exception)
JSValue sc4j_take_exception(void)
{
    return JS_GetException(sc4j_context);
}

/* Creates a function that calls the host function function_id through the import call_function. */
SC4J_EXPORT(sc4j_new_function)
JSValue sc4j_new_function(const char *name, int32_t function_id, int32_t argument_count)
{
    return JS_NewCFunctionMagic(sc4j_context, sc4j_host_function, name, argument_count, JS_CFUNC_generic_magic, function_id);
}

/* Returns 1 if value is an error that no catch of a script stops (an InternalError, such as an interrupt or running out of memory), 0
   otherwise. */
SC4J_EXPORT(sc4j_is_uncatchable)
int32_t sc4j_is_uncatchable(JSValueConst value)
{
    return JS_IsUncatchableError(value);
}

/* Throws an Error whose message is the text of length bytes; returns JS_EXCEPTION for a host function to return. */
SC4J_EXPORT(sc4j_throw_error)
JSValue sc4j_throw_error(const char *message, uint32_t length)
{
    JSValue error;
    JSValue text;

    error = JS_NewError(sc4j_context);
    if (JS_IsException(error))
        return JS_EXCEPTION;
    text = JS_NewStringLen(sc4j_context, message, length);
    if (JS_IsException(text) ||
        JS_DefinePropertyValueStr(sc4j_context, error, "message", text, JS_PROP_WRITABLE | JS_PROP_CONFIGURABLE) < 0) {
        JS_FreeValue(sc4j_context, error);
        return JS_EXCEPTION;
    }
    return JS_Throw(sc4j_context, error);
}

/* Throws value, which it takes over, as it is; returns JS_EXCEPTION for a host function to return. */
SC4J_EXPORT(sc4j_throw_value)
JSValue sc4j_throw_value(JSValue value)
{
    return JS_Throw(sc4j_context, value);
}

SC4J_EXPORT(sc4j_run_gc)
void sc4j_run_gc(void)
{
    JS_RunGC(sc4j_runtime);
}
