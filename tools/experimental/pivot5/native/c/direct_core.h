/* Pinned SuiteSparse KLU, 32-bit index, real. Local experiment only.
   Use its existing single-RHS triangular kernels. Resolve the exact current
   permutations from the validated owner every time, including after repivot. */
extern void klu_lsolve(int32_t,int32_t*,int32_t*,double*,int32_t,double*);
extern void klu_usolve(int32_t,int32_t*,int32_t*,double*,double*,int32_t,double*);
static void cells_forward(wwpg_klu *o,double *restrict w);
static int solve_core(wwpg_klu *o,const cut_plan *p,double *x,double *b) {
    klu_symbolic *s=o->symbolic;
    klu_numeric *v=o->numeric;
    int n=p->n;
    const int *rows=p->live;
    if(o->wide||!p3_block_ok(s,v,&o->common)||!v->Pnum){
        for(int i=0;i<n;i++)b[i]=x[rows[i]];
        if(!klu_solve(s,v,n,1,b,&o->common)||o->common.status!=KLU_OK)return 0;
        for(int i=0;i<n;i++)x[rows[i]]=b[i];
        return 1;
    }
#ifdef P3_DUAL
    unsigned mx=_mm_getcsr();
    _mm_setcsr(mx&~63u);
    for(int i=0;i<n;i++)b[i]=x[rows[i]];
    if(!klu_solve(s,v,n,1,b,&o->common)||o->common.status!=KLU_OK)abort();
    unsigned old=_mm_getcsr();
    _mm_setcsr(mx&~63u);
#endif
    double *restrict work=v->Xwork;
    const int *pin=v->Pnum,*q=s->Q;
    o->common.status=KLU_OK;
    for(int i=0;i<n;i++)work[i]=x[rows[pin[i]]];
    cells_forward(o,work);
    klu_usolve(n,v->Uip,v->Ulen,v->LUbx[0],v->Udiag,1,work);
    for(int i=0;i<n;i++)x[rows[q[i]]]=work[i];
#ifdef P3_DUAL
    if(_mm_getcsr()!=old)abort();
    _mm_setcsr(mx|old);
    for(int i=0;i<n;i++)if(memcmp(x+rows[i],b+i,8))abort();
    static unsigned long long checks;
    if((++checks & 4095)==1)fprintf(stderr,"matched core %d %llu\n",n,checks);
#endif
    return 1;
}
