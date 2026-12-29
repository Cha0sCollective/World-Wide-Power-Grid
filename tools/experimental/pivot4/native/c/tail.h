#include "pair.h"
static inline int tail_writes(double *v,double *lo,const int *slots,const double *delta,int n) {
    int edits=0;
    for(int i=0;i<n;i+=5,slots+=20,delta+=5){
        unsigned mask=_mm256_movemask_pd(_mm256_cmp_pd(_mm256_loadu_pd(delta),_mm256_setzero_pd(),_CMP_NEQ_UQ));
        if(!mask && delta[4]==0.) continue;
        for(int j=0;j<5;++j)if(delta[j]!=0.) {
            for(int k=0;k<4;k++) tail_add(v,lo,slots[4*j+k],delta[j]);
            edits+=4;
        }
    }
    return edits;
}
