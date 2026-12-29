/* The graph and pivot rows belong to this reduction, never to the world.
 * Only the symbolic grouping survives a row refresh. Every coefficient and
 * every RHS is current, including the entries that cross a separator. */
#include "nested_graph.h"
#ifdef NESTED_TEST
static int ng_inject(const char *name){
    const char *s=getenv("P5_NESTED_TEST");return s&&!strcmp(s,name);
}
#else
#define ng_inject(x) 0
#endif
static int ng_active(const wwpg_klu *o){return o&&o->wide&&o->wide->zones;}
static void ng_clear_numeric(wwpg_klu *o){
    release_panels(o);
    free(o->maps);o->maps=NULL;
    klu_free_numeric(&o->numeric,&o->common);
}
/* Called only on a private failed attempt, before a cold ordinary solve. */
static void ng_disable(wwpg_klu *o){
    if(!ng_active(o))return;
    ng_clear_numeric(o);
    klu_free_symbolic(&o->symbolic,&o->common);
    free(o->wide->zones);o->wide->zones=NULL;
    o->common.status=KLU_OK;o->common.user_data=NULL;
    o->result_valid=0;o->wide->drops++;
}
/* Count L entries read at every U dependency. Verify the region restriction
 * and all permutations before indexing into a new factorization. */
static uint64_t ng_work(sparsematrix_t *m,const klu_symbolic *s,const klu_numeric *v,const unsigned char *zones){
    const int n=order_n(m);
    if(!s||!v||s->n!=n||v->n!=n||s->nblocks!=1||v->nblocks!=1||
       v->nzoff||s->nzoff||!s->R||s->R[0]||s->R[1]!=n||!v->Rs||
       !v->Udiag||!v->LUsize||!v->LUbx||!v->LUbx[0]||!v->Llen||!v->Ulen||!v->Uip||
       !permutation(m,s->P)||!permutation(m,s->Q)||!permutation(m,v->Pnum)||!permutation(m,v->Pinv))return 0;
    uint64_t work=0;
    for(int k=0;k<n;k++){
        if(v->Pinv[v->Pnum[k]]!=k)return 0;
        if(zones&&(s->P[k]!=s->Q[k]||zones[v->Pinv[s->P[k]]]!=zones[k]))return 0;
        double piv=((double*)v->Udiag)[k];
        if(!isfinite(piv)||piv==0||v->Llen[k]<0||v->Llen[k]>=n-k||
           v->Ulen[k]<0||v->Ulen[k]>k||v->Uip[k]<0||
           (size_t)v->Uip[k]+((v->Ulen[k]+1)>>1)+v->Ulen[k]>v->LUsize[0])return 0;
        const int32_t *pred=(const int32_t*)((double*)v->LUbx[0]+v->Uip[k]);
        for(int j=0;j<v->Ulen[k];j++){
            int u=pred[j];if(u<0||u>=k)return 0;
            work+=(uint64_t)v->Llen[u];
        }
    }
    return work;
}
static klu_numeric *ng_factor(wwpg_klu *o,klu_symbolic *s,unsigned char *zones){
    klu_common *c=&o->common;const cut_plan *p=o->plan;
    if(c->user_data||!c->halt_if_singular||c->scale!=2||!s||s->nblocks!=1||s->n!=p->n)return NULL;
    /* KLU's single-block row coordinates are relative to the input P.
       P and Q are identical here. The kernel may pivot inside a front only. */
    c->user_data=zones;
    klu_numeric *v=klu_factor((int*)p->cc,(int*)p->rr,o->block,s,c);
    c->user_data=NULL;
    return v;
}
static int ng_good(uint64_t work,uint64_t base){
    return work>0 && work*100<=85*base;
}
/* Try once on the first actual refactor, with the original layout still valid.
 * Stop early for small, dense, inexpensive or disconnected blocks. */
static int ng_try(sparsematrix_t *m){
    wwpg_klu *o=m->m_klu;wide_plan *w=o->wide;
    const cut_plan *p=o->plan;int n=p->n,nz=p->nz;
    if(w->tried)return 0;
    w->tried=1;
    if(n<NG_MIN||n>NG_MAX||nz<n||nz>8*n||!o->maps||o->common.user_data)return 0;
    w->base_work=ng_work(m,o->symbolic,o->numeric,NULL);
    if(w->base_work<1500000)return 0;
    size_t scratch=ng_space(n,nz)+(size_t)n*sizeof(int),total=scratch+(size_t)n;
    if(ng_inject("memory")||!reserve_bytes(total))return 0;
    LARGE_INTEGER t0,t1,freq;QueryPerformanceFrequency(&freq);QueryPerformanceCounter(&t0);
    void *pool=malloc(scratch);
    unsigned char *z=malloc((size_t)n);
    klu_symbolic *s=NULL;klu_numeric *v=NULL;
    klu_common *c=&o->common;
    int *q=pool?(int*)((char*)pool+ng_space(n,nz)):NULL;
    if(!pool||!z||!ng_order(n,nz,p->cc,p->rr,o->symbolic->Q,q,z,pool))goto out;
    int btf=c->btf;c->btf=0;
    s=klu_analyze_given(n,(int*)p->cc,(int*)p->rr,q,q,c);
    c->btf=btf;
    if(!s||c->status!=KLU_OK||s->nblocks!=1||!permutation(m,s->P)||
       !permutation(m,s->Q)||memcmp(s->P,q,n*sizeof(int))||memcmp(s->Q,q,n*sizeof(int)))goto out;
    v=ng_factor(o,s,z);
    if(!v||c->status!=KLU_OK)goto out;
    w->new_work=ng_work(m,s,v,z);
    if(!ng_good(w->new_work,w->base_work)||ng_inject("decline"))goto out;
    ng_clear_numeric(o);
    klu_free_symbolic(&o->symbolic,c);
    o->symbolic=s;s=NULL;o->numeric=v;v=NULL;
    w->zones=z;z=NULL;w->bytes+=n;
    for(int i=0;i<n;i++)w->root+=w->zones[i]==30;
out:
    if(v)klu_free_numeric(&v,c);
    if(s)klu_free_symbolic(&s,c);
    free(z);free(pool);atomic_fetch_sub(&reserved,w->zones?scratch:total);
    c->status=KLU_OK;
    QueryPerformanceCounter(&t1);
    w->plan_us=(uint64_t)((t1.QuadPart-t0.QuadPart)*1.e6/freq.QuadPart);
    return w->zones!=NULL;
}
/* A failed factor attempt never changes a published result. Retain the same
 * tree on a successful repivot. Otherwise back out to ordinary KLU. */
static int ng_refresh(sparsematrix_t *m){
    wwpg_klu *o=m->m_klu;wide_plan *w=o->wide;
    w->refreshes++;
    o->numeric=ng_factor(o,o->symbolic,w->zones);
    uint64_t work=ng_work(m,o->symbolic,o->numeric,w->zones);
    if(o->common.status==KLU_OK && ng_good(work,w->base_work) && !ng_inject("escape")){
        w->new_work=work;return 1;
    }
    ng_disable(o);return 0;
}
