/* A bad row on the previous search can still be a useful question to
   ask. Never carry an error, coefficient or answer between model updates. */
static inline int relay_miss(const solver_t *s,int row,double threshold) {
    const sparsematrix_t *a=&s->m_A;
    int n=s->m_size;
    if((unsigned)row>=(unsigned)n)return 0;
    const int32_t *offsets=a->m_klu->row_layout,*positions=offsets+n+1,*columns=positions+a->m_elementCount;
    double error=-s->m_b[row];
    for(int i=offsets[row];i<offsets[row+1];i++){
        double v=s->m_state[columns[i]];
        if(v!=0.0)error+=v*a->m_elements[positions[i]];
    }
    return isfinite(error) && fabs(error)>=threshold;
}
static __attribute__((noinline,noclone)) int relay_reject(solver_t *s, int *hint,int recent[2],
        double last_full_norm,double threshold,double alpha) {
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

    int row=recent[0];
    if(!relay_miss(s,row,threshold)){
        _mm_setcsr(before);
        row=recent[1];
        if(!relay_miss(s,row,threshold)){
        _mm_setcsr(before);
        if (*hint < 0) *hint=trial_peak(s->m_residual,n,last_full_norm);
        if (*hint==row || *hint==recent[0] || !relay_miss(s,*hint,threshold)) {
            _mm_setcsr(before);
            return 0;
        }
        row=*hint;
        }
    }
    if((_mm_getcsr() & 0x20u) && (slot_range_valid(a) || trial_bounded(a->m_elements,nz)) &&
       trial_bounded(s->m_state,n) && trial_bounded(s->m_b,n)){
        if(row!=recent[0]){recent[1]=recent[0];recent[0]=row;}
        return 1;
    }
    _mm_setcsr(before);
    return 0;
}
