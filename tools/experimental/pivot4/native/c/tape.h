extern int p3_finite(const double *,int);
#include "step_mask.h"
#include <stdatomic.h>
typedef struct { int i, first, nl, nu; double d; } cut;
typedef struct { int ix; double v; } term;
typedef struct { int to, from; } pair_ix;
typedef struct cut_plan {
    int size,entries;
    int n,nz,guards,ndelta,nload;
    const int *cols,*rows,*cc,*rr,*live;
    const cut *cuts;
    const term *edges,*guard,*delta;
    const pair_ix *load;
} cut_plan;
#include <jni.h>
static _Atomic uint64_t cut_stats[6];
JNIEXPORT jlong JNICALL Java_offline_OrderedStamps_accepted(JNIEnv *env,jclass type){
    return (jlong)atomic_load(cut_stats+5);
}
#include <stdio.h>
__declspec(dllexport) void cut_counts(uint64_t *out) {
    for(int i=0;i<6;i++)out[i]=atomic_load(cut_stats+i);
}
static int fit_interior(const cut_plan *p,const double *a) {
    for(int i=0;i<p->guards;i++){
        const term *t=p->guard+i;
        if(memcmp(a+t->ix,&t->v,sizeof(double)))return 0;
    }
    return 1;
}
static int match_pattern(const cut_plan *p,const sparsematrix_t *m) {
    return m->m_size==p->size && m->m_elementCount==p->entries &&
        !memcmp(p->cols,m->m_columns,(p->size+1)*sizeof(int)) && !memcmp(p->rows,m->m_rowIndices,p->entries*sizeof(int));
}
#include "pass_rows.h"
#include "layout.h"
#include "game_tracker.h"
static int assemble(wwpg_klu *o,const sparsematrix_t *m) {
    const cut_plan *p=o->plan;
    double *v=o->block;
    if(!match_pattern(p,m)||!fit_interior(p,m->m_elements))return 0;
    memset(v,0,sizeof(double)*p->nz);
    for(int i=0;i<p->nload;i++)v[p->load[i].to]=m->m_elements[p->load[i].from];
    for(int i=0;i<p->ndelta;i++)v[p->delta[i].ix]-=p->delta[i].v;
    if(!p3_finite(v,p->nz))return 0;
    return 1;
}
#define P3_NAME fast71
#define P3_UNROLL 7
#define P3_DIV 1
#include "oneblock.h"

#include "direct_core.h"
static int substitute(wwpg_klu *o,int n,double *x) {
    const cut_plan *p=o->plan;
    if(!p)return klu_solve(o->symbolic,o->numeric,n,1,x,&o->common);
    if(n!=p->size || o->numeric->n!=p->n || o->symbolic->n!=p->n) {o->common.status=KLU_INVALID;return 0;}
    double *b=o->block+p->nz;
    int fast_pass=o->layout && o->layout->ready && (_mm_getcsr()&0xffc0u)==0x1f80u;
    if(fast_pass){
        rows_fwd(&o->layout->passive,x);
    } else for(int t=0;t<p->size-p->n;t++){
        const cut *c=p->cuts+t;
        const term *l=p->edges+c->first;
        double r=x[c->i];
        for(int j=0;j<c->nl;j++)x[l[j].ix]-=r*l[j].v;
    }
    if(!solve_core(o,p,x,b))return 0;
    if(fast_pass){
        rows_rev(&o->layout->passive,x);
    } else for(int t=p->size-p->n;t-->0;){
        const cut *c=p->cuts+t;
        const term *u=p->edges+c->first+c->nl;
        double r=x[c->i];
        for(int j=0;j<c->nu;j++)r-=x[u[j].ix]*u[j].v;
        x[c->i]=r/c->d;
    }
    return 1;
}
