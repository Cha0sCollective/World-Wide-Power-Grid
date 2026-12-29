/* Lookup only. One private factor owner, all live coefficient values and
   RHS inputs read again. Order within the full CSC is unchanged. */
static inline void full_low_changed(wwpg_klu *o){
    if(o)o->low_seen=0;
}
static inline int full_low_usable(const sparsematrix_t *m){
    wwpg_klu *o=m->m_klu;
    if(m->m_size<=P3_ROWS || m->m_size>65535 || m->m_factorInfo || m->m_flags ||
       !o || o->layout || !o->row_layout || !o->numeric || !o->symbolic)return 0;
    /* A wide factor owns a smaller core, but the winding terms are still
       positions in the original matrix. Both factor paths invalidate this
       list before refactoring, including edits to the low part alone. */
    int n=o->numeric->n;
    if(n!=o->symbolic->n)return 0;
    return o->plan ? o->wide && n>0 && n<m->m_size : n==m->m_size;
}
static inline int full_low_propose(const sparsematrix_t *m,const double *low,const double *x,double *r){
    if(!full_low_usable(m))return 0;
    wwpg_klu *o=m->m_klu;
    const int n=m->m_size;
    if(!o->low_seen){
        o->low_seen=1;
        return 0;
    }
    if(o->low_seen==1){
        o->low_seen=2;
        o->low_count=-1;
        if(!o->low_terms)o->low_terms=malloc((size_t)n*sizeof(*o->low_terms));
        if(!o->low_terms)return 0;
        int count=0;
        /* The first write (including a low-only coefficient change) marks
           this factor for refresh. Record all nonzeros including subnormals,
           independent of the current DAZ bit. No FP operation in discovery. */
        for(int col=0;col<n;++col){
            for(int i=m->m_columns[col];i<m->m_columns[col+1];++i){
                uint64_t bits;
                memcpy(&bits,low+i,sizeof bits);
                if(!(bits<<1))continue;
                if(count>=n)return 0;
                o->low_terms[count].i=i;
                o->low_terms[count++].col=col;
            }
        }
        o->low_count=count;
    }
    if(o->low_count<0)return 0;
    for(int k=0;k<o->low_count;++k){
        int i=o->low_terms[k].i;
        if(low[i]!=0.)r[m->m_rowIndices[i]]-=low[i]*x[o->low_terms[k].col];
    }
    return 1;
}
