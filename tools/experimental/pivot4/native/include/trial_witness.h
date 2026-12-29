/* The row uses PG's column order. Its value alone can establish rejection.
 * Use the KLU owner's current pattern and read the live coefficients. */
static uint64_t trial_bits(double value) {
    uint64_t bits;
    memcpy(&bits, &value, sizeof(bits));
    return bits;
}
static uint64_t trial_magnitude(double value) {
    return trial_bits(value) & INT64_MAX;
}
static int trial_positive_normal(double value) {
    uint64_t bits=trial_bits(value);
    return bits>=UINT64_C(0x0010000000000000) && bits<UINT64_C(0x7ff0000000000000);
}

static int trial_peak(const double *values, int n, double norm) {
    uint64_t wanted = trial_magnitude(norm);
    const __m256i magnitude = _mm256_set1_epi64x(INT64_MAX);
    const __m256i target = _mm256_set1_epi64x((long long)wanted);
    int i = 0;
    for (; i <= n - 4; i += 4) {
        __m256i word = _mm256_loadu_si256((const __m256i *)(values+i));
        __m256i equal = _mm256_cmpeq_epi64(_mm256_and_si256(word, magnitude), target);
        unsigned mask = (unsigned)_mm256_movemask_pd(_mm256_castsi256_pd(equal));
        if (mask) return i + __builtin_ctz(mask);
    }
    for (; i<n; ++i) if (trial_magnitude(values[i]) == wanted) return i;
    return -1;
}

/* In this range a product is a multiple of 2^-704. Even a million largest
 * products sum to less than 2^621. The omitted operations cannot overflow,
 * underflow, consume denormals, or raise invalid. Inexact is handled separately. */
static int trial_bounded(const double *values, int count) {
    const uint64_t low = UINT64_C(723) << 52, high = UINT64_C(1323) << 52;
    const __m256i lower = _mm256_set1_epi64x(low), upper = _mm256_set1_epi64x(high);
    const __m256i magnitude = _mm256_set1_epi64x(INT64_MAX), zero = _mm256_setzero_si256();
    __m256i bad = zero;
    int i = 0;
    for (; i <= count-4; i += 4) {
        __m256i m = _mm256_and_si256(_mm256_loadu_si256((const __m256i *)(values+i)), magnitude);
        __m256i tiny = _mm256_andnot_si256(_mm256_cmpeq_epi64(m,zero),_mm256_cmpgt_epi64(lower,m));
        bad = _mm256_or_si256(bad, _mm256_or_si256(tiny,_mm256_cmpgt_epi64(m,upper)));
    }
    if (!_mm256_testz_si256(bad,bad)) return 0;
    for (; i<count; ++i) {
        uint64_t m = trial_magnitude(values[i]);
        if (m && (m<low || m>high)) return 0;
    }
    return 1;
}

static inline int checked_bound(const double *x,int n) {
    return p3_regular(n)?scan_regular_bound(x,n):trial_bounded(x,n);
}
#define trial_bounded checked_bound
static __attribute__((noinline,noclone)) int wwpg_trial_reject(solver_t *s, int *hint,
        double last_full_norm, double threshold, double alpha) {
    sparsematrix_t *a = &s->m_A;
    const int n = s->m_size, nz = a->m_elementCount;
    /* PG checks the final attempted voltage and can publish its entire residual.
     * Alpha takes exact binary fractions from zero. This check only looks ahead
     * on the first six such fractions, where the arithmetic is exact. */
    if (s->m_residualExposed || n < 16 || n > 16384 || a->m_size != n || nz < 1 || nz > 1048576 ||
        a->m_factorInfo || (a->m_flags & SPARSE_MATRIX_STRUCTURE_MODIFIED) ||
        !a->m_klu || !a->m_klu->row_layout || !trial_positive_normal(threshold) ||
        !trial_positive_normal(s->m_maxSearchAlpha))
        return 0;
    unsigned before = _mm_getcsr();
    if ((before & 0x1f80u) != 0x1f80u) return 0;
    if (alpha > 0.96875 || (1.0+alpha)*0.5 >= s->m_maxSearchAlpha) return 0;
    if (*hint < 0) *hint = trial_peak(s->m_residual,n,last_full_norm);
    const int row = *hint;
    if (row < 0 || row >= n) return 0;
    const int32_t *offsets = a->m_klu->row_layout, *positions = offsets+n+1, *columns = positions+nz;
    double error = -s->m_b[row];
    for (int i=offsets[row]; i<offsets[row+1]; ++i) {
        double v = s->m_state[columns[i]];
        if (v != 0.0) error += v * a->m_elements[positions[i]];
    }
    if (isfinite(error) && fabs(error) >= threshold && (_mm_getcsr() & 0x20u) &&
        (slot_range_valid(a) || trial_bounded(a->m_elements,nz)) && trial_bounded(s->m_state,n) && trial_bounded(s->m_b,n))
        return 1;
    /* A speculative read of an exceptional operand may have raised a flag.
     * Restore the exact starting state before the ordinary calculation. */
    _mm_setcsr(before);
    return 0;
}
