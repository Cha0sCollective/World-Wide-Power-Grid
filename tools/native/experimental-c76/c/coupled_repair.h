/* Final-failure correction for a small set of coupled equations. The existing
 * full-matrix certificate is the sole acceptance test. No storage survives a call. */
#include <fenv.h>
#include <xmmintrin.h>

enum { coupled_limit = 32 };

typedef struct {
    int row;
    double original;
} coupled_entry;

static int coupled_slot(const coupled_entry *entries, int count, int row) {
    for (int i = 0; i < count; ++i)
        if (entries[i].row == row) return i;
    return -1;
}

/* accurate() just computed the complete residual in owner->correction.
 * Gather rows by its original componentwise test. Work only on small errors
 * (sqrt(binary64 epsilon) relative to the equation's own magnitude). */
static int gather_coupled_rows(sparsematrix_t *matrix, const double *rhs,
                               coupled_entry *entries, int *count) {
    wwpg_klu *owner = matrix->m_klu;
    const int n = matrix->m_size;
    const int32_t *offset = owner->row_layout;
    const int32_t *slot = offset + n + 1;
    const int32_t *column = slot + matrix->m_elementCount;
    const int previous = *count;
    for (int i = 0; i < n; ++i) {
        long double error = fabsl((long double)owner->correction[i]);
        if (!__builtin_isfinite(error)) return 0;
        if (error == 0) continue;
        long double scale = fabsl((long double)rhs[i]);
        for (int p = offset[i]; p < offset[i+1]; ++p)
            scale += fabsl((long double)matrix->m_elements[slot[p]] * owner->result[column[p]]);
        if (!__builtin_isfinite(scale) || error > 0x1p-26L*scale) return 0;
        if (error <= 4.0L*DBL_EPSILON*scale || coupled_slot(entries,*count,i) >= 0) continue;
        if (*count == coupled_limit) return 0;
        entries[(*count)++] = (coupled_entry){i,owner->result[i]};
    }
    return *count > previous;
}

/* A[S,S] * dx = b[S] - (A*x)[S]. Row pivoting changes only these private
 * scratch equations. No matrix element, KLU factor or external RHS is written. */
static int solve_coupled_rows(sparsematrix_t *matrix, const coupled_entry *entries, int count) {
    wwpg_klu *owner = matrix->m_klu;
    const int32_t *offset = owner->row_layout;
    const int32_t *slot = offset + matrix->m_size + 1;
    const int32_t *column = slot + matrix->m_elementCount;
    long double a[coupled_limit][coupled_limit+1] = {{0}};
    long double delta[coupled_limit];
    double trial[coupled_limit];
    for (int i = 0; i < count; ++i) {
        int row = entries[i].row;
        for (int p = offset[row]; p < offset[row+1]; ++p) {
            int j = coupled_slot(entries,count,column[p]);
            if (j >= 0) a[i][j] += (long double)matrix->m_elements[slot[p]];
        }
        a[i][count] = owner->correction[row];
    }
    for (int k = 0; k < count; ++k) {
        int pivot = k;
        for (int i = k+1; i < count; ++i)
            if (fabsl(a[i][k]) > fabsl(a[pivot][k])) pivot = i;
        if (a[pivot][k] == 0 || !__builtin_isfinite(a[pivot][k])) return 0;
        if (pivot != k) for (int j = k; j <= count; ++j) {
            long double tmp = a[pivot][j];
            a[pivot][j] = a[k][j];
            a[k][j] = tmp;
        }
        for (int i = k+1; i < count; ++i) {
            if (a[i][k] == 0) continue;
            long double multiplier = a[i][k]/a[k][k];
            for (int j = k+1; j <= count; ++j) a[i][j] -= multiplier*a[k][j];
        }
    }
    for (int i = count-1; i >= 0; --i) {
        long double remaining = a[i][count];
        for (int j = i+1; j < count; ++j) remaining -= a[i][j]*delta[j];
        delta[i] = remaining/a[i][i];
        trial[i] = (double)((long double)owner->result[entries[i].row] + delta[i]);
        long double scale = fabsl((long double)entries[i].original);
        if (scale < 1.0L) scale = 1.0L;
        if (!isfinite(trial[i]) || fabsl((long double)trial[i]-entries[i].original) > 0x1p-26L*scale) return 0;
    }
    for (int i = 0; i < count; ++i) owner->result[entries[i].row] = trial[i];
    return 1;
}

static __attribute__((noinline,cold)) int repair_coupled_equations(sparsematrix_t *matrix, const double *rhs) {
    unsigned short cw;
    __asm__ volatile("fnstcw %0" : "=m"(cw));
    unsigned csr = _mm_getcsr();
    if ((cw & 0x3fu) != 0x3fu || (csr & 0x1f80u) != 0x1f80u) return 0;
    fenv_t env;
    if (fegetenv(&env)) return 0;
    unsigned short wide = cw | 0x0300u;
    __asm__ volatile("fldcw %0" : : "m"(wide));
    coupled_entry entries[coupled_limit];
    int count = 0, changed = 0, accepted = 0;
    for (int attempt = 0; attempt < 2; ++attempt) {
        if (!gather_coupled_rows(matrix,rhs,entries,&count)) break;
        if (!solve_coupled_rows(matrix,entries,count)) break;
        changed = 1;
        if (accurate(matrix,rhs)) { accepted = 1; break; }
    }
    if (changed && !accepted) {
        for (int i = 0; i < count; ++i) matrix->m_klu->result[entries[i].row] = entries[i].original;
        (void)accurate(matrix,rhs); /* Restore the original diagnostic vector. */
    }
    fesetenv(&env);
    _mm_setcsr(csr);
    return accepted;
}
