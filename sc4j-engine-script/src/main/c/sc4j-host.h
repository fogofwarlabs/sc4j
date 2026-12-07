/*
 * The host hooks of the SC4J QuickJS build that the patched QuickJS sources call or define: the clock of Date, the random bits of
 * Math.random (imports of the module "sc4j"), the seed of a new context and the error of a lack of memory (set by sc4j_init in
 * sc4j-host.c), the interrupt counter of a context, from which sc4j-host.c counts the steps of the running code, and the stack of the last
 * thrown value that is no object.
 */
#ifndef SC4J_HOST_H
#define SC4J_HOST_H

#include <stdint.h>

#include "quickjs.h"

/* The interrupt polls between two calls of the interrupt handler, the initial value of the interrupt counter of QuickJS. */
#define SC4J_INTERRUPT_INTERVAL 10000

/* Returns the time of Date.now and new Date() in milliseconds since 1970-01-01T00:00:00Z. */
__attribute__((import_module("sc4j"), import_name("date_now")))
int64_t sc4j_date_now(void);

/* Returns the next 64 random bits of Math.random. */
__attribute__((import_module("sc4j"), import_name("next_random")))
uint64_t sc4j_next_random(void);

/* Returns the seed of the random state and the hash seed of a new context. */
uint64_t sc4j_context_seed(void);

/* Makes the pending exception of a lack of memory an error that no catch of a script stops; an exception that is no object, thrown when no
   new error fits, becomes the error of sc4j_init. */
void sc4j_mark_out_of_memory(JSContext *ctx);

/* Returns the stack of value (an owned string) if it is the last thrown value that is no object, as an error has it; undefined
   otherwise. */
JSValue sc4j_find_thrown_stack(JSContext *ctx, JSValueConst value);

/* Sets the interrupt counter of a context to a whole interval. */
void sc4j_reset_interrupt_counter(JSContext *ctx);

/* Returns the interrupt polls of a context since its interrupt counter was last set to a whole interval. */
int sc4j_get_interrupt_polls(JSContext *ctx);

#ifdef SC4J_DEBUGGER
/* The debug build: the steps of the running call, kept across a pause (sc4j-host.c), and the debugger (sc4j-debugger.c). */

/* Returns the steps since sc4j_reset_steps. */
uint64_t sc4j_get_steps(void);

/* Sets the steps since sc4j_reset_steps. */
void sc4j_set_steps(uint64_t steps);

/* Sets the interrupt polls of a context since its interrupt counter was last set to a whole interval. */
void sc4j_set_interrupt_polls(JSContext *ctx, int polls);

void sc4j_debugger_set_enabled(int enabled);
void sc4j_debugger_set_step(int mode);
void sc4j_debugger_set_exceptions(int mode);
void sc4j_debugger_set_breakpoints_active(int active);
void sc4j_debugger_update_files(void);
int sc4j_debugger_add_breakpoint(JSContext *ctx, int32_t id, const char *file_name, uint32_t length, int line);
void sc4j_debugger_remove_breakpoint(JSContext *ctx, int32_t id);
void sc4j_debugger_clear(JSContext *ctx);
JSValue sc4j_debugger_get_frames(JSContext *ctx);
JSValue sc4j_debugger_get_scope(JSContext *ctx, uint32_t frame_id, int kind);
int sc4j_debugger_set_scope(JSContext *ctx, uint32_t frame_id, int kind, JSValueConst object);
int sc4j_debugger_find_line(JSContext *ctx, const char *file_name, uint32_t length, int line);
JSValue sc4j_debugger_get_eval(JSContext *ctx);
JSValue sc4j_debugger_get_exception(JSContext *ctx);
#endif

#endif
