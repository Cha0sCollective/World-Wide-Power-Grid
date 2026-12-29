/* The tracker belongs to one NativeMNA. PG can clear its Jacobian every
   tick. Only the immutable structural recipe survives that clear. Every
   coefficient used to eliminate a row must still match exactly. */
enum { LEARN_STEPS=640, MAX_STAMPS=4096 };
struct pivot_tracker {
    int size,entries,span,steps,suspended;
    observation *built;
    int *col,*row,*slots;
    unsigned char *pins;
    double *start;
};
static _Atomic size_t reserved;
static int reserve_bytes(size_t bytes) {
    if(atomic_fetch_add(&reserved,bytes)+bytes<=64u*1024u*1024u)return 1;
    atomic_fetch_sub(&reserved,bytes);
    return 0;
}
static size_t tracker_bytes(int n,int nz,int span){
    return sizeof(struct pivot_tracker)+(size_t)nz*sizeof(double)+
        (size_t)(n+1+nz+span)*sizeof(int)+(size_t)n;
}
static void release_layout(observation *plan){
    free(plan);
    atomic_fetch_sub(&reserved,sizeof(observation));
}
/* Called only after releasing the matrix's borrowing factor owner. */
void pivot_clear(struct pivot_tracker **slot){
    struct pivot_tracker *t=*slot;
    if(!t)return;
    size_t size=tracker_bytes(t->size,t->entries,t->span);
    if(t->built)release_layout(t->built);
    *slot=NULL;
    free(t);
    atomic_fetch_sub(&reserved,size);
}
static int valid_shape(const sparsematrix_t *m) {
    int n=m->m_size,nz=m->m_elementCount;
    if(n<P3_MIN || n>P3_ROWS || nz<1 || nz>P3_ENTRIES ||
       !m->m_elements||!m->m_columns||!m->m_rowIndices||m->m_columns[0]||m->m_columns[n]!=nz)return 0;
    for(int i=0;i<n;i++){
        int lo=m->m_columns[i], hi=m->m_columns[i+1];
        if(lo<0||lo>hi||hi>nz)return 0;
        for(int k=lo;k<hi;k++)
            if((unsigned)m->m_rowIndices[k]>=(unsigned)n ||
                (k>lo && m->m_rowIndices[k-1]>=m->m_rowIndices[k]))return 0;
    }
    return p3_finite(m->m_elements,nz);
}
static struct pivot_tracker *learn_layout(const sparsematrix_t *m, const step_mask *w) {
    int n=m->m_size,nz=m->m_elementCount;
    if(!valid_shape(m) || !w->slots || w->span<=0 || w->span>MAX_STAMPS)return NULL;
    unsigned char stamp[P3_ENTRIES]={0};
    for(int i=0;i<w->span;i++){
        int id=w->slots[i];
        if(!id||id < -nz||id>nz)return NULL;
        stamp[abs(id)-1]=1;
    }
    size_t bytes=tracker_bytes(n,nz,w->span);
    if(!reserve_bytes(bytes))return NULL;
    struct pivot_tracker *t=calloc(1,bytes);
    if(!t){atomic_fetch_sub(&reserved,bytes);return NULL;}
    t->size=n;t->entries=nz;t->span=w->span;
    t->start=(double *)(t+1);
    t->col=(int *)(t->start+nz);t->row=t->col+n+1;
    t->slots=t->row+nz;t->pins=(unsigned char*)(t->slots+w->span);
    memcpy(t->start,m->m_elements,(size_t)nz*sizeof(double));
    memcpy(t->col,m->m_columns,(size_t)(n+1)*sizeof(int));
    memcpy(t->row,m->m_rowIndices,(size_t)nz*sizeof(int));
    memcpy(t->slots,w->slots,(size_t)w->span*sizeof(int));
    /* Protect all potential endpoints, even when a transistor's change
       was exactly zero on the first observed substep. */
    for(int c=0;c<n;c++)for(int k=t->col[c];k<t->col[c+1];k++)
        if(stamp[k])t->pins[c]=t->pins[t->row[k]]=1;
    return t;
}
static int same_layout(const struct pivot_tracker *t,const sparsematrix_t *m,const step_mask *w) {
    return t->size==m->m_size && t->entries==m->m_elementCount && t->span==w->span &&
        !memcmp(t->col,m->m_columns,(size_t)(t->size+1)*sizeof(int)) &&
        !memcmp(t->row,m->m_rowIndices,(size_t)t->entries*sizeof(int)) &&
        !memcmp(t->slots,w->slots,(size_t)t->span*sizeof(int));
}
static observation *compile_layout(struct pivot_tracker *t,const double *values) {
    int n=t->size;
    size_t tmp=(size_t)n*n*(sizeof(double)+sizeof(int)+sizeof(unsigned char));
    if(!reserve_bytes(tmp+sizeof(observation)))return NULL;
    observation *f=calloc(1,sizeof(*f));
    void *work=f?calloc(1,tmp):NULL;
    int ok=0;
    if(work){
        memcpy(f->col,t->col,(size_t)(n+1)*sizeof(int));
        memcpy(f->row,t->row,(size_t)t->entries*sizeof(int));
        for(int i=0;i<n;i++)f->keep[i]=t->pins[i];
        unsigned saved=_mm_getcsr();
        ok=generate(n,t->entries,work,values,f);
        _mm_setcsr(saved);
    }
    free(work);
    atomic_fetch_sub(&reserved,tmp);
    if(!ok){free(f);atomic_fetch_sub(&reserved,sizeof(observation));return NULL;}
    return f;
}
/* A single switch or a temporary excursion is not evidence of a moving
   interior. Keep the old plan for exact restoration. If the interior
   continues to change while suspended, observe another learning window.
   Pin both ends of every affected slot for the rest of this layout. */
static int widen_layout(struct pivot_tracker *t,sparsematrix_t *m) {
    const cut_plan *p=&t->built->plan;
    const double *a=m->m_elements;
    if(!t->suspended){
        atomic_fetch_add(cut_stats+3,1);
        /* Initial learning is over. Reuse its scratch for the first miss. */
        memcpy(t->start,a,t->entries*sizeof(double));
        t->suspended=1;
        return 0;
    }
    if(t->suspended<0)return 0;
    if(t->suspended==1){
        int j=0;
        for(;j<p->guards;j++){
            int k=p->guard[j].ix;
            if(memcmp(a+k,t->start+k,sizeof(double)))break;
        }
        if(j==p->guards)return 0;
    }
    if(!p3_finite(a,t->entries)){t->suspended=-1;return 0;}
    /* Guards are emitted in column order. Include changes that have
       already returned to their original values since the first miss. */
    int col=0;
    for(int j=0;j<p->guards;j++){
        const term *g=p->guard+j;
        int k=g->ix;
        if(!memcmp(a+k,&g->v,sizeof(double)) &&
           !memcmp(t->start+k,&g->v,sizeof(double)))continue;
        while(k>=t->col[col+1])++col;
        t->pins[col]=t->pins[t->row[k]]=1;
    }
    if(t->suspended++<=LEARN_STEPS)return 0;
    observation *next=compile_layout(t,a);
    if(!next){
        /* Do not keep allocating on an unsupported or exhausted layout. */
        t->suspended=-1;
        return 0;
    }
    /* A retained factor owner can borrow the previous plan. Retire it
       before freeing the recipe, including on a solve without edits. */
    if(m->m_klu && m->m_klu->plan)wwpg_klu_free(m);
    release_layout(t->built);
    t->built=next;
    return 1;
}
/* One sample per bound electrical step. A guard miss retires the
   borrowed plan BEFORE destroying it. Never copy factors or voltages. */
static const observation *select_layout(sparsematrix_t *m,step_mask *w) {
    if(!w || !w->tracking || (_mm_getcsr()&0xffc0u)!=0x1f80u)return NULL;
    if(w->sampled)return w->choice;
    w->sampled=1;
    w->choice=NULL;
    struct pivot_tracker *t=*w->tracking;
    if(t && !same_layout(t,m,w)){
        if(m->m_klu&&m->m_klu->plan)wwpg_klu_free(m);
        pivot_clear(w->tracking);
        atomic_fetch_add(cut_stats+3,1);
        t=NULL;
    }
    if(!t)t=*w->tracking=learn_layout(m,w);
    if(!t||t->steps<0)return NULL;
    if(!t->built) {
        for(int c=0;c<t->size;c++)for(int k=t->col[c];k<t->col[c+1];k++)
            if(memcmp(t->start+k,m->m_elements+k,sizeof(double)))t->pins[c]=t->pins[t->row[k]]=1;
        if(t->steps++<LEARN_STEPS)return NULL;
        t->steps=-1; /* Unsupported graph or low memory: stay on the full solver. */
        if(!p3_finite(m->m_elements,t->entries))return NULL;
        t->built=compile_layout(t,m->m_elements);
        if(!t->built)return NULL;
        t->steps=LEARN_STEPS;
    }
    if(!fit_interior(&t->built->plan,m->m_elements)){
        if(!widen_layout(t,m))return NULL;
        if(!fit_interior(&t->built->plan,m->m_elements))return NULL;
    }
    t->suspended=0;
    return w->choice=t->built;
}
