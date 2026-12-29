#pragma once
/* Local experimental ABI only. Not part of WWPG or PG's public API. */
#include "sparse.h"
#include "klu.h"
typedef struct wwpg_klu {
    klu_common common;
    klu_symbolic *symbolic;
    klu_numeric *numeric;
    double *result, *correction;
    int32_t *row_layout;
    int result_valid;
    struct panel_plan *panels;
    int wide_declined; /* Valid wide layout skipped on cost alone. Owner-local. */
    const struct cut_plan *plan;
    double *block;
    int32_t *maps;
    const struct observation *layout;
    struct row_groups *groups;
    struct {int32_t i,col;} *low_terms;
    int32_t low_seen,low_count;
    struct wide_plan *wide;
} wwpg_klu;
void wwpg_klu_free(sparsematrix_t *matrix);
int wwpg_klu_factor(sparsematrix_t *matrix);
int wwpg_klu_solve(sparsematrix_t *matrix, SuperMatrix *rhs);
int wwpg_klu_ready(sparsematrix_t *matrix);
