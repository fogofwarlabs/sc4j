/*
 * The entry points of the SC4J QuickJS build: one runtime and one context per instance, created by sc4j_init, and the values, calls and
 * host functions of the engine's script host. Every value is a JSValue (a NaN-boxed 64-bit value on wasm32). A value returned by an entry
 * point belongs to the caller, who frees it with sc4j_free_value; a value passed to sc4j_set_property, sc4j_set_index or sc4j_throw_value
 * is taken over. Every text the host passes ends with a zero byte after its length. sc4j_eval and sc4j_call run the pending jobs before they
 * return when the host asks for it, which it does only for a call from outside the script.
 *
 * Steps: the interrupt polls of the running code (a function call or a jump of the code, such as a loop test, the end of a loop body or a
 * branch, or an element that some built-in functions visit), counted from sc4j_reset_steps on. They depend only on the code that runs, not on the history of the heap.
 *
 * Plain values (sc4j_write_plain_value, sc4j_read_plain_value) cross the host boundary in one buffer: a tag byte, then nothing for null,
 * false and true, 4 bytes for an int32, 8 bytes for a float64, the UTF-8 length as 4 bytes and the UTF-8 bytes for a string, the element
 * count as 4 bytes and the elements for an array, and the property count as 4 bytes and per property its key (as a string without its tag)
 * and its value for an object; every number is little-endian. Arrays and objects nest at most SC4J_PLAIN_MAX_DEPTH levels.
 */
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "quickjs.h"
#include "sc4j-host.h"

#define SC4J_EXPORT(name) __attribute__((export_name(#name)))
#define SC4J_IMPORT(name) __attribute__((import_module("sc4j"), import_name(#name)))

/* The JavaScript stack limit below the top of the C stack (linked with 18.25 MiB); the rest is the margin of the C code below the last check. */
#define SC4J_JAVASCRIPT_STACK_SIZE (18 * 1024 * 1024)

/* The types of the errors that sc4j_throw_error throws, the codes of ScriptErrorType of the host. */
#define SC4J_ERROR 0
#define SC4J_TYPE_ERROR 1
#define SC4J_RANGE_ERROR 2
#define SC4J_SYNTAX_ERROR 3
#define SC4J_REFERENCE_ERROR 4

/* The tags of a plain value. */
#define SC4J_PLAIN_NULL 0
#define SC4J_PLAIN_FALSE 1
#define SC4J_PLAIN_TRUE 2
#define SC4J_PLAIN_INT32 3
#define SC4J_PLAIN_FLOAT64 4
#define SC4J_PLAIN_STRING 5
#define SC4J_PLAIN_ARRAY 6
#define SC4J_PLAIN_OBJECT 7

/* The deepest nesting of arrays and objects in a plain value, and the largest buffer of one. */
#define SC4J_PLAIN_MAX_DEPTH 64
#define SC4J_PLAIN_MAX_SIZE 0x7FFFFFFF
#define SC4J_PLAIN_MIN_CAPACITY 64

/* The results of sc4j_write_plain_value: written, an exception pending (out of memory), or the reason why a value is no plain value. */
#define SC4J_PLAIN_WRITTEN 0
#define SC4J_PLAIN_EXCEPTION -1
#define SC4J_PLAIN_UNDEFINED -2
#define SC4J_PLAIN_SYMBOL -3
#define SC4J_PLAIN_BIG_INT -4
#define SC4J_PLAIN_FUNCTION -5
#define SC4J_PLAIN_OTHER_OBJECT -6
#define SC4J_PLAIN_ACCESSOR -7
#define SC4J_PLAIN_HOLE -8
#define SC4J_PLAIN_CYCLE -9
#define SC4J_PLAIN_TOO_DEEP -10
#define SC4J_PLAIN_TOO_LARGE -11

/* The buffer of a plain value being written and the arrays and objects that hold the value being written. */
typedef struct SC4JPlainWriter {
    uint8_t *data;
    uint32_t size;
    uint32_t capacity;
    int depth;
    void *containers[SC4J_PLAIN_MAX_DEPTH];
} SC4JPlainWriter;

/* The buffer of a plain value being read. */
typedef struct SC4JPlainReader {
    const uint8_t *data;
    uint32_t size;
    uint32_t position;
} SC4JPlainReader;

/* Calls the host function function_id with borrowed arguments; returns an owned value, or JS_EXCEPTION after sc4j_throw_error. */
SC4J_IMPORT(call_function)
JSValue sc4j_call_function(int32_t function_id, JSValueConst this_value, int32_t argument_count, JSValueConst *arguments);

/* Returns nonzero to abort the running script with an uncatchable error; QuickJS asks every SC4J_INTERRUPT_INTERVAL steps, with the steps
   since sc4j_reset_steps. */
SC4J_IMPORT(interrupt)
int32_t sc4j_interrupt(uint64_t steps);

static JSRuntime *sc4j_runtime;
static JSContext *sc4j_context;
static uint64_t sc4j_seed;

/* The whole intervals of steps since sc4j_reset_steps; the steps of the running interval are in the interrupt counter. */
static uint64_t sc4j_step_intervals;

/* The class and the prototype of a plain object, taken from a new object by sc4j_init. */
static JSClassID sc4j_plain_class_id;
static void *sc4j_object_prototype;

/* The error of a lack of memory when no new error fits, created by sc4j_init. */
static JSValue sc4j_memory_error;

uint64_t sc4j_context_seed(void)
{
    return sc4j_seed;
}

static int sc4j_interrupt_handler(JSContext *context, void *opaque)
{
    sc4j_step_intervals++;
    return sc4j_interrupt(sc4j_step_intervals * SC4J_INTERRUPT_INTERVAL) != 0;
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

void sc4j_mark_out_of_memory(JSContext *ctx)
{
    JSValue exception;

    exception = JS_GetException(ctx);
    if (!JS_IsObject(exception)) {
        JS_FreeValue(ctx, exception);
        exception = JS_DupValue(ctx, sc4j_memory_error);
    }
    JS_SetUncatchableError(ctx, exception);
    JS_Throw(ctx, exception);
}

/* Creates the error of a lack of memory when no new error fits. Returns 0, or -1 if the error cannot be created. */
static int sc4j_create_memory_error(void)
{
    JS_ThrowInternalError(sc4j_context, "out of memory");
    sc4j_memory_error = JS_GetException(sc4j_context);
    if (!JS_IsObject(sc4j_memory_error)) {
        JS_FreeValue(sc4j_context, sc4j_memory_error);
        return -1;
    }
    JS_SetUncatchableError(sc4j_context, sc4j_memory_error);
    return 0;
}

/* Takes the class and the prototype of a plain object from a new object. Returns 0, or -1 if the object cannot be created. */
static int sc4j_find_plain_object(void)
{
    JSValue object;
    JSValue prototype;

    object = JS_NewObject(sc4j_context);
    if (JS_IsException(object))
        return -1;
    prototype = JS_GetPrototype(sc4j_context, object);
    sc4j_plain_class_id = JS_GetClassID(object);
    sc4j_object_prototype = JS_VALUE_GET_PTR(prototype);
    JS_FreeValue(sc4j_context, prototype);
    JS_FreeValue(sc4j_context, object);
    return 0;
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
        JS_AddIntrinsicAToB(sc4j_context) ||
        sc4j_find_plain_object() ||
        sc4j_create_memory_error()) {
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
   With flags 32 it only compiles the code and returns the compiled code, which the host frees. Returns the completion value, or
   JS_EXCEPTION. */
SC4J_EXPORT(sc4j_eval)
JSValue sc4j_eval(const char *source, uint32_t length, const char *file_name, int32_t flags, int32_t run_jobs)
{
    JSValue result;

    result = JS_Eval(sc4j_context, source, length, file_name, flags & (JS_EVAL_TYPE_MASK | JS_EVAL_FLAG_STRICT | JS_EVAL_FLAG_COMPILE_ONLY));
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

/* Runs the pending jobs until none is left or one fails. Returns 0, or -1 with the exception of the failed job pending. */
SC4J_EXPORT(sc4j_run_pending_jobs)
int32_t sc4j_run_pending_jobs(void)
{
    return JS_IsException(sc4j_run_jobs(JS_UNDEFINED)) ? -1 : 0;
}

/* Starts a new step count. */
SC4J_EXPORT(sc4j_reset_steps)
void sc4j_reset_steps(void)
{
    sc4j_step_intervals = 0;
    sc4j_reset_interrupt_counter(sc4j_context);
}

/* Returns the steps since sc4j_reset_steps. */
SC4J_EXPORT(sc4j_get_steps)
uint64_t sc4j_get_steps(void)
{
    return sc4j_step_intervals * SC4J_INTERRUPT_INTERVAL + sc4j_get_interrupt_polls(sc4j_context);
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

/* Returns 1 if value is an error that no catch of a script stops (an InternalError of an interrupt or of a lack of memory), 0 otherwise. */
SC4J_EXPORT(sc4j_is_uncatchable)
int32_t sc4j_is_uncatchable(JSValueConst value)
{
    return JS_IsUncatchableError(value);
}

/* Returns the stack of value (an owned string) if it is the last thrown value that is no object, undefined otherwise. */
SC4J_EXPORT(sc4j_get_thrown_stack)
JSValue sc4j_get_thrown_stack(JSValueConst value)
{
    return sc4j_find_thrown_stack(sc4j_context, value);
}

/* Creates an error of a type (SC4J_ERROR and the others) with an empty message. */
static JSValue sc4j_new_error(int32_t type)
{
    switch (type) {
    case SC4J_TYPE_ERROR:
        return JS_NewTypeError(sc4j_context, "%s", "");
    case SC4J_RANGE_ERROR:
        return JS_NewRangeError(sc4j_context, "%s", "");
    case SC4J_SYNTAX_ERROR:
        return JS_NewSyntaxError(sc4j_context, "%s", "");
    case SC4J_REFERENCE_ERROR:
        return JS_NewReferenceError(sc4j_context, "%s", "");
    default:
        return JS_NewError(sc4j_context);
    }
}

/* Throws an error of a type (SC4J_ERROR, SC4J_TYPE_ERROR, SC4J_RANGE_ERROR, SC4J_SYNTAX_ERROR or SC4J_REFERENCE_ERROR; any other is
   SC4J_ERROR) whose message is the text of length bytes; returns JS_EXCEPTION for a host function to return. */
SC4J_EXPORT(sc4j_throw_error)
JSValue sc4j_throw_error(int32_t type, const char *message, uint32_t length)
{
    JSValue error;
    JSValue text;

    error = sc4j_new_error(type);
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

/* Appends bytes to the buffer of a plain value. */
static int sc4j_plain_write(SC4JPlainWriter *writer, const void *bytes, uint32_t count)
{
    uint32_t capacity;
    uint8_t *data;

    if (count > SC4J_PLAIN_MAX_SIZE - writer->size)
        return SC4J_PLAIN_TOO_LARGE;
    if (writer->size + count > writer->capacity) {
        capacity = writer->capacity < SC4J_PLAIN_MIN_CAPACITY ? SC4J_PLAIN_MIN_CAPACITY : writer->capacity;
        while (capacity < writer->size + count)
            capacity = capacity > SC4J_PLAIN_MAX_SIZE / 2 ? SC4J_PLAIN_MAX_SIZE : capacity * 2;
        data = realloc(writer->data, capacity);
        if (data == NULL)
            return SC4J_PLAIN_TOO_LARGE;
        writer->data = data;
        writer->capacity = capacity;
    }
    memcpy(writer->data + writer->size, bytes, count);
    writer->size += count;
    return SC4J_PLAIN_WRITTEN;
}

static int sc4j_plain_write_tag(SC4JPlainWriter *writer, uint8_t tag)
{
    return sc4j_plain_write(writer, &tag, 1);
}

static int sc4j_plain_write_count(SC4JPlainWriter *writer, uint8_t tag, uint64_t count)
{
    uint32_t value;
    int status;

    if (count > SC4J_PLAIN_MAX_SIZE)
        return SC4J_PLAIN_TOO_LARGE;
    value = count;
    status = sc4j_plain_write_tag(writer, tag);
    if (status != SC4J_PLAIN_WRITTEN)
        return status;
    return sc4j_plain_write(writer, &value, sizeof(value));
}

/* Writes UTF-8 text as its length and its bytes. */
static int sc4j_plain_write_text(SC4JPlainWriter *writer, const char *text, size_t length)
{
    uint32_t value;
    int status;

    if (length > SC4J_PLAIN_MAX_SIZE)
        return SC4J_PLAIN_TOO_LARGE;
    value = length;
    status = sc4j_plain_write(writer, &value, sizeof(value));
    if (status != SC4J_PLAIN_WRITTEN)
        return status;
    return sc4j_plain_write(writer, text, length);
}

static int sc4j_plain_write_string(SC4JPlainWriter *writer, JSValueConst value)
{
    const char *text;
    size_t length;
    int status;

    text = JS_ToCStringLen(sc4j_context, &length, value);
    if (text == NULL)
        return SC4J_PLAIN_EXCEPTION;
    status = sc4j_plain_write_tag(writer, SC4J_PLAIN_STRING);
    if (status == SC4J_PLAIN_WRITTEN)
        status = sc4j_plain_write_text(writer, text, length);
    JS_FreeCString(sc4j_context, text);
    return status;
}

static int sc4j_plain_write_key(SC4JPlainWriter *writer, JSAtom atom)
{
    const char *text;
    size_t length;
    int status;

    text = JS_AtomToCStringLen(sc4j_context, &length, atom);
    if (text == NULL)
        return SC4J_PLAIN_EXCEPTION;
    status = sc4j_plain_write_text(writer, text, length);
    JS_FreeCString(sc4j_context, text);
    return status;
}

static int sc4j_plain_write_value(SC4JPlainWriter *writer, JSValueConst value);

/* Writes the value of an own property and frees its descriptor; a getter or setter is no plain value. */
static int sc4j_plain_write_property(SC4JPlainWriter *writer, JSPropertyDescriptor *descriptor)
{
    int status;

    if (descriptor->flags & JS_PROP_GETSET)
        status = SC4J_PLAIN_ACCESSOR;
    else
        status = sc4j_plain_write_value(writer, descriptor->value);
    JS_FreeValue(sc4j_context, descriptor->value);
    JS_FreeValue(sc4j_context, descriptor->getter);
    JS_FreeValue(sc4j_context, descriptor->setter);
    return status;
}

/* Writes the elements of an array from index 0 to its length; a missing element is a hole. */
static int sc4j_plain_write_elements(SC4JPlainWriter *writer, JSValueConst array)
{
    JSPropertyDescriptor descriptor;
    JSAtom atom;
    int64_t length;
    uint32_t index;
    int found;
    int status;

    if (JS_GetLength(sc4j_context, array, &length) < 0)
        return SC4J_PLAIN_EXCEPTION;
    status = sc4j_plain_write_count(writer, SC4J_PLAIN_ARRAY, length);
    for (index = 0; index < length && status == SC4J_PLAIN_WRITTEN; index++) {
        atom = JS_NewAtomUInt32(sc4j_context, index);
        if (atom == JS_ATOM_NULL)
            return SC4J_PLAIN_EXCEPTION;
        found = JS_GetOwnProperty(sc4j_context, &descriptor, array, atom);
        JS_FreeAtom(sc4j_context, atom);
        if (found < 0)
            return SC4J_PLAIN_EXCEPTION;
        if (found == 0)
            return SC4J_PLAIN_HOLE;
        status = sc4j_plain_write_property(writer, &descriptor);
    }
    return status;
}

/* Writes the own enumerable string-keyed properties of a plain object in their order. */
static int sc4j_plain_write_fields(SC4JPlainWriter *writer, JSValueConst object)
{
    JSPropertyEnum *properties;
    JSPropertyDescriptor descriptor;
    uint32_t count;
    uint32_t index;
    int found;
    int status;

    if (JS_GetOwnPropertyNames(sc4j_context, &properties, &count, object, JS_GPN_STRING_MASK | JS_GPN_ENUM_ONLY) < 0)
        return SC4J_PLAIN_EXCEPTION;
    status = sc4j_plain_write_count(writer, SC4J_PLAIN_OBJECT, count);
    for (index = 0; index < count && status == SC4J_PLAIN_WRITTEN; index++) {
        status = sc4j_plain_write_key(writer, properties[index].atom);
        if (status != SC4J_PLAIN_WRITTEN)
            break;
        found = JS_GetOwnProperty(sc4j_context, &descriptor, object, properties[index].atom);
        if (found < 0)
            status = SC4J_PLAIN_EXCEPTION;
        else if (found == 0)
            status = SC4J_PLAIN_HOLE;
        else
            status = sc4j_plain_write_property(writer, &descriptor);
    }
    JS_FreePropertyEnum(sc4j_context, properties, count);
    return status;
}

/* Returns 1 if an object of the plain class has the intrinsic Object.prototype or no prototype, 0 otherwise. */
static int sc4j_has_plain_prototype(JSValueConst object)
{
    JSValue prototype;
    int plain;

    prototype = JS_GetPrototype(sc4j_context, object);
    plain = JS_IsNull(prototype) || (JS_IsObject(prototype) && JS_VALUE_GET_PTR(prototype) == sc4j_object_prototype);
    JS_FreeValue(sc4j_context, prototype);
    return plain;
}

/* Writes an array or a plain object, refusing one that holds itself or lies deeper than SC4J_PLAIN_MAX_DEPTH levels. */
static int sc4j_plain_write_object(SC4JPlainWriter *writer, JSValueConst object)
{
    void *pointer;
    int is_array;
    int index;
    int status;

    if (JS_IsFunction(sc4j_context, object))
        return SC4J_PLAIN_FUNCTION;
    is_array = JS_IsArray(object);
    if (!is_array && (JS_GetClassID(object) != sc4j_plain_class_id || !sc4j_has_plain_prototype(object)))
        return SC4J_PLAIN_OTHER_OBJECT;
    pointer = JS_VALUE_GET_PTR(object);
    for (index = 0; index < writer->depth; index++) {
        if (writer->containers[index] == pointer)
            return SC4J_PLAIN_CYCLE;
    }
    if (writer->depth >= SC4J_PLAIN_MAX_DEPTH)
        return SC4J_PLAIN_TOO_DEEP;
    writer->containers[writer->depth++] = pointer;
    status = is_array ? sc4j_plain_write_elements(writer, object) : sc4j_plain_write_fields(writer, object);
    writer->depth--;
    return status;
}

static int sc4j_plain_write_value(SC4JPlainWriter *writer, JSValueConst value)
{
    int32_t integer;
    double number;
    int status;

    switch (JS_VALUE_GET_NORM_TAG(value)) {
    case JS_TAG_NULL:
        return sc4j_plain_write_tag(writer, SC4J_PLAIN_NULL);
    case JS_TAG_BOOL:
        return sc4j_plain_write_tag(writer, JS_VALUE_GET_BOOL(value) ? SC4J_PLAIN_TRUE : SC4J_PLAIN_FALSE);
    case JS_TAG_INT:
        integer = JS_VALUE_GET_INT(value);
        status = sc4j_plain_write_tag(writer, SC4J_PLAIN_INT32);
        return status != SC4J_PLAIN_WRITTEN ? status : sc4j_plain_write(writer, &integer, sizeof(integer));
    case JS_TAG_FLOAT64:
        number = JS_VALUE_GET_FLOAT64(value);
        status = sc4j_plain_write_tag(writer, SC4J_PLAIN_FLOAT64);
        return status != SC4J_PLAIN_WRITTEN ? status : sc4j_plain_write(writer, &number, sizeof(number));
    case JS_TAG_STRING:
    case JS_TAG_STRING_ROPE:
        return sc4j_plain_write_string(writer, value);
    case JS_TAG_OBJECT:
        return sc4j_plain_write_object(writer, value);
    case JS_TAG_SYMBOL:
        return SC4J_PLAIN_SYMBOL;
    case JS_TAG_BIG_INT:
    case JS_TAG_SHORT_BIG_INT:
        return SC4J_PLAIN_BIG_INT;
    default:
        return SC4J_PLAIN_UNDEFINED;
    }
}

/* Writes a plain value into a new buffer, to be freed with sc4j_free, and stores its address in *buffer and its size in *size. Returns
   SC4J_PLAIN_WRITTEN, SC4J_PLAIN_EXCEPTION with an exception pending, or the reason why value is no plain value (SC4J_PLAIN_UNDEFINED
   to SC4J_PLAIN_TOO_LARGE). Reading the value runs no script code: a getter or setter is refused, not called. */
SC4J_EXPORT(sc4j_write_plain_value)
int32_t sc4j_write_plain_value(JSValueConst value, uint8_t **buffer, uint32_t *size)
{
    SC4JPlainWriter writer;
    int status;

    writer.data = NULL;
    writer.size = 0;
    writer.capacity = 0;
    writer.depth = 0;
    status = sc4j_plain_write_value(&writer, value);
    if (status != SC4J_PLAIN_WRITTEN) {
        free(writer.data);
        return status;
    }
    *buffer = writer.data;
    *size = writer.size;
    return SC4J_PLAIN_WRITTEN;
}

/* Copies the next bytes of the buffer of a plain value. Returns 0, or -1 if the buffer ends first. */
static int sc4j_plain_read(SC4JPlainReader *reader, void *bytes, uint32_t count)
{
    if (count > reader->size - reader->position)
        return -1;
    memcpy(bytes, reader->data + reader->position, count);
    reader->position += count;
    return 0;
}

/* Reads a length or count that the rest of the buffer can hold, one byte per element at least. Returns 0, or -1 if the buffer cannot. */
static int sc4j_plain_read_count(SC4JPlainReader *reader, uint32_t *count)
{
    if (sc4j_plain_read(reader, count, sizeof(*count)) < 0 || *count > reader->size - reader->position)
        return -1;
    return 0;
}

/* Reads a string as an atom; returns JS_ATOM_NULL with an exception pending if the buffer is invalid or the memory runs out. */
static JSAtom sc4j_plain_read_key(SC4JPlainReader *reader)
{
    JSValue text;
    JSAtom atom;
    uint32_t length;

    if (sc4j_plain_read_count(reader, &length) < 0) {
        JS_ThrowInternalError(sc4j_context, "invalid plain value");
        return JS_ATOM_NULL;
    }
    text = JS_NewStringLen(sc4j_context, (const char *) reader->data + reader->position, length);
    reader->position += length;
    if (JS_IsException(text))
        return JS_ATOM_NULL;
    atom = JS_ValueToAtom(sc4j_context, text);
    JS_FreeValue(sc4j_context, text);
    return atom;
}

static JSValue sc4j_plain_read_value(SC4JPlainReader *reader, int depth);

/* Reads the elements of an array or the properties of an object into value, which it frees on failure. */
static JSValue sc4j_plain_read_container(SC4JPlainReader *reader, int depth, JSValue value, int is_array)
{
    JSValue element;
    JSAtom key;
    uint32_t count;
    uint32_t index;
    int status;

    if (JS_IsException(value))
        return JS_EXCEPTION;
    if (depth >= SC4J_PLAIN_MAX_DEPTH || sc4j_plain_read_count(reader, &count) < 0) {
        JS_FreeValue(sc4j_context, value);
        return JS_ThrowInternalError(sc4j_context, "invalid plain value");
    }
    for (index = 0; index < count; index++) {
        key = JS_ATOM_NULL;
        if (!is_array) {
            key = sc4j_plain_read_key(reader);
            if (key == JS_ATOM_NULL) {
                JS_FreeValue(sc4j_context, value);
                return JS_EXCEPTION;
            }
        }
        element = sc4j_plain_read_value(reader, depth + 1);
        if (JS_IsException(element))
            status = -1;
        else if (is_array)
            status = JS_DefinePropertyValueUint32(sc4j_context, value, index, element, JS_PROP_C_W_E);
        else
            status = JS_DefinePropertyValue(sc4j_context, value, key, element, JS_PROP_C_W_E);
        if (!is_array)
            JS_FreeAtom(sc4j_context, key);
        if (status < 0) {
            JS_FreeValue(sc4j_context, value);
            return JS_EXCEPTION;
        }
    }
    return value;
}

static JSValue sc4j_plain_read_value(SC4JPlainReader *reader, int depth)
{
    uint8_t tag;
    int32_t integer;
    double number;
    uint32_t length;
    JSValue text;

    if (sc4j_plain_read(reader, &tag, 1) < 0)
        return JS_ThrowInternalError(sc4j_context, "invalid plain value");
    switch (tag) {
    case SC4J_PLAIN_NULL:
        return JS_NULL;
    case SC4J_PLAIN_FALSE:
        return JS_FALSE;
    case SC4J_PLAIN_TRUE:
        return JS_TRUE;
    case SC4J_PLAIN_INT32:
        if (sc4j_plain_read(reader, &integer, sizeof(integer)) < 0)
            break;
        return JS_NewInt32(sc4j_context, integer);
    case SC4J_PLAIN_FLOAT64:
        if (sc4j_plain_read(reader, &number, sizeof(number)) < 0)
            break;
        return JS_NewFloat64(sc4j_context, number);
    case SC4J_PLAIN_STRING:
        if (sc4j_plain_read_count(reader, &length) < 0)
            break;
        text = JS_NewStringLen(sc4j_context, (const char *) reader->data + reader->position, length);
        reader->position += length;
        return text;
    case SC4J_PLAIN_ARRAY:
        return sc4j_plain_read_container(reader, depth, JS_NewArray(sc4j_context), 1);
    case SC4J_PLAIN_OBJECT:
        return sc4j_plain_read_container(reader, depth, JS_NewObject(sc4j_context), 0);
    default:
        break;
    }
    return JS_ThrowInternalError(sc4j_context, "invalid plain value");
}

/* Creates the value of a plain value in the buffer of size bytes: arrays and plain objects with own data properties, defined without
   calling setters. Returns the value, or JS_EXCEPTION if the buffer is invalid or the memory runs out. */
SC4J_EXPORT(sc4j_read_plain_value)
JSValue sc4j_read_plain_value(const uint8_t *buffer, uint32_t size)
{
    SC4JPlainReader reader;
    JSValue value;

    reader.data = buffer;
    reader.size = size;
    reader.position = 0;
    value = sc4j_plain_read_value(&reader, 0);
    if (!JS_IsException(value) && reader.position != size) {
        JS_FreeValue(sc4j_context, value);
        return JS_ThrowInternalError(sc4j_context, "invalid plain value");
    }
    return value;
}

#ifdef SC4J_DEBUGGER
/* The entry points of the debugger of the debug build (sc4j-debugger.c). */

void sc4j_set_steps(uint64_t steps)
{
    sc4j_step_intervals = steps / SC4J_INTERRUPT_INTERVAL;
    sc4j_set_interrupt_polls(sc4j_context, steps % SC4J_INTERRUPT_INTERVAL);
}

/* Enables or disables the debugger: debugger statements, thrown errors, breakpoints and steps pause only while it is enabled. */
SC4J_EXPORT(sc4j_debug_enable)
void sc4j_debug_enable(int32_t enabled)
{
    sc4j_debugger_set_enabled(enabled);
}

/* Sets the step mode: 0 none, 1 into, 2 over, 3 out (relative to the paused frame), 4 a pause at the next position. */
SC4J_EXPORT(sc4j_debug_set_step)
void sc4j_debug_set_step(int32_t mode)
{
    sc4j_debugger_set_step(mode);
}

/* Sets which thrown errors pause: 0 none, 1 uncaught ones, 2 all. */
SC4J_EXPORT(sc4j_debug_pause_on_exceptions)
void sc4j_debug_pause_on_exceptions(int32_t mode)
{
    sc4j_debugger_set_exceptions(mode);
}

SC4J_EXPORT(sc4j_debug_activate_breakpoints)
void sc4j_debug_activate_breakpoints(int32_t active)
{
    sc4j_debugger_set_breakpoints_active(active);
}

/* Makes the debugger ask the host again which files it skips. */
SC4J_EXPORT(sc4j_debug_update_files)
void sc4j_debug_update_files(void)
{
    sc4j_debugger_update_files();
}

/* Adds a breakpoint on a line (from 1) of a file. Returns 0, or -1 with an exception pending. */
SC4J_EXPORT(sc4j_debug_add_breakpoint)
int32_t sc4j_debug_add_breakpoint(int32_t id, const char *file_name, uint32_t length, int32_t line)
{
    return sc4j_debugger_add_breakpoint(sc4j_context, id, file_name, length, line);
}

SC4J_EXPORT(sc4j_debug_remove_breakpoint)
void sc4j_debug_remove_breakpoint(int32_t id)
{
    sc4j_debugger_remove_breakpoint(sc4j_context, id);
}

/* Removes every breakpoint and disables the debugger with no step and no pause on errors. */
SC4J_EXPORT(sc4j_debug_clear)
void sc4j_debug_clear(void)
{
    sc4j_debugger_clear(sc4j_context);
}

/* Returns the paused frames of bytecode functions whose files are not skipped, innermost first, as an array of plain objects: id, functionName,
   fileName, line and column (from 1). */
SC4J_EXPORT(sc4j_debug_get_frames)
JSValue sc4j_debug_get_frames(void)
{
    return sc4j_debugger_get_frames(sc4j_context);
}

/* Returns a scope of a paused frame: a new object of its arguments and local variables (0) or of its closure variables (1) without
   uninitialized ones, or its this value (2); undefined for an unknown frame. */
SC4J_EXPORT(sc4j_debug_get_scope)
JSValue sc4j_debug_get_scope(uint32_t frame_id, int32_t kind)
{
    return sc4j_debugger_get_scope(sc4j_context, frame_id, kind);
}

/* Writes the own data properties of an object back into the variables of the same names of a scope of a paused frame, of the variables that
   share a name into the one that the scope object shows; constants stay. Returns 0, or -1 with an exception pending. */
SC4J_EXPORT(sc4j_debug_set_scope)
int32_t sc4j_debug_set_scope(uint32_t frame_id, int32_t kind, JSValueConst object)
{
    return sc4j_debugger_set_scope(sc4j_context, frame_id, kind, object);
}

/* Returns the first line (from 1) at or after a line of a file where a breakpoint pauses: a line with code of a function of the file that is
   alive and whose lines reach over the line; -1 if none, or -2 with an exception pending. */
SC4J_EXPORT(sc4j_debug_find_line)
int32_t sc4j_debug_find_line(const char *file_name, uint32_t length, int32_t line)
{
    return sc4j_debugger_find_line(sc4j_context, file_name, length, line);
}

/* Returns the intrinsic eval, whose call by the name eval evaluates code in the scope of the call. */
SC4J_EXPORT(sc4j_debug_get_eval)
JSValue sc4j_debug_get_eval(void)
{
    return sc4j_debugger_get_eval(sc4j_context);
}

/* Returns the thrown value of an exception pause, undefined otherwise. */
SC4J_EXPORT(sc4j_debug_get_exception)
JSValue sc4j_debug_get_exception(void)
{
    return sc4j_debugger_get_exception(sc4j_context);
}
#endif
