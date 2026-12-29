/* One step, one private matrix, one synchronous writer. No cached answers.
   Use integer bits to leave all arithmetic flags alone, including for sNaN.
   The seed and each batch allow signed zero or [2^-240,2^240]. */
#pragma once
#include <stdint.h>
#include <string.h>
#include <float.h>
_Static_assert(sizeof(double)==sizeof(uint64_t) && DBL_MANT_DIG==53 &&
    DBL_MAX_EXP==1024 && FLT_RADIX==2, "Expected binary64");
static inline int range_ordinary(const double *a,int n) {
    const uint64_t lo=UINT64_C(783)<<52,hi=UINT64_C(1263)<<52;
    uint64_t bad=0;
    for(int i=0;i<n;i++) {
        uint64_t x;
        memcpy(&x,a+i,sizeof x);
        x&=INT64_MAX;
        bad|=(uint64_t)((x!=0) & (x-lo>hi-lo));
    }
    return bad==0;
}
/* Up to 2^32 rounded additions at any one location grow its magnitude to
   at most (1+2^32)*2^240*(1+2^-53)^(2^32) < 2^274.
   A nonzero change is at least 2^-240. Cancellation to below 2^-241
   requires the other operand to be at least 2^-241 as well. Both are
   then multiples of 2^-293. A nonzero result is therefore >=2^-293.
   This is strictly inside the existing trial check [2^-300,2^300].
   Each input may touch four positions including any duplicated index. */
typedef struct {
    const double *owner;
    uint32_t remaining;
} range_claim;
static inline void range_transfer(range_claim *b,const double *owner,const double *d,int n,int usual) {
    if(!b->remaining)return;
    if(!usual || owner!=b->owner || (unsigned)n>b->remaining/4 || !range_ordinary(d,n)){
        b->remaining=0;
        return;
    }
    b->remaining-=4u*(unsigned)n;
}
static inline int range_can_prove(range_claim *b,const double *owner,int n){
    if(b->remaining && owner==b->owner)return 1;
    b->remaining=0;
    if(!range_ordinary(owner,n))return 0;
    b->owner=owner;
    b->remaining=UINT32_MAX;
    return 1;
}
