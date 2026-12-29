/* Test only. The original sign-coded map remains authoritative for
   the reduced matrix and for each individual write, including aliases. */
#include <immintrin.h>
static int five_pattern(const int *s,int n) {
    if(n<=0 || n%5) return 0;
    for(int i=0;i<n;i+=5,s+=20){
        if(!(s[ 0]>0 && s[ 1]>0 && s[ 2]<0 && s[ 3]<0 &&
             s[ 4]>0 && s[ 5]>0 && s[ 6]<0 && s[ 7]<0 &&
             s[ 8]>0 && s[ 9]<0 && s[10]<0 && s[11]>0 &&
             s[12]>0 && s[13]<0 && s[14]<0 && s[15]>0 &&
             s[16]>0 && s[17]>0 && s[18]<0 && s[19]<0))return 0;
    }
    return 1;
}
static inline void same_end(double *v,const int *q,double d){
    v[q[0]-1]+=d;v[q[1]-1]+=d;v[-q[2]-1]+=-d;v[-q[3]-1]+=-d;
}
static inline void across(double *v,const int *q,double d){
    v[q[0]-1]+=d;v[-q[1]-1]+=-d;v[-q[2]-1]+=-d;v[q[3]-1]+=d;
}
static inline int five_writes(double *v,const double *d,int n,const int *s,int mask) {
    int edits=0;
    for(int i=0;i<n;i+=5,s+=20,d+=5){
        /* Filtered changes can be either sign of zero. Never combine two
           terms, including those sharing the same matrix position. */
        if(mask){
            unsigned active=_mm256_movemask_pd(_mm256_cmp_pd(_mm256_loadu_pd(d),_mm256_setzero_pd(),_CMP_NEQ_UQ));
            if(active==0&&d[4]==0.)continue;
            if(active==5&&d[4]==0.){same_end(v,s,d[0]);across(v,s+8,d[2]);edits+=8;continue;}
            if(active==15&&d[4]==0.){same_end(v,s,d[0]);same_end(v,s+4,d[1]);across(v,s+8,d[2]);across(v,s+12,d[3]);edits+=16;continue;}
        }
        if(d[0]!=0.){same_end(v,s,d[0]);edits+=4;}
        if(d[1]!=0.){same_end(v,s+4,d[1]);edits+=4;}
        if(d[2]!=0.){across(v,s+8,d[2]);edits+=4;}
        if(d[3]!=0.){across(v,s+12,d[3]);edits+=4;}
        if(d[4]!=0.){same_end(v,s+16,d[4]);edits+=4;}
    }
    return edits;
}
