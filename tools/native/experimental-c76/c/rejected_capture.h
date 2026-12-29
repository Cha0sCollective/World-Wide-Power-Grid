#pragma once
#include "sparse.h"
/* Diagnostic only: never changes the equation, answer or rejection outcome. */
void wwpg_capture_rejected(const sparsematrix_t *matrix, const double *rhs,
                          const double *answer, const double *residual, int status);
