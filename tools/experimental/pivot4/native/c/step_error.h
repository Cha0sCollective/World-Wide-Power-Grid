/* Diagnostic only. The previous full equation check left its exact b-Ax
   in the private correction vector. Within this one substep, redo rows
   touched by any stamp and all rows whose RHS is not proven positive zero.
   No result or input snapshot is stored in this plan. */
static inline unsigned error_status(void){
    unsigned short sw;
    __asm__ volatile("fnstsw %0":"=am"(sw)::"memory");
    return sw & 63u;
}
static inline int error_mode(void){
    unsigned short cw;
    __asm__ volatile("fnstcw %0":"=m"(cw)::"memory");
    return (cw&0x0c3fu)==0x003fu && (_mm_getcsr()&0xffc0u)==0x1f80u;
}
static inline uint64_t raw_b(const double *b){
    uint64_t bits;
    memcpy(&bits,b,sizeof(bits));return bits;
}
static inline __m256i outside_inputs(const unsigned char *live,const double *b){
    int code;memcpy(&code,live,4);
    __m256i mask=_mm256_cvtepi8_epi64(_mm_cvtsi32_si128(code));
    return _mm256_andnot_si256(mask,_mm256_loadu_si256((const __m256i*)b));
}
static int outside_zero(const unsigned char *live,const double *b,int rows){
    __m256i any=_mm256_setzero_si256();
    for(int k=0;k<=rows-4;k+=4)
        any=_mm256_or_si256(any,outside_inputs(live+k,b+k));
    any=_mm256_or_si256(any,outside_inputs(live+rows-4,b+rows-4));
    return _mm256_testz_si256(any,any);
}
static void error_plan(step_mask *w,const struct row_groups *g,const double *b){
    for(int i=0;i<w->plan->size;i++)w->dirty[i]=raw_b(b+i)?255:0;
    for(int k=0;k<w->reads;k++)w->dirty[w->plan->rows[w->load[k].from]]=255;
    const uint16_t *q=g->stream;
    int len=0;
    for(int i=0;i<g->count[0];i++,q+=7)
        if(w->dirty[*q])w->offsets[len++]=(uint16_t)(q-g->stream);
    w->after3=len;
    for(int i=0;i<g->count[1];i++,q+=9)
        if(w->dirty[*q])w->offsets[len++]=(uint16_t)(q-g->stream);
    w->after4=len;
    for(int i=0;i<g->count[2];i++,q++)
        if(w->dirty[*q])w->offsets[len++]=*q;
    w->end=len;
}
static void remember_error(sparsematrix_t *m,const double *b){
    step_mask *w=step_access(m);
    if(!w || w->state!=1)return;
    wwpg_klu *o=m->m_klu;
    if(!o->groups || w->plan!=o->plan || !error_mode()){w->checked=0;return;}
    if(!w->checked)error_plan(w,o->groups,b);
    /* The private solve validated b before using this plan, or revoked
       the plan. Only the final publication after this hook writes b. */
    w->checked=1;w->seed_flags=error_status();
}
static int selective_rows(const step_mask *w,sparsematrix_t *m,const double *b){
    wwpg_klu *o=m->m_klu;
    const double *a=m->m_elements,*x=o->result;
    double *out=o->correction;
    const uint16_t *q=o->groups->stream;
    const int32_t *off=o->row_layout,*pos=off+m->m_size+1,*col=pos+m->m_elementCount;
    unsigned short original,wide;
    __asm__ volatile("fnstcw %0":"=m"(original));
    wide=(original&~0x0300u)|0x0300u;
    __asm__ volatile("fldcw %0"::"m"(wide):"memory");
    int k=0;
    for(;k<w->after3;k++)(void)short_rows(1,3,q+w->offsets[k],a,x,b,out,0);
    for(;k<w->after4;k++)(void)short_rows(1,4,q+w->offsets[k],a,x,b,out,0);
    for(;k<w->end;k++){
        int i=w->offsets[k];
        long double r=b[i];
        for(int t=off[i];t<off[i+1];t++)r-=(long double)a[pos[t]]*(long double)x[col[t]];
        out[i]=(double)r;
    }
    int valid=p3_finite(out,m->m_size);
    __asm__ volatile("fldcw %0"::"m"(original):"memory");
    return valid;
}
static int use_error(step_mask *w,sparsematrix_t *m,const double *b,int warm) {
    return warm && w && w->state==1 && w->checked && m->m_klu->groups &&
        m->m_klu->plan==w->plan && error_mode() && !(w->seed_flags&~error_status()) &&
        outside_zero(w->dirty,b,m->m_size);
}
