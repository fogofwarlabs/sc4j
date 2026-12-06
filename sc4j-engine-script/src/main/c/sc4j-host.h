/*
 * The host hooks of the SC4J QuickJS build that the patched QuickJS sources call: the clock of Date, the random bits of Math.random
 * (imports of the module "sc4j") and the seed of a new context (set by sc4j_init in sc4j-host.c).
 */
#ifndef SC4J_HOST_H
#define SC4J_HOST_H

#include <stdint.h>

/* Returns the time of Date.now and new Date() in milliseconds since 1970-01-01T00:00:00Z. */
__attribute__((import_module("sc4j"), import_name("date_now")))
int64_t sc4j_date_now(void);

/* Returns the next 64 random bits of Math.random. */
__attribute__((import_module("sc4j"), import_name("next_random")))
uint64_t sc4j_next_random(void);

/* Returns the seed of the random state and the hash seed of a new context. */
uint64_t sc4j_context_seed(void);

#endif
