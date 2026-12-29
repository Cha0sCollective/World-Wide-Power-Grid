/* AVX2-only comparison, built with the pre-existing target flags.
   In masked, round-to-nearest arithmetic, nonnegative finite values and
   magnitudes have the same order. Under any exceptional FP status change
   restore flags and let the original code decide. */
#pragma once
#include <immintrin.h>
#include <stdint.h>
#define p3_wide 1
static inline int p3_regular(int n) {
    return n>=32 && (_mm_getcsr()&0xffc0u)==0x1f80u;
}
static inline __m256d four_abs(__m256d v) {
    return _mm256_and_pd(v,_mm256_castsi256_pd(_mm256_set1_epi64x(INT64_MAX)));
}
static inline __m256d four_invalid(__m256d mag) {
    return _mm256_cmp_pd(mag,_mm256_set1_pd(__builtin_inf()),_CMP_NLT_UQ);
}
static inline int four_some(__m256d a,__m256d b,__m256d c,__m256d d) {
    return _mm256_movemask_pd(_mm256_or_pd(_mm256_or_pd(a,b),_mm256_or_pd(c,d)));
}
/* Ordinary _mm_getcsr reads were folded together by the local compiler
   across vector compares. This sample must follow the computed mask. */
static inline int four_exception(int mask,unsigned before) {
    unsigned after;
    __asm__ volatile ("stmxcsr %0" : "=m"(after) : "r"(mask) : "memory");
    return mask || before!=after;
}
#ifdef SCAN_SOLVER
static inline __m256d four_bad(const double *x) {
    return four_invalid(four_abs(_mm256_loadu_pd(x)));
}
static int all_finite(const double *x,int n) {
    if(!p3_regular(n))return solver_finite(x,n);
    unsigned before=_mm_getcsr();
    __m256d a=_mm256_setzero_pd(),b=a,c=a,d=a;
    int i=0;
    for(;i<=n-16;i+=16) {
        a=_mm256_or_pd(a,four_bad(x+i));
        b=_mm256_or_pd(b,four_bad(x+i+4));
        c=_mm256_or_pd(c,four_bad(x+i+8));
        d=_mm256_or_pd(d,four_bad(x+i+12));
    }
    for(;i<=n-4;i+=4)a=_mm256_or_pd(a,four_bad(x+i));
    if(i!=n)b=_mm256_or_pd(b,four_bad(x+n-4));
    if(!four_exception(four_some(a,b,c,d),before))return 1;
    _mm_setcsr(before);
    return solver_finite(x,n);
}
static inline void four_max(const double *x,__m256d *high,__m256d *bad) {
    __m256d v=four_abs(_mm256_loadu_pd(x));
    *bad=_mm256_or_pd(*bad,four_invalid(v));
    *high=_mm256_max_pd(*high,v);
}
static double full_norm(solver_t *s) {
    const int n=s->m_size;
    const double *x=s->m_residual;
    if(!p3_regular(n))return solver_residual_norm(s);
    unsigned before=_mm_getcsr();
    __m256d a=_mm256_setzero_pd(),b=a,c=a,d=a,ma=a,mb=a,mc=a,md=a;
    int i=0;
    for(;i<=n-16;i+=16) {
        four_max(x+i,&ma,&a);four_max(x+i+4,&mb,&b);
        four_max(x+i+8,&mc,&c);four_max(x+i+12,&md,&d);
    }
    for(;i<=n-4;i+=4)four_max(x+i,&ma,&a);
    if(i!=n)four_max(x+n-4,&mb,&b);
    if(four_exception(four_some(a,b,c,d),before)){
        _mm_setcsr(before);
        return solver_residual_norm(s);
    }
    __m256d u=_mm256_max_pd(_mm256_max_pd(ma,mb),_mm256_max_pd(mc,md));
    __m128d v=_mm_max_pd(_mm256_castpd256_pd128(u),_mm256_extractf128_pd(u,1));
    return _mm_cvtsd_f64(_mm_max_sd(v,_mm_unpackhi_pd(v,v)));
}
/* Translate the entire allowed interval to the bottom of signed int64.
   Nonzero magnitudes below the lower endpoint wrap to the positive side. */
static inline __m256i four_out_of_bounds(const double *x) {
    const __m256i bias=_mm256_set1_epi64x(INT64_C(1325)<<52);
    const __m256i last=_mm256_set1_epi64x(INT64_MIN+(INT64_C(600)<<52));
    const __m256i mag=_mm256_castpd_si256(four_abs(_mm256_loadu_pd(x)));
    return _mm256_andnot_si256(_mm256_cmpeq_epi64(mag,_mm256_setzero_si256()),
            _mm256_cmpgt_epi64(_mm256_add_epi64(mag,bias),last));
}
static int scan_regular_bound(const double *x,int n) {
    __m256i a=_mm256_setzero_si256(),b=a,c=a,d=a;
    int i=0;
    for(;i<=n-16;i+=16) {
        a=_mm256_or_si256(a,four_out_of_bounds(x+i));
        b=_mm256_or_si256(b,four_out_of_bounds(x+i+4));
        c=_mm256_or_si256(c,four_out_of_bounds(x+i+8));
        d=_mm256_or_si256(d,four_out_of_bounds(x+i+12));
    }
    for(;i<=n-4;i+=4)a=_mm256_or_si256(a,four_out_of_bounds(x+i));
    if(i!=n)b=_mm256_or_si256(b,four_out_of_bounds(x+n-4));
    return !four_some(_mm256_castsi256_pd(a),_mm256_castsi256_pd(b),_mm256_castsi256_pd(c),_mm256_castsi256_pd(d));
}
#endif
#ifdef SCAN_ADD
static int scalar_step_add(double *out,const double *correction,int n) {
    for(int i=0;i<n;i++){
        out[i]+=correction[i];
        if(!isfinite(out[i]))return 0;
    }
    return 1;
}
static inline __m256d four_sum(const double *out,const double *correction) {
    return _mm256_add_pd(_mm256_loadu_pd(out),_mm256_loadu_pd(correction));
}
static int ordered_step_add(double *restrict out,const double *restrict correction,int n) {
    unsigned old=_mm_getcsr();
    if(n<32||(old&0xffe0u)!=0x1fa0u)return scalar_step_add(out,correction,n);
    int i=0;
    for(;i<=n-16;i+=16) {
        __m256d a=four_sum(out+i,correction+i),b=four_sum(out+i+4,correction+i+4);
        __m256d c=four_sum(out+i+8,correction+i+8),d=four_sum(out+i+12,correction+i+12);
        int exceptional=four_some(four_invalid(four_abs(a)),four_invalid(four_abs(b)),four_invalid(four_abs(c)),four_invalid(four_abs(d)));
        if(four_exception(exceptional,old)){
            /* Nothing stored from this chunk. All earlier chunks left
               flags alone, so the scalar path resumes at the exact input. */
            _mm_setcsr(old);break;
        }
        _mm256_storeu_pd(out+i,a);_mm256_storeu_pd(out+i+4,b);
        _mm256_storeu_pd(out+i+8,c);_mm256_storeu_pd(out+i+12,d);
    }
    return scalar_step_add(out+i,correction+i,n-i);
}
#endif
