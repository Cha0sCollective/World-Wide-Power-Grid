#pragma once
#include <stdlib.h>
static inline void tail_add(double *v, double *lo, int slot, double d) {
    int p=abs(slot)-1;
    double a=v[p], b=slot<0?-d:d;
    double s=a+b, z=s-a;
    double rem=((a-(s-z))+(b-z))+lo[p];
    double hi=s+rem, y=hi-s;
    lo[p]=(s-(hi-y))+(rem-y);
    v[p]=hi;
}
