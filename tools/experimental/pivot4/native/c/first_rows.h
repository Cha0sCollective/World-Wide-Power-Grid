/* Only an exact, current failure permits the cheaper correction sweep.
   Four row numbers are owned by the validated layout. No numerical cache. */
static inline int ordinary_errors(const double *out,int rows) {
    __m256i ep=_mm256_set1_epi64x(0x7ff0000000000000LL);
    __m256i mag=_mm256_set1_epi64x(INT64_MAX),zero=_mm256_setzero_si256(),bad=zero;
    for(int j=0;j<rows;j+=4){
        int i=j<=rows-4?j:rows-4;
        __m256i v=_mm256_and_si256(mag,_mm256_loadu_si256((const __m256i*)(out+i)));
        __m256i field=_mm256_and_si256(v,ep);
        __m256i tiny=_mm256_andnot_si256(_mm256_cmpeq_epi64(v,zero),_mm256_cmpeq_epi64(field,zero));
        bad=_mm256_or_si256(bad,_mm256_or_si256(tiny,_mm256_cmpeq_epi64(field,ep)));
    }
    return _mm256_testz_si256(bad,bad);
}
/* On a miss only, locate an offender using already computed errors. */
static __attribute__((noinline)) void remember_failure(sparsematrix_t *m,const double *b,unsigned short cw) {
    wwpg_klu *o=m->m_klu;
    struct row_groups *g=o->groups;
    const int32_t *off=o->row_layout,*pos=off+m->m_size+1,*col=pos+m->m_elementCount;
    const double *a=m->m_elements,*x=o->result;
    unsigned short wide=(cw&~0x0300u)|0x0300u;
    __asm__ volatile("fldcw %0"::"m"(wide):"memory");
    const uint16_t *q=g->stream;
    int found=0;
    for(int z=0;z<3;z++){
        int stride=z==0?7:z==1?9:1;
        for(int k=0;k<g->count[z];k++,q+=stride){
            int i=*q;
            long double err=fabsl((long double)o->correction[i]);
            long double scale=fabsl((long double)b[i]);
            for(int t=off[i];t<off[i+1];t++)
                scale+=fabsl((long double)a[pos[t]]*(long double)x[col[t]]);
            if(__builtin_isgreater(err,4.0L*DBL_EPSILON*scale)){
                g->recent[3]=g->recent[2];g->recent[2]=g->recent[1];
                g->recent[1]=g->recent[0];g->recent[0]=i;found=1;
                break;
            }
        }
        if(found)break;
    }
    __asm__ volatile("fldcw %0"::"m"(cw):"memory");
}
static inline int has_failure(sparsematrix_t *m,const double *b,unsigned short cw) {
    wwpg_klu *o=m->m_klu;
    struct row_groups *g=o->groups;
    const int32_t *off=o->row_layout,*pos=off+m->m_size+1,*col=pos+m->m_elementCount;
    const double *a=m->m_elements,*x=o->result;
    unsigned short wide=(cw&~0x0300u)|0x0300u;
    __asm__ volatile("fldcw %0"::"m"(wide):"memory");
    int failed=0;
    for(int j=0;j<4;j++){
        int i=g->recent[j];
        if(i<0)break;
        long double r=b[i],scale=fabsl(r);
        for(int t=off[i];t<off[i+1];t++){
            long double v=(long double)a[pos[t]]*(long double)x[col[t]];
            r-=v;
            scale+=fabsl(v);
        }
        double scratch;
        if(!store_error(&scratch,r,scale,1)){failed=1;break;}
    }
    __asm__ volatile("fldcw %0"::"m"(cw):"memory");
    return failed;
}
static int try_rows(sparsematrix_t *m,const double *b){
    unsigned short cw,sw;
    __asm__ volatile("fnstcw %0\n\tfnstsw %1":"=m"(cw),"=m"(sw)::"memory");
    if((cw&0x3f)!=0x3f || !(sw&0x20) || (_mm_getcsr()&0x1f80)!=0x1f80)
        return accurate(m,b);
    if(has_failure(m,b,cw)){
        /* Rebuild the complete correction using the same wide sum and order.
           Keep the original scale pass for exceptional or tiny stored values. */
        if(by_degree(m,b,cw,0) && ordinary_errors(m->m_klu->correction,m->m_size)){
            #ifdef WATCH_RECENT
            ++witnesses;
            #endif
            return 0;
        }
        return accurate(m,b);
    }
    int accepted=accurate(m,b);
    if(!accepted)remember_failure(m,b,cw);
    return accepted;
}
#ifdef SHIELD_VERIFY
/* Instrumented build only. Evaluate the original decision from the same
   environment and compare the exact correction vector on every refusal. */
static int checked_screen(sparsematrix_t *m,const double *b) {
    unsigned short pre[14],post[14],after[14];
    unsigned mx=_mm_getcsr();
    __asm__ volatile("fnstenv %0\n\tfldenv %0":"=m"(pre)::"memory");
    ++check_calls;
    double error[FN];
    int result=try_rows(m,b);
    memcpy(error,m->m_klu->correction,(size_t)m->m_size*sizeof(double));
    unsigned newmx=_mm_getcsr();
    __asm__ volatile("fnstenv %0\n\tfldenv %1":"=m"(post):"m"(pre):"memory");
    _mm_setcsr(mx);
    int base=accurate(m,b);
    __asm__ volatile("fnstenv %0\n\tfldenv %0":"=m"(after)::"memory");
    if(base!=result || post[0]!=after[0] || ((post[2]^after[2])&63u) || newmx!=_mm_getcsr() ||
        (memcmp(error,m->m_klu->correction,(size_t)m->m_size*sizeof(double)))){
        fprintf(stderr,"bad filter check %llu %d %d %u %u %u %u\n",check_calls,result,base,post[2],after[2],newmx,_mm_getcsr());
        abort();
    }
    if(result){
        ++check_accepts;

    }
    if((check_calls&16383)==0)fprintf(stderr,"WITNESS %llu %llu %llu\n",check_calls,check_accepts,witnesses);
    return result;
}
#else
#define checked_screen try_rows
#endif

static int before_retry(sparsematrix_t *matrix,const double *input){
    wwpg_klu *o=matrix->m_klu;
    if(o->plan && o->groups && matrix->m_size>=P3_MIN && matrix->m_size<=FN && matrix->m_elementCount<=FZ)
        return checked_screen(matrix,input);
    return accurate(matrix,input);
}
