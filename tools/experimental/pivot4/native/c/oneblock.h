/* Experiment for the 32-bit real KLU storage used by Pivot3.
   KLU refactor algorithm (SuiteSparse KLU, T. A. Davis and E. Palamadai,
   University of Florida, LGPL-2.1+). Keep the library's pivot, scatter,
   predecessor and per-row operation order. No reciprocal approximation.
   Include with P3_NAME, P3_UNROLL, P3_DIV defined. */
#ifndef P3_ONEBLOCK_SHARED
#define P3_ONEBLOCK_SHARED
#include <immintrin.h>
#include <string.h>
typedef int32_t p3_index __attribute__((may_alias));
_Static_assert(sizeof(int32_t)==4 && sizeof(double)==8,"unsupported layout");
static int p3_block_ok(const klu_symbolic *s,const klu_numeric *v,const klu_common *c) {
    return s && v && c && c->scale==0 && !v->Rs && c->halt_if_singular &&
        s->n>=2 && s->n<=1487 && v->n==s->n && s->nblocks==1 && v->nblocks==1 &&
        !s->nzoff && !v->nzoff && s->maxblock==s->n && s->R && s->R[0]==0 && s->R[1]==s->n &&
        s->Q && v->Pinv && v->LUbx && v->LUbx[0] && v->Lip && v->Llen &&
        v->Uip && v->Ulen && v->Udiag && v->Xwork && (_mm_getcsr()&0x1f80u)==0x1f80u;
}
#endif
/* Caller is inside the checked factor owner. The input CSC belongs to the
   current reduced plan. Symbolic and numeric permutations are validated
   before entering the kernel and again before accepting the result. */
static __attribute__((noinline)) int P3_NAME(int *cc,int *rr,double *a,int nz,
                  klu_symbolic *s,klu_numeric *v,klu_common *c) {
    if(!p3_block_ok(s,v,c))return klu_refactor(cc,rr,a,s,v,c);
    int n=s->n;
    c->status=KLU_OK;c->numerical_rank=-1;c->singular_col=-1;c->nrealloc=0;
    if(!cc || !rr || !a || cc[0]!=0 || nz<=0 || cc[n]!=nz){
        c->status=KLU_INVALID;return 0;
    }
    /* Keep the input-index checks. The old loop read each column range
       separately. The dense row-index array can be validated in one pass. */
    unsigned invalid=0;
    for(int i=0;i<n;i++)invalid|=(cc[i]>cc[i+1]);
    for(int p=0;p<nz;p++)invalid|=((unsigned)rr[p]>=(unsigned)n);
    if(invalid){c->status=KLU_INVALID;return 0;}
    double *restrict x=v->Xwork,*restrict diag=v->Udiag;
    double *lu=v->LUbx[0];
    const int *li=v->Lip,*ln=v->Llen,*ui=v->Uip,*un=v->Ulen,*q=s->Q,*pinv=v->Pinv;
    memset(x,0,n*sizeof(*x));
    for(int k=0;k<n;k++) {
        int j=q[k],end=cc[j+1];
        for(int p=cc[j];p<end;p++)x[pinv[rr[p]]]=a[p];
        const p3_index *rows=(p3_index *)(lu+ui[k]);
        int count=un[k];
        double *upper=lu+ui[k]+((count+1)/2);
        for(int t=0;t<count;t++) {
            int col=rows[t];
            double u=x[col];x[col]=0.;upper[t]=u;
            int len=ln[col];
            const p3_index *idx=(p3_index *)(lu+li[col]);
            const double *lower=lu+li[col]+((len+1)/2);
            int p=0;
#if P3_UNROLL == 4
            for(;p<=len-4;p+=4){
                x[idx[p]]-=lower[p]*u;
                x[idx[p+1]]-=lower[p+1]*u;
                x[idx[p+2]]-=lower[p+2]*u;
                x[idx[p+3]]-=lower[p+3]*u;
            }
#elif P3_UNROLL >= 3
            if(len>=3){
                x[idx[0]]-=lower[0]*u;
                x[idx[1]]-=lower[1]*u;
                x[idx[2]]-=lower[2]*u;
                p=3;
#if P3_UNROLL == 5
                for(;p<=len-4;p+=4){
                    x[idx[p]]-=lower[p]*u;x[idx[p+1]]-=lower[p+1]*u;
                    x[idx[p+2]]-=lower[p+2]*u;x[idx[p+3]]-=lower[p+3]*u;
                }
#elif P3_UNROLL == 6
                if(len>=6){
                    x[idx[3]]-=lower[3]*u;x[idx[4]]-=lower[4]*u;x[idx[5]]-=lower[5]*u;
                    p=6;
                }
#elif P3_UNROLL == 7
                if(len>=4){x[idx[3]]-=lower[3]*u;p=4;}
#endif
            }
#elif P3_UNROLL == 2
            for(;p<=len-2;p+=2){
                x[idx[p]]-=lower[p]*u;
                x[idx[p+1]]-=lower[p+1]*u;
            }
#endif
            for(;p<len;p++)x[idx[p]]-=lower[p]*u;
        }
        double pivot=x[k];x[k]=0.;
        if(pivot==0.){
            c->status=KLU_SINGULAR;c->numerical_rank=k;c->singular_col=j;
            return 0;
        }
        diag[k]=pivot;
        const p3_index *idx=(p3_index *)(lu+li[k]);
        int len=ln[k];
        double *lower=lu+li[k]+((len+1)/2);
        int p=0;
#if P3_DIV
        for(;p<=len-4;p+=4){
            __m256d numer=_mm256_setr_pd(x[idx[p]],x[idx[p+1]],x[idx[p+2]],x[idx[p+3]]);
            _mm256_storeu_pd(lower+p,_mm256_div_pd(numer,_mm256_set1_pd(pivot)));
            x[idx[p]]=0.;x[idx[p+1]]=0.;x[idx[p+2]]=0.;x[idx[p+3]]=0.;
        }
#if P3_DIV == 2
        if(p<=len-2){
            __m128d numer=_mm_setr_pd(x[idx[p]],x[idx[p+1]]);
            _mm_storeu_pd(lower+p,_mm_div_pd(numer,_mm_set1_pd(pivot)));
            x[idx[p]]=0.;x[idx[p+1]]=0.;p+=2;
        }
#endif
#endif
        for(;p<len;p++){int i=idx[p];lower[p]=x[i]/pivot;x[i]=0.;}
    }
    return 1;
}
#undef P3_NAME
#undef P3_DIV
#undef P3_UNROLL
