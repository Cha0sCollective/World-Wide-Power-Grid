/* Isolated KLU refactor experiment. A three-column cell has its own 12 live
   input coefficients. Only the operation graph repeats. No voltage, factor,
   value comparison or earlier result is reused. The plan belongs to ONE
   successful real single-block pivot layout and the exact CSC it analyzed. */
typedef struct {
    int start,a,b,ext,c; /* b may be shifted if the external coefficient comes first */
    int lo0,lo1,lo30,lo40,lo50,up1,up2,e0,e1,e2;
} rc_cell;
typedef struct { rc_cell cells[211]; int total; } rc_map;
static int rc_prepare(klu_symbolic *s,klu_numeric *v,klu_common *com,
                      const int *cc,const int *rr,rc_map *out) {
    if(!p3_block_ok(s,v,com))return 0;
    if(!v->LUsize || !v->LUsize[0])return 0;
    const int n=s->n,*q=s->Q,*inv=v->Pinv,*u=v->Ulen,*l=v->Llen;
    double *lu=v->LUbx[0];
    /* cc and rr are private immutable columns from cut_plan. The fresh
       KLU factor and all four permutations have already been checked. */
    /* Only matched triples occupy slots. Reserve the last slot for the
       sentinel. Both consumers use ordinary columns after the last match. */
    const int capacity=(int)(sizeof out->cells/sizeof out->cells[0])-1;
    rc_cell *d=out->cells;
    for(int k=0;k+2<n && d<out->cells+capacity;k++){
        if(u[k]||u[k+1]!=1||u[k+2]!=2||l[k]!=3||l[k+1]!=3||l[k+2]!=3)continue;
        int a=cc[q[k]],b=cc[q[k+1]],c=cc[q[k+2]];
        if(cc[q[k]+1]-a!=4||cc[q[k+1]+1]-b!=4||cc[q[k+2]+1]-c!=4)continue;
        int last=k+2,shift=inv[rr[b]]>last,ext=b+(shift?0:3);
        b+=shift;
        if(inv[rr[a]]!=last||inv[rr[a+1]]!=k+1||inv[rr[a+2]]!=k||
           inv[rr[b]]!=last||inv[rr[b+1]]!=k+1||inv[rr[b+2]]!=k||
           inv[rr[c+1]]!=last||inv[rr[c+2]]!=k+1||inv[rr[c+3]]!=k)continue;
        int e0=inv[rr[a+3]],e1=inv[rr[ext]],e2=inv[rr[c]];
        if(e0<=last||e1<=last||e2<=last||e0==e1||e0==e2||e1==e2)continue;
        for(int t=k;t<=k+2;t++){
            if(v->Lip[t]<0 || (size_t)v->Lip[t]+5>v->LUsize[0] ||
               (t>k && (v->Uip[t]<0 || (size_t)v->Uip[t]+1+u[t]>v->LUsize[0])))return 0;
        }
        const p3_index *u1=(const p3_index*)(lu+v->Uip[k+1]),*u2=(const p3_index*)(lu+v->Uip[k+2]);
        const p3_index *l0=(const p3_index*)(lu+v->Lip[k]),*l1=(const p3_index*)(lu+v->Lip[k+1]),
                       *l2=(const p3_index*)(lu+v->Lip[k+2]);
        if(u1[0]!=k||u2[0]!=k||u2[1]!=k+1||
           l0[0]!=k+1||l0[1]!=e0||l0[2]!=last||
           l1[0]!=last||l1[1]!=e0||l1[2]!=e1)continue;
        int j=l2[0]==e0?0:l2[1]==e0?1:2;
        int h=l2[0]==e1?0:l2[1]==e1?1:2;
        int g=3-j-h;
        if(j==h||g<0||g>2||l2[j]!=e0||l2[h]!=e1||l2[g]!=e2)continue;
        int off=v->Lip[k+2]+2;
        *d++=(rc_cell){k,a,b,ext,c,v->Lip[k]+2,v->Lip[k+1]+2,off+j,off+h,off+g,
                      v->Uip[k+1]+1,v->Uip[k+2]+1,e0,e1,e2};
        k+=2;
    }
    d->start=n;out->total=(int)(d-out->cells);
    /* Keep the previous implementation on layouts with no matches. */
    return out->total || n<=3*capacity;
}
static inline __attribute__((always_inline)) int rc_one(const rc_cell *r,const double *restrict a,double *restrict values,double *restrict diag){
    const double *x=a+r->a,*y=a+r->b,*z=a+r->c;
    double p=x[2],l10,l20,l30,l21,l31,l41,l32,l42,l52;
    if(p==0.)return 0;
    l10=x[1]/p;l30=x[3]/p;l20=x[0]/p;
    double u01=y[2],u02=z[3],u12=z[2]-l10*u02;
    double q=y[1]-l10*u01;
    if(q==0.)return 0;
    double m=y[0]-l20*u01,n=0.-l30*u01;
    l21=m/q;l31=n/q;l41=a[r->ext]/q;
    double t=(z[1]-l20*u02)-l21*u12;
    if(t==0.)return 0;
    double d=(0.-l30*u02)-l31*u12,e=0.-l41*u12;
    l32=d/t;l42=e/t;l52=z[0]/t;
    double *v=values+r->lo0,*w=values+r->lo1;
    v[0]=l10;v[1]=l30;v[2]=l20;
    w[0]=l21;w[1]=l31;w[2]=l41;
    values[r->lo30]=l32;values[r->lo40]=l42;values[r->lo50]=l52;
    values[r->up1]=u01;values[r->up2]=u02;values[r->up2+1]=u12;
    int i=r->start;
    diag[i]=p;diag[i+1]=q;diag[i+2]=t;
    return 1;
}

#define P3_DIV 1
#define P3_UNROLL 7
static __attribute__((noinline)) int rc_factor(int *cc,int *rr,double *a,int nz,
                  klu_symbolic *s,klu_numeric *v,klu_common *c,const rc_map *map) {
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
    unsigned mode=_mm_getcsr();
    const rc_cell *item=map->cells;
    int k=0;
    for(;;){
      int limit=item->start;
      for(;k<limit;k++) {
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
      if(k>=n)break;
      do{
        if(!rc_one(item,a,lu,diag))goto generic;
        k+=3;item++;
      }while(k<n && item->start==k);
    }
    return 1;
generic:
    _mm_setcsr(mode);
    return fast71(cc,rr,a,nz,s,v,c);
}

#undef P3_DIV
#undef P3_UNROLL
