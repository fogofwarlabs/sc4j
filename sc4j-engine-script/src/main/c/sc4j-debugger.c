/*
 * The debugger of the SC4J QuickJS debug build (compiled with SC4J_DEBUGGER), included at the end of quickjs.c for its internals; the entry
 * points of sc4j-host.c call it.
 *
 * Positions: a position is a line of a frame of a bytecode function. While the debugger is active the interpreter calls sc4j_debugger_check
 * before every instruction; an instruction starts a new position when its line differs from the last line the frame ran or when the code
 * jumped back. At a new position of a function whose file the host does not skip (the import debug_skip_file, asked once per function and
 * file generation), the debugger pauses for a pause request, for a step (into: any new position; over: one of the stepping frame or of a
 * frame below it; out: one of a frame below the stepping frame) or for an active breakpoint on the line. While the debugger is enabled, a
 * debugger statement pauses, and a thrown error pauses once per throw at the frame that throws it (all errors) or at the last frame of the
 * scripts that it leaves without a catch (uncaught errors); errors that no catch stops never pause.
 *
 * A pause calls the import debug_pause, which returns when the host resumes. The steps of the running call, its pending exception, its error
 * backtrace and the throw state are kept across the pause; no hook runs within it. The host reads the paused frames, copies the variables of
 * a frame into objects and back (of the variables that share a name, the last one that has a value), and evaluates code with the intrinsic
 * eval.
 */

/* The step modes. */
#define SC4J_STEP_NONE 0
#define SC4J_STEP_INTO 1
#define SC4J_STEP_OVER 2
#define SC4J_STEP_OUT 3
#define SC4J_STEP_PAUSE 4

/* The reasons of a pause, the codes of ScriptPause.Reason of the host. */
#define SC4J_PAUSE_BREAKPOINT 0
#define SC4J_PAUSE_STEP 1
#define SC4J_PAUSE_REQUEST 2
#define SC4J_PAUSE_DEBUGGER_STATEMENT 3
#define SC4J_PAUSE_EXCEPTION 4

/* The exception modes, the codes of ScriptDebugger.ExceptionPause of the host. */
#define SC4J_EXCEPTIONS_NONE 0
#define SC4J_EXCEPTIONS_UNCAUGHT 1
#define SC4J_EXCEPTIONS_ALL 2

/* The scopes of a frame: its arguments and local variables, the variables of its closure, and its this value. */
#define SC4J_SCOPE_LOCAL 0
#define SC4J_SCOPE_CLOSURE 1
#define SC4J_SCOPE_THIS 2

/* The longest file or variable name the debugger compares; a longer one is cut. */
#define SC4J_NAME_BUFFER_SIZE 1024

/* A breakpoint: its host id, the file name as an atom and the line. */
typedef struct SC4JBreakpoint {
    int32_t id;
    JSAtom file_name;
    int line;
} SC4JBreakpoint;

/* Pauses until the host resumes. */
__attribute__((import_module("sc4j"), import_name("debug_pause")))
void sc4j_debug_pause_host(int32_t reason, int32_t breakpoint_id);

/* Returns nonzero if the debugger skips the functions of a file: no pause and no frame in the paused frames. */
__attribute__((import_module("sc4j"), import_name("debug_skip_file")))
int32_t sc4j_debug_skip_file(const char *file_name, uint32_t length);

static int sc4j_debug_enabled;
static int sc4j_debug_step;
static int sc4j_debug_step_depth;
static int sc4j_debug_exceptions;
static int sc4j_debug_breakpoints_active = 1;

/* The generation of the skipped files and the breakpoints, which a function's cached flags belong to; a new function has generation 0. */
static uint32_t sc4j_debug_generation = 1;

static SC4JBreakpoint *sc4j_breakpoints;
static int sc4j_breakpoint_count;
static int sc4j_breakpoint_capacity;

/* The pause that runs: its innermost frame, the depth of the stack at it, the pending exception of an exception pause and the instruction
   that paused, which a debugger statement right after it at the same instruction does not repeat. */
static int sc4j_debug_paused;
static JSStackFrame *sc4j_debug_pause_frame;
static int sc4j_debug_pause_depth;
static JSValue sc4j_debug_exception = JS_UNINITIALIZED;
static const uint8_t *sc4j_debug_last_pc;

static void sc4j_debug_update_active(void)
{
    sc4j_debug_active = sc4j_debug_enabled &&
        (sc4j_debug_step != SC4J_STEP_NONE || (sc4j_debug_breakpoints_active && sc4j_breakpoint_count > 0));
}

static int sc4j_debug_get_depth(JSStackFrame *sf)
{
    int depth;

    for (depth = 0; sf != NULL; sf = sf->prev_frame)
        depth++;
    return depth;
}

/* Returns the bytecode of a frame, NULL for a frame of a native function. */
static JSFunctionBytecode *sc4j_debug_get_bytecode(JSStackFrame *sf)
{
    JSObject *p;

    if (JS_VALUE_GET_TAG(sf->cur_func) != JS_TAG_OBJECT)
        return NULL;
    p = JS_VALUE_GET_OBJ(sf->cur_func);
    return js_class_has_bytecode(p->class_id) ? p->u.func.function_bytecode : NULL;
}

/* Updates the cached flags of a function to the current generation: whether its file is skipped and whether a breakpoint is in its file. */
static void sc4j_debug_update_function(JSContext *ctx, JSFunctionBytecode *b)
{
    char name[SC4J_NAME_BUFFER_SIZE];
    const char *text;
    int i;

    b->sc4j_generation = sc4j_debug_generation;
    text = JS_AtomGetStr(ctx, name, sizeof(name), b->filename);
    b->sc4j_skipped = sc4j_debug_skip_file(text, strlen(text)) != 0;
    b->sc4j_has_breakpoints = 0;
    for (i = 0; i < sc4j_breakpoint_count; i++) {
        if (sc4j_breakpoints[i].file_name == b->filename) {
            b->sc4j_has_breakpoints = 1;
            break;
        }
    }
}

/* Returns whether a function is skipped, after bringing its flags to the current generation. */
static int sc4j_debug_is_skipped(JSContext *ctx, JSFunctionBytecode *b)
{
    if (b->sc4j_generation != sc4j_debug_generation)
        sc4j_debug_update_function(ctx, b);
    return b->sc4j_skipped;
}

/* Returns whether an opcode stores the top of the stack in a variable and keeps it, the merge of a store with a following read of the same
   variable. */
static int sc4j_debug_is_kept_store(unsigned int op)
{
    switch (op) {
    case OP_set_loc:
    case OP_set_loc8:
    case OP_set_loc0:
    case OP_set_loc1:
    case OP_set_loc2:
    case OP_set_loc3:
    case OP_set_arg:
    case OP_set_arg0:
    case OP_set_arg1:
    case OP_set_arg2:
    case OP_set_arg3:
    case OP_set_var_ref:
    case OP_set_var_ref0:
    case OP_set_var_ref1:
    case OP_set_var_ref2:
    case OP_set_var_ref3:
        return 1;
    default:
        return 0;
    }
}

/* Moves a kept store that starts a line to the line before it: the store ends the statement of that line, the read starts the new one. */
static void sc4j_debug_join_kept_stores(JSFunctionBytecode *b, int32_t *lines)
{
    uint32_t pc;
    uint32_t end;
    uint32_t length;
    unsigned int op;

    length = (uint32_t)b->byte_code_len;
    pc = 0;
    while (pc < length) {
        op = b->byte_code_buf[pc];
        end = min_uint32(pc + short_opcode_info(op).size, length);
        if (pc > 0 && lines[pc] != lines[pc - 1] && sc4j_debug_is_kept_store(op)) {
            for (; pc < end; pc++)
                lines[pc] = lines[pc - 1];
        }
        pc = end;
    }
}

/* Creates the line of every bytecode offset of a function from its pc2line table. Returns the table, or NULL if no memory is left. */
static int32_t *sc4j_debug_create_lines(JSFunctionBytecode *b)
{
    const uint8_t *p;
    const uint8_t *p_end;
    int32_t *lines;
    uint32_t pc;
    uint32_t filled;
    uint32_t value;
    int32_t delta;
    unsigned int op;
    int line;
    int next_line;
    int ret;

    lines = malloc(sizeof(int32_t) * max_int(b->byte_code_len, 1));
    if (lines == NULL)
        return NULL;
    pc = 0;
    filled = 0;
    line = b->line_num;
    p = b->pc2line_buf;
    p_end = p != NULL ? p + b->pc2line_len : NULL;
    while (p != NULL && p < p_end) {
        op = *p++;
        if (op == 0) {
            ret = get_leb128(&value, p, p_end);
            if (ret < 0)
                break;
            pc += value;
            p += ret;
            ret = get_sleb128(&delta, p, p_end);
            if (ret < 0)
                break;
            p += ret;
            next_line = line + delta;
        } else {
            op -= PC2LINE_OP_FIRST;
            pc += op / PC2LINE_RANGE;
            next_line = line + (op % PC2LINE_RANGE) + PC2LINE_BASE;
        }
        ret = get_sleb128(&delta, p, p_end);
        if (ret < 0)
            break;
        p += ret;
        for (; filled < pc && filled < (uint32_t)b->byte_code_len; filled++)
            lines[filled] = line;
        line = next_line;
    }
    for (; filled < (uint32_t)b->byte_code_len; filled++)
        lines[filled] = line;
    sc4j_debug_join_kept_stores(b, lines);
    b->sc4j_lines = lines;
    return lines;
}

static void sc4j_debug_free_lines(JSFunctionBytecode *b)
{
    free(b->sc4j_lines);
}

/* Pauses at a frame until the host resumes, keeping the steps, the pending exception, the error backtrace and the throw state. */
static void sc4j_debug_pause(JSContext *ctx, JSStackFrame *sf, int reason, int32_t breakpoint_id)
{
    JSRuntime *rt;
    JSValue exception;
    JSValue back_trace;
    uint64_t steps;
    int exception_seen;

    rt = ctx->rt;
    steps = sc4j_get_steps();
    exception = rt->current_exception;
    rt->current_exception = JS_UNINITIALIZED;
    back_trace = ctx->error_back_trace;
    ctx->error_back_trace = JS_UNDEFINED;
    exception_seen = sc4j_debug_exception_seen;
    sc4j_debug_paused = 1;
    sc4j_debug_pause_frame = sf;
    sc4j_debug_pause_depth = sc4j_debug_get_depth(rt->current_stack_frame);
    sc4j_debug_exception = exception;
    sc4j_debug_step = SC4J_STEP_NONE;
    sc4j_debug_update_active();
    sc4j_debug_pause_host(reason, breakpoint_id);
    sc4j_debug_paused = 0;
    sc4j_debug_pause_frame = NULL;
    sc4j_debug_exception = JS_UNINITIALIZED;
    JS_FreeValue(ctx, rt->current_exception);
    rt->current_exception = exception;
    JS_FreeValue(ctx, ctx->error_back_trace);
    ctx->error_back_trace = back_trace;
    sc4j_debug_exception_seen = exception_seen;
    sc4j_set_steps(steps);
    sc4j_debug_update_active();
}

static void sc4j_debug_check(JSContext *ctx, JSStackFrame *sf, JSFunctionBytecode *b, const uint8_t *pc)
{
    uint32_t offset;
    int32_t breakpoint_id;
    int line;
    int reason;
    int depth;
    int i;

    sc4j_debug_last_pc = NULL;
    if (sc4j_debug_paused || sc4j_debug_is_skipped(ctx, b))
        return;
    if (b->sc4j_lines == NULL && sc4j_debug_create_lines(b) == NULL)
        return;
    offset = pc - b->byte_code_buf;
    line = b->sc4j_lines[offset];
    if (line == sf->sc4j_line && offset > sf->sc4j_offset) {
        sf->sc4j_offset = offset;
        return;
    }
    sf->sc4j_line = line;
    sf->sc4j_offset = offset;
    reason = -1;
    breakpoint_id = 0;
    switch (sc4j_debug_step) {
    case SC4J_STEP_INTO:
        reason = SC4J_PAUSE_STEP;
        break;
    case SC4J_STEP_PAUSE:
        reason = SC4J_PAUSE_REQUEST;
        break;
    case SC4J_STEP_OVER:
    case SC4J_STEP_OUT:
        depth = sc4j_debug_get_depth(ctx->rt->current_stack_frame);
        if (depth < sc4j_debug_step_depth || (sc4j_debug_step == SC4J_STEP_OVER && depth == sc4j_debug_step_depth))
            reason = SC4J_PAUSE_STEP;
        break;
    default:
        break;
    }
    if (reason < 0 && sc4j_debug_breakpoints_active && b->sc4j_has_breakpoints) {
        for (i = 0; i < sc4j_breakpoint_count; i++) {
            if (sc4j_breakpoints[i].file_name == b->filename && sc4j_breakpoints[i].line == line) {
                reason = SC4J_PAUSE_BREAKPOINT;
                breakpoint_id = sc4j_breakpoints[i].id;
                break;
            }
        }
    }
    if (reason < 0)
        return;
    sf->cur_pc = (uint8_t *)pc + 1;
    sc4j_debug_pause(ctx, sf, reason, breakpoint_id);
    sc4j_debug_last_pc = pc;
}

static void sc4j_debug_check_exception(JSContext *ctx, JSStackFrame *sf, JSFunctionBytecode *b, const uint8_t *pc,
                                       JSValue *stack_buf, JSValue *sp)
{
    JSStackFrame *caller;
    JSFunctionBytecode *caller_b;
    JSValue *value;

    if (!sc4j_debug_enabled || sc4j_debug_exceptions == SC4J_EXCEPTIONS_NONE || sc4j_debug_paused || sc4j_debug_exception_seen ||
        JS_IsUncatchableError(ctx->rt->current_exception) || sc4j_debug_is_skipped(ctx, b))
        return;
    if (sc4j_debug_exceptions == SC4J_EXCEPTIONS_UNCAUGHT) {
        for (value = sp; value > stack_buf; value--) {
            if (JS_VALUE_GET_TAG(value[-1]) == JS_TAG_CATCH_OFFSET && JS_VALUE_GET_INT(value[-1]) != 0)
                return;
        }
        for (caller = sf->prev_frame; caller != NULL; caller = caller->prev_frame) {
            caller_b = sc4j_debug_get_bytecode(caller);
            if (caller_b == NULL)
                continue;
            if (!sc4j_debug_is_skipped(ctx, caller_b))
                return;
            break;
        }
    }
    sc4j_debug_exception_seen = 1;
    sf->cur_pc = (uint8_t *)pc;
    sc4j_debug_pause(ctx, sf, SC4J_PAUSE_EXCEPTION, 0);
}

static void sc4j_debug_statement(JSContext *ctx, JSStackFrame *sf, JSFunctionBytecode *b, const uint8_t *pc)
{
    int repeated;

    repeated = pc - 1 == sc4j_debug_last_pc;
    sc4j_debug_last_pc = NULL;
    if (!sc4j_debug_enabled || sc4j_debug_paused || repeated || sc4j_debug_is_skipped(ctx, b))
        return;
    sf->cur_pc = (uint8_t *)pc;
    sc4j_debug_pause(ctx, sf, SC4J_PAUSE_DEBUGGER_STATEMENT, 0);
}

void sc4j_set_interrupt_polls(JSContext *ctx, int polls)
{
    ctx->interrupt_counter = JS_INTERRUPT_COUNTER_INIT - polls;
}

void sc4j_debugger_set_enabled(int enabled)
{
    sc4j_debug_enabled = enabled != 0;
    sc4j_debug_update_active();
}

void sc4j_debugger_set_step(int mode)
{
    sc4j_debug_step = mode;
    sc4j_debug_step_depth = sc4j_debug_pause_depth;
    sc4j_debug_update_active();
}

void sc4j_debugger_set_exceptions(int mode)
{
    sc4j_debug_exceptions = mode;
}

void sc4j_debugger_set_breakpoints_active(int active)
{
    sc4j_debug_breakpoints_active = active != 0;
    sc4j_debug_update_active();
}

void sc4j_debugger_update_files(void)
{
    sc4j_debug_generation++;
}

int sc4j_debugger_add_breakpoint(JSContext *ctx, int32_t id, const char *file_name, uint32_t length, int line)
{
    SC4JBreakpoint *breakpoints;
    JSAtom atom;
    int capacity;

    if (sc4j_breakpoint_count == sc4j_breakpoint_capacity) {
        capacity = sc4j_breakpoint_capacity < 8 ? 8 : sc4j_breakpoint_capacity * 2;
        breakpoints = realloc(sc4j_breakpoints, sizeof(SC4JBreakpoint) * capacity);
        if (breakpoints == NULL) {
            JS_ThrowOutOfMemory(ctx);
            return -1;
        }
        sc4j_breakpoints = breakpoints;
        sc4j_breakpoint_capacity = capacity;
    }
    atom = JS_NewAtomLen(ctx, file_name, length);
    if (atom == JS_ATOM_NULL)
        return -1;
    sc4j_breakpoints[sc4j_breakpoint_count].id = id;
    sc4j_breakpoints[sc4j_breakpoint_count].file_name = atom;
    sc4j_breakpoints[sc4j_breakpoint_count].line = line;
    sc4j_breakpoint_count++;
    sc4j_debug_generation++;
    sc4j_debug_update_active();
    return 0;
}

void sc4j_debugger_remove_breakpoint(JSContext *ctx, int32_t id)
{
    int i;

    for (i = 0; i < sc4j_breakpoint_count; i++) {
        if (sc4j_breakpoints[i].id == id) {
            JS_FreeAtom(ctx, sc4j_breakpoints[i].file_name);
            sc4j_breakpoints[i] = sc4j_breakpoints[--sc4j_breakpoint_count];
            sc4j_debug_generation++;
            break;
        }
    }
    sc4j_debug_update_active();
}

void sc4j_debugger_clear(JSContext *ctx)
{
    int i;

    for (i = 0; i < sc4j_breakpoint_count; i++)
        JS_FreeAtom(ctx, sc4j_breakpoints[i].file_name);
    sc4j_breakpoint_count = 0;
    sc4j_debug_enabled = 0;
    sc4j_debug_step = SC4J_STEP_NONE;
    sc4j_debug_exceptions = SC4J_EXCEPTIONS_NONE;
    sc4j_debug_breakpoints_active = 1;
    sc4j_debug_generation++;
    sc4j_debug_update_active();
}

/* Returns whether a variable name is one a scope shows: not empty, no internal name (<...>, this, new.target, this.active_func). */
static int sc4j_debug_is_variable(JSContext *ctx, JSAtom atom)
{
    char name[SC4J_NAME_BUFFER_SIZE];
    const char *text;

    if (atom == JS_ATOM_NULL || atom == JS_ATOM_this)
        return 0;
    text = JS_AtomGetStr(ctx, name, sizeof(name), atom);
    return text[0] != '\0' && text[0] != '<' && strchr(text, '.') == NULL;
}

/* Finds a paused frame of a bytecode function by its id, which is its address. */
static JSStackFrame *sc4j_debug_find_frame(uint32_t id)
{
    JSStackFrame *sf;

    for (sf = sc4j_debug_pause_frame; sf != NULL; sf = sf->prev_frame) {
        if ((uint32_t)(uintptr_t)sf == id)
            return sc4j_debug_get_bytecode(sf) != NULL ? sf : NULL;
    }
    return NULL;
}

/* Returns the slot of an argument or local variable of a frame. */
static JSValue *sc4j_debug_get_variable(JSStackFrame *sf, JSFunctionBytecode *b, int index)
{
    return index < b->arg_count ? &sf->arg_buf[index] : &sf->var_buf[index - b->arg_count];
}

/* Returns the slot of a closure variable of a frame, NULL if it has none. */
static JSValue *sc4j_debug_get_closure_variable(JSStackFrame *sf, int index)
{
    JSObject *p;
    JSVarRef *var_ref;

    p = JS_VALUE_GET_OBJ(sf->cur_func);
    var_ref = p->u.func.var_refs != NULL ? p->u.func.var_refs[index] : NULL;
    return var_ref != NULL ? var_ref->pvalue : NULL;
}

/* Returns the this value of a frame: the captured this of an arrow function or of a function that an arrow function captures this of, else
   the this value of the call. */
static JSValue sc4j_debug_get_this(JSStackFrame *sf, JSFunctionBytecode *b)
{
    JSValue *slot;
    int i;

    for (i = 0; b->vardefs != NULL && i < b->arg_count + b->var_count; i++) {
        slot = sc4j_debug_get_variable(sf, b, i);
        if (b->vardefs[i].var_name == JS_ATOM_this && !JS_IsUninitialized(*slot))
            return js_dup(*slot);
    }
    for (i = 0; i < b->closure_var_count; i++) {
        slot = sc4j_debug_get_closure_variable(sf, i);
        if (b->closure_var[i].var_name == JS_ATOM_this && slot != NULL && !JS_IsUninitialized(*slot))
            return js_dup(*slot);
    }
    return js_dup(sf->sc4j_this);
}

JSValue sc4j_debugger_get_frames(JSContext *ctx)
{
    JSStackFrame *sf;
    JSFunctionBytecode *b;
    JSValue frames;
    JSValue frame;
    const char *function_name;
    uint32_t index;
    int line;
    int column;

    frames = JS_NewArray(ctx);
    if (JS_IsException(frames))
        return frames;
    index = 0;
    for (sf = sc4j_debug_pause_frame; sf != NULL; sf = sf->prev_frame) {
        b = sc4j_debug_get_bytecode(sf);
        if (b == NULL || sc4j_debug_is_skipped(ctx, b))
            continue;
        column = b->col_num;
        line = sf->cur_pc != NULL ? find_line_num(ctx, b, sf->cur_pc - b->byte_code_buf - 1, &column) : b->line_num;
        function_name = get_func_name(ctx, sf->cur_func);
        frame = JS_NewObject(ctx);
        if (JS_IsException(frame) ||
            JS_DefinePropertyValueStr(ctx, frame, "id", js_int32((int32_t)(uintptr_t)sf), JS_PROP_C_W_E) < 0 ||
            JS_DefinePropertyValueStr(ctx, frame, "functionName", JS_NewString(ctx, function_name != NULL ? function_name : ""),
                                      JS_PROP_C_W_E) < 0 ||
            JS_DefinePropertyValueStr(ctx, frame, "fileName",
                                      b->filename != JS_ATOM_NULL ? JS_AtomToString(ctx, b->filename) : JS_NewString(ctx, ""),
                                      JS_PROP_C_W_E) < 0 ||
            JS_DefinePropertyValueStr(ctx, frame, "line", js_int32(line), JS_PROP_C_W_E) < 0 ||
            JS_DefinePropertyValueStr(ctx, frame, "column", js_int32(column), JS_PROP_C_W_E) < 0 ||
            JS_DefinePropertyValueUint32(ctx, frames, index++, frame, JS_PROP_C_W_E) < 0) {
            if (function_name != NULL)
                JS_FreeCString(ctx, function_name);
            JS_FreeValue(ctx, frame);
            JS_FreeValue(ctx, frames);
            return JS_EXCEPTION;
        }
        if (function_name != NULL)
            JS_FreeCString(ctx, function_name);
    }
    return frames;
}

JSValue sc4j_debugger_get_scope(JSContext *ctx, uint32_t frame_id, int kind)
{
    JSStackFrame *sf;
    JSFunctionBytecode *b;
    JSValue object;
    JSValue *slot;
    JSAtom name;
    int i;

    sf = sc4j_debug_find_frame(frame_id);
    if (sf == NULL)
        return JS_UNDEFINED;
    b = sc4j_debug_get_bytecode(sf);
    if (kind == SC4J_SCOPE_THIS)
        return sc4j_debug_get_this(sf, b);
    object = JS_NewObjectProto(ctx, JS_NULL);
    if (JS_IsException(object))
        return object;
    if (kind == SC4J_SCOPE_LOCAL) {
        for (i = 0; b->vardefs != NULL && i < b->arg_count + b->var_count; i++) {
            name = b->vardefs[i].var_name;
            slot = sc4j_debug_get_variable(sf, b, i);
            if (!sc4j_debug_is_variable(ctx, name) || JS_IsUninitialized(*slot))
                continue;
            if (JS_DefinePropertyValue(ctx, object, name, js_dup(*slot), JS_PROP_C_W_E) < 0)
                goto fail;
        }
    } else {
        for (i = 0; i < b->closure_var_count; i++) {
            name = b->closure_var[i].var_name;
            slot = sc4j_debug_get_closure_variable(sf, i);
            if (slot == NULL || !sc4j_debug_is_variable(ctx, name) || JS_IsUninitialized(*slot))
                continue;
            if (JS_DefinePropertyValue(ctx, object, name, js_dup(*slot), JS_PROP_C_W_E) < 0)
                goto fail;
        }
    }
    return object;
fail:
    JS_FreeValue(ctx, object);
    return JS_EXCEPTION;
}

/* Returns whether a later argument or local variable of a frame has the same name and a value, so that a scope object shows that one. */
static int sc4j_debug_is_shadowed_variable(JSStackFrame *sf, JSFunctionBytecode *b, int index)
{
    int i;

    for (i = index + 1; i < b->arg_count + b->var_count; i++) {
        if (b->vardefs[i].var_name == b->vardefs[index].var_name && !JS_IsUninitialized(*sc4j_debug_get_variable(sf, b, i)))
            return 1;
    }
    return 0;
}

/* Returns whether a later closure variable of a frame has the same name and a value, so that a scope object shows that one. */
static int sc4j_debug_is_shadowed_closure_variable(JSStackFrame *sf, JSFunctionBytecode *b, int index)
{
    JSValue *slot;
    int i;

    for (i = index + 1; i < b->closure_var_count; i++) {
        slot = sc4j_debug_get_closure_variable(sf, i);
        if (b->closure_var[i].var_name == b->closure_var[index].var_name && slot != NULL && !JS_IsUninitialized(*slot))
            return 1;
    }
    return 0;
}

/* Replaces the value of a variable with the own data property of the same name of an object, if it has one. Returns 0, or -1 with an
   exception pending. */
static int sc4j_debug_write_variable(JSContext *ctx, JSValueConst object, JSAtom name, JSValue *slot)
{
    JSPropertyDescriptor descriptor;
    int found;

    found = JS_GetOwnProperty(ctx, &descriptor, object, name);
    if (found <= 0)
        return found;
    if (!(descriptor.flags & JS_PROP_GETSET) && !js_same_value(ctx, descriptor.value, *slot)) {
        JS_FreeValue(ctx, *slot);
        *slot = js_dup(descriptor.value);
    }
    JS_FreeValue(ctx, descriptor.value);
    JS_FreeValue(ctx, descriptor.getter);
    JS_FreeValue(ctx, descriptor.setter);
    return 0;
}

int sc4j_debugger_set_scope(JSContext *ctx, uint32_t frame_id, int kind, JSValueConst object)
{
    JSStackFrame *sf;
    JSFunctionBytecode *b;
    JSValue *slot;
    JSAtom name;
    int i;

    sf = sc4j_debug_find_frame(frame_id);
    if (sf == NULL || !JS_IsObject(object))
        return 0;
    b = sc4j_debug_get_bytecode(sf);
    if (kind == SC4J_SCOPE_LOCAL) {
        for (i = 0; b->vardefs != NULL && i < b->arg_count + b->var_count; i++) {
            name = b->vardefs[i].var_name;
            slot = sc4j_debug_get_variable(sf, b, i);
            if (b->vardefs[i].is_const || !sc4j_debug_is_variable(ctx, name) || JS_IsUninitialized(*slot) ||
                sc4j_debug_is_shadowed_variable(sf, b, i))
                continue;
            if (sc4j_debug_write_variable(ctx, object, name, slot) < 0)
                return -1;
        }
    } else if (kind == SC4J_SCOPE_CLOSURE) {
        for (i = 0; i < b->closure_var_count; i++) {
            name = b->closure_var[i].var_name;
            slot = sc4j_debug_get_closure_variable(sf, i);
            if (slot == NULL || b->closure_var[i].is_const || !sc4j_debug_is_variable(ctx, name) || JS_IsUninitialized(*slot) ||
                sc4j_debug_is_shadowed_closure_variable(sf, b, i))
                continue;
            if (sc4j_debug_write_variable(ctx, object, name, slot) < 0)
                return -1;
        }
    }
    return 0;
}

/* Returns the first line at or after a line of a file where a function of the file that is alive and whose lines reach over the line has
   code, -1 if none, or -2 with an exception pending. */
int sc4j_debugger_find_line(JSContext *ctx, const char *file_name, uint32_t length, int line)
{
    struct list_head *el;
    JSGCObjectHeader *gp;
    JSFunctionBytecode *b;
    JSAtom atom;
    int32_t *lines;
    uint32_t pc;
    int last;
    int found;

    atom = JS_NewAtomLen(ctx, file_name, length);
    if (atom == JS_ATOM_NULL)
        return -2;
    found = -1;
    list_for_each(el, &ctx->rt->gc_obj_list) {
        gp = list_entry(el, JSGCObjectHeader, link);
        if (JS_GC_TYPE(gp) != JS_GC_OBJ_TYPE_FUNCTION_BYTECODE)
            continue;
        b = (JSFunctionBytecode *)gp;
        if (b->filename != atom || b->byte_code_len <= 0 || line < b->line_num)
            continue;
        lines = b->sc4j_lines != NULL ? b->sc4j_lines : sc4j_debug_create_lines(b);
        if (lines == NULL)
            continue;
        last = b->line_num;
        for (pc = 0; pc < (uint32_t)b->byte_code_len; pc++)
            last = max_int(last, lines[pc]);
        if (line > last)
            continue;
        for (pc = 0; pc < (uint32_t)b->byte_code_len; pc++) {
            if (lines[pc] >= line && (found < 0 || lines[pc] < found))
                found = lines[pc];
        }
    }
    JS_FreeAtom(ctx, atom);
    return found;
}

JSValue sc4j_debugger_get_eval(JSContext *ctx)
{
    return js_dup(ctx->eval_obj);
}

JSValue sc4j_debugger_get_exception(JSContext *ctx)
{
    return JS_IsUninitialized(sc4j_debug_exception) ? JS_UNDEFINED : js_dup(sc4j_debug_exception);
}
