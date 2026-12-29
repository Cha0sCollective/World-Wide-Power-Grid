/* Private to a single, synchronous NativeMNA step. Only the verified stamp
 * writer can renew the revision. No coefficients, solutions or JNI handles. */
#pragma once
#include <stdint.h>
enum { P3_MIN=32, P3_ROWS=2048, P3_ENTRIES=8192 };
enum { STEP_REFRESH_MAX=1900, STEP_EDGES_MAX=512 };
typedef struct {
    struct pivot_tracker **tracking;
    const struct observation *choice;
    int sampled;
    const int *slots;
    int span;
    /* Same lifetime as the assembly map, invalidated on each new plan.
       Only positions and predicates. No prior voltages or RHS snapshot. */
    unsigned char dirty[P3_ROWS];
    uint16_t offsets[P3_ROWS],after3,after4,end;
    unsigned checked,seed_flags;
    int state; /* 0: needs full assembly, 1: ready, -1: use ordinary path */
    const struct cut_plan *plan;
    uint16_t reads, terms;
    unsigned flags;
    struct {uint16_t from,to;} load[STEP_REFRESH_MAX];
    uint16_t sub[STEP_EDGES_MAX];
} step_mask;
int slot_range_valid(const sparsematrix_t *m);
step_mask *step_access(const sparsematrix_t *matrix);
