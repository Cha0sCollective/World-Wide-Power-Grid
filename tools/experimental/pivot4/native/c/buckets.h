#include <float.h>
_Static_assert(LDBL_MAX_EXP>2*DBL_MAX_EXP+16,"wide row scale");
/* Only the independent equation checks change. Preserve the original column
   order inside each row and fetch every value from the current solve. */
enum { FN=P3_ROWS,FZ=P3_ENTRIES };
#include "cells.h"
struct row_groups {
    int count[3];int recent[4];
    uint16_t stream[FN+2*FZ]; /* row, followed by (matrix slot, voltage slot) pairs */
    int rc_ready;
    uint64_t rc_calls,rc_misses,rc_groups;
    rc_map cell_map;
};
_Static_assert(FN+2*FZ<=UINT16_MAX,"position width");
static struct row_groups *make_groups(const wwpg_klu *o,const sparsematrix_t *m){
    if(!o->plan||m->m_size<P3_MIN||m->m_size>FN||m->m_elementCount>FZ)return NULL;
    struct row_groups *g=malloc(sizeof(*g));
    if(!g)return NULL;
    g->rc_ready=0;g->rc_calls=g->rc_misses=g->rc_groups=0;
    const int32_t *off=o->row_layout,*pos=off+m->m_size+1,*col=pos+m->m_elementCount;
    uint16_t *q=g->stream;
    for(int group=0;group<3;group++){
        int count=0;
        for(int i=0;i<m->m_size;i++){
            int d=off[i+1]-off[i];
            if((d==3?0:d==4?1:2)!=group)continue;
            *q++=(uint16_t)i;
            if(group!=2)for(int j=off[i];j<off[i+1];j++){
                *q++=(uint16_t)pos[j];
                *q++=(uint16_t)col[j];
            }
            ++count;
        }
        g->count[group]=count;
    }
    for(int k=0;k<4;k++)g->recent[k]=-1;
    return g;
}

static inline __attribute__((always_inline)) int store_error(double *output,long double sum,long double scale,int certify) {
    *output=(double)sum;
    if(!certify)return 1;
    int valid=1;
    long double error=fabsl((long double)*output);
    /* The original scale guard bypassed ordered comparison for NaN.
       Do not spuriously raise invalid on quiet NaNs. Nonfinite residuals
       are rejected by the mandatory full-buffer scan below. */
    if(__builtin_isgreater(error,4.0L*DBL_EPSILON*scale))valid=0;
    return valid;
}

static inline __attribute__((always_inline)) int short_rows(int n,int degree,const uint16_t *q,
        const double *a,const double *x,const double *b,double *out,int certify) {
    int valid=1;
    for(int i=0;i<n;i++) {
        int row=*q++;
        long double r=(long double)b[row],scale=fabsl(r);
        for(int j=0;j<degree;j++){
            long double v=(long double)a[q[0]]*(long double)x[q[1]];q+=2;
            r-=v;
            if(certify)scale+=fabsl(v);
        }
        valid &= store_error(out+row,r,scale,certify);
    }
    return valid;
}
static inline __attribute__((always_inline)) int by_degree(sparsematrix_t *m,const double *b,
        unsigned short original,int certify){
    wwpg_klu *o=m->m_klu;
    const struct row_groups *g=o->groups;
    const double *a=m->m_elements,*x=o->result;
    double *out=o->correction;
    const int32_t *off=o->row_layout,*pos=off+m->m_size+1,*col=pos+m->m_elementCount;
    unsigned short wide=(original&~0x0300u)|0x0300u;
    __asm__ volatile("fldcw %0"::"m"(wide):"memory");
    const uint16_t *q=g->stream;
    int valid=short_rows(g->count[0],3,q,a,x,b,out,certify);q+=7*g->count[0];
    valid &= short_rows(g->count[1],4,q,a,x,b,out,certify);q+=9*g->count[1];
    for(int i=0;i<g->count[2];i++){
        int row=q[i];
        long double r=(long double)b[row],scale=fabsl(r);
        for(int j=off[row];j<off[row+1];j++){
            long double v=(long double)a[pos[j]]*(long double)x[col[j]];
            r-=v;
            if(certify)scale+=fabsl(v);
        }
        valid &= store_error(out+row,r,scale,certify);
    }
    valid &= p3_finite(out,m->m_size);
    __asm__ volatile("fldcw %0"::"m"(original):"memory");
    return valid;
}
