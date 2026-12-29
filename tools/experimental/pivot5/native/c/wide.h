/* Isolated experiment. Sparse symbolic contraction for the large native path.
 * The immutable schedule belongs to this CSC factor owner. Every refactor
 * recomputes every Schur update from the supplied coefficients. */
enum { W_MAX=32768, W_NNZ=262144, W_DEG=3 };
typedef struct { int diag, lo[W_DEG], up[W_DEG], dst[W_DEG*W_DEG]; } w_rule;
typedef struct wide_plan {
    cut_plan p;
    size_t bytes;
    w_rule *op;
    cut *c;
    term *e;
    double *scratch, *last;
    int *take;
    int used;
    unsigned char *zones;
    int tried,root;
    uint64_t base_work,new_work,plan_us,refreshes,drops,calls;
} wide_plan;
typedef struct { int diag, head, degree, id; } w_vertex;
typedef struct { int to, next, ix; } w_half;
typedef struct { int row, slot; } w_cell;
typedef struct {
    w_vertex *v; w_half *a;
    int next, cap, remaining;
} w_graph;
static void wide_release(wide_plan *w){
    if(!w)return;
    if(w->base_work>=1500000)fprintf(stderr,"Nested16 %d %d %llu %llu %llu %llu %llu %llu\n",
        w->p.n,w->root,(unsigned long long)w->base_work,(unsigned long long)w->new_work,
        (unsigned long long)w->plan_us,(unsigned long long)w->calls,
        (unsigned long long)w->refreshes,(unsigned long long)w->drops);
    size_t size=w->bytes;free(w->zones);free(w);atomic_fetch_sub(&reserved,size);
}
static int wide_current(const wwpg_klu *o,const sparsematrix_t *m){
    return o->wide && match_pattern(&o->wide->p,m) &&
        !memcmp(m->m_elements,o->wide->last,(size_t)m->m_elementCount*sizeof(double));
}
/* Edge h stored at column i names row j. h^1 names the reverse direction.
 * Reciprocal structural entries are independent, including explicit zeros. */
static int wide_edge(w_graph *g,int i,int j){
    w_vertex *v=g->v;
    int reverse=v[i].degree>v[j].degree;
    if(reverse){int t=i;i=j;j=t;}
    for(int h=v[i].head;h>=0;h=g->a[h].next){
        if(--g->remaining<0)return -1;
        if(g->a[h].to==j)return h^reverse;
    }
    int h=g->next;
    if(h+2>g->cap)return -1;
    g->next+=2;
    g->a[h]=(w_half){j,v[i].head,-1};
    g->a[h+1]=(w_half){i,v[j].head,-1};
    v[i].head=h;v[j].head=h+1;
    v[i].degree++;v[j].degree++;
    return h^reverse;
}
static int wide_compare(const void *a,const void *b){
    return ((const w_cell*)a)->row-((const w_cell*)b)->row;
}
static int wide_apply(wide_plan *w,int t){
    const w_rule *rule=w->op+t;
    cut *c=w->c+t;
    term *e=w->e+c->first;
    double *a=w->scratch;
    double d=a[rule->diag];
    if(!isfinite(d) || fabs(d)<1e-18)return 0;
    c->d=d;
    for(int j=0;j<c->nl;j++){
        double val=a[rule->lo[j]]/d;
        if(!(fabs(val)<=2.0))return 0;
        e[j].v=val;
    }
    for(int k=0;k<c->nu;k++){
        double val=a[rule->up[k]];
        if(!isfinite(val)||fabs(val)>2.0*fabs(d))return 0;
        e[c->nl+k].v=val;
        for(int j=0;j<c->nl;j++){
            int slot=rule->dst[W_DEG*k+j];
            a[slot]-=e[j].v*val;
            if(!isfinite(a[slot]))return 0;
        }
    }
    return 1;
}
static int wide_fill(wwpg_klu *o,const sparsematrix_t *m){
    wide_plan *w=o->wide;
    const cut_plan *p=&w->p;
    if(!match_pattern(p,m))return 0;
    memcpy(w->scratch,m->m_elements,sizeof(double)*p->entries);
    memset(w->scratch+p->entries,0,(w->used-p->entries)*sizeof(double));
    for(int t=0;t<p->size-p->n;t++)if(!wide_apply(w,t))return 0;
    for(int k=0;k<p->nz;k++)o->block[k]=w->scratch[w->take[k]];
    if(!p3_finite(o->block,p->nz))return 0;
    memcpy(w->last,m->m_elements,sizeof(double)*p->entries);
    return 1;
}
static int wide_make(wwpg_klu *o,const sparsematrix_t *m){
    const int n=m->m_size, nz=m->m_elementCount;
    /* Called only after full finite, range and sorted-unique CSC validation. */
    if(n<=P3_ROWS || n>W_MAX || nz<n || nz>W_NNZ || nz>20*n ||
       (_mm_getcsr()&0xffc0u)!=0x1f80u)return 0;
    const int cap=nz+9*n, halves=2*(nz+3*n);
    /* Integer counts are bounded above. Allocate the scratch graph separately. */
    size_t persistent=sizeof(wide_plan)+n*(sizeof(w_rule)+sizeof(cut)+2*W_DEG*sizeof(term))+
        (size_t)(cap+nz)*sizeof(double)+(size_t)(2*(n+1)+nz+n+2*cap)*sizeof(int);
    size_t tmp=n*(sizeof(w_vertex)+sizeof(w_cell))+halves*sizeof(w_half);
    if(!reserve_bytes(persistent+tmp))return 0;
    wide_plan *w=calloc(1,persistent);
    w_vertex *v=calloc(1,tmp);
    if(!w||!v){free(v);free(w);atomic_fetch_sub(&reserved,persistent+tmp);return 0;}
    w->bytes=persistent;
    cut_plan *p=&w->p;
    w->c=(cut*)(w+1);w->e=(term*)(w->c+n);
    w->scratch=(double*)(w->e+2*W_DEG*n);w->last=w->scratch+cap;
    w->op=(w_rule*)(w->last+nz);
    int *cols=(int*)(w->op+n),*rows=cols+n+1,*live=rows+nz;
    int *cc=live+n,*rr=cc+n+1;
    w->take=rr+cap;w->used=nz;
    p->cols=cols;p->rows=rows;p->cc=cc;p->rr=rr;p->live=live;
    p->cuts=w->c;p->edges=w->e;p->size=n;p->entries=nz;
    memcpy(cols,m->m_columns,(n+1)*sizeof(int));
    memcpy(rows,m->m_rowIndices,nz*sizeof(int));
    memcpy(w->scratch,m->m_elements,nz*sizeof(double));
    w_half *a=(w_half*)(v+n);
    w_cell *cells=(w_cell*)(a+halves);
    w_graph g={v,a,0,halves,128*(nz+n)};
    for(int i=0;i<n;i++)v[i]=(w_vertex){-1,-1,0,0};
    for(int i=0;i<n;i++)for(int k=cols[i];k<cols[i+1];k++){
        int j=rows[k];
        if(i==j){v[i].diag=k;continue;}
        int h=wide_edge(&g,i,j);
        if(h<0)goto reject;
        a[h].ix=k;
    }
    /* Protect endpoints of directed stamps before any arithmetic. Do not
       use bitwise symmetry of intermediate fill to choose the next pivot.
       No values are symmetrized and both directions are evaluated. */
    for(int i=0;i<n;i++)for(int h=v[i].head;h>=0;h=a[h].next){
        if(a[h].ix<0||a[h^1].ix<0||w->scratch[a[h].ix]!=w->scratch[a[h^1].ix]){
            v[i].id=1; break;
        }
    }
    int t=0,count=0;
    int lim=2;
    for(int pass=0;pass<32 && n-t>32;pass++){
        int before=t;
        for(int i=0;i<n && n-t>32;i++){
            int pivot=v[i].diag;
            if(v[i].id!=0||v[i].degree>lim||pivot<0)continue;
            double d=fabs(w->scratch[pivot]);
            if(d<1e-16 || !isfinite(d))continue;
            int halves_i[W_DEG],degree=0,ok=1;
            for(int h=v[i].head;h>=0;h=a[h].next){
                if(v[a[h].to].id<0)continue;
                if(degree==W_DEG)goto reject;
                halves_i[degree++]=h;
                if(a[h].ix<0 || a[h^1].ix<0)ok=0;
                for(int s=0;s<2;s++){
                    int ix=a[h^s].ix;
                    if(ix>=0&&fabs(w->scratch[ix])>d)ok=0;
                }
            }
            if(degree!=v[i].degree)goto reject;
            if(!ok)continue;
            cut *c=w->c+t;
            w_rule *rule=w->op+t;
            c->i=i;c->first=count;rule->diag=pivot;
            for(int side=0;side<2;side++)for(int k=0;k<degree;k++){
                int h=halves_i[k],ix=a[h^side].ix;
                if(ix<0)continue;
                w->e[count++].ix=a[h].to;
                if(side)rule->up[c->nu++]=ix;
                else rule->lo[c->nl++]=ix;
            }
            term *e=w->e+c->first;
            for(int k=0;k<c->nu;k++)for(int j=0;j<c->nl;j++){
                int col=e[c->nl+k].ix,row=e[j].ix;
                int *dst=&v[col].diag;
                if(row!=col){
                    int h=wide_edge(&g,col,row);
                    if(h<0)goto reject;
                    dst=&a[h].ix;
                }
                if(*dst<0){if(w->used>=cap)goto reject;*dst=w->used++;}
                rule->dst[W_DEG*k+j]=*dst;
            }
            if(!wide_apply(w,t))goto reject;
            v[i].id=-1;
            for(int k=0;k<degree;k++)--v[a[halves_i[k]].to].degree;
            t++;
        }
        if(before==t || (t-before<n/200 && lim<W_DEG)){
            if(lim==W_DEG){if(before==t) break;}else ++lim;
        }
    }
    if(t<n/8)goto reject;
    for(int i=0;i<n;i++)if(v[i].id>=0){live[p->n]=i;v[i].id=p->n++;}
    for(int j=0;j<p->n;j++){
        int i=live[j],k=0;
        if(v[i].diag>=0)cells[k++]=(w_cell){j,v[i].diag};
        for(int h=v[i].head;h>=0;h=a[h].next){
            int r=v[a[h].to].id;
            if(r>=0&&a[h].ix>=0)cells[k++]=(w_cell){r,a[h].ix};
        }
        if(k==0||p->nz+k>cap)goto reject;
        qsort(cells,k,sizeof(w_cell),wide_compare);
        for(int z=0;z<k;z++){
            rr[p->nz]=cells[z].row;w->take[p->nz++]=cells[z].slot;
        }
        cc[j+1]=p->nz;
    }
    /* Packing and reconstructing cost work on every solve. Check the
       actual retained entries, including fill, once per new factor owner.
       A valid low-yield layout still qualifies for stalled-step recovery. */
    if (4 * (nz - p->nz) < nz) {
        o->wide_declined=1;
        goto reject;
    }
    o->block=malloc(sizeof(double)*(p->nz+p->n));
    if(!o->block)goto reject;
    free(v);atomic_fetch_sub(&reserved,tmp);
    o->wide=w;o->plan=p;
    /* Positive row equilibration. Factor, refactor and solve share KLU's
       owned scale vector. Residuals use original unscaled coefficients. */
    o->common.scale=2;
#ifdef WIDE_DIAGNOSTIC
    static _Atomic unsigned messages;
    if(atomic_fetch_add(&messages,1)<6)
        fprintf(stderr,"Wide CSC rows=%d nnz=%d core=%d nnzCore=%d retainedBytes=%zu buildScratch=%zu\n",n,nz,p->n,p->nz,persistent,tmp);
#endif
    return 1;
reject:
    free(v);atomic_fetch_sub(&reserved,tmp);wide_release(w);return 0;
}
