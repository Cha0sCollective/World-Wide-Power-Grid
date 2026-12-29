#include <xmmintrin.h>
/* Local live-feedback experiment. All nonlinear stopping rules remain in PG. */
#include "live_klu.h"
#include <math.h>
#include <float.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "tape.h"
#define WIDE_DIAGNOSTIC 1
#include "wide.h"
extern int wide_scope(const sparsematrix_t *m);
#include "buckets.h"
#include "full_low.h"
#include "cells_forward.h"
static int order_n(sparsematrix_t *m){return m->m_klu->plan?m->m_klu->plan->n:m->m_size;}
static int permutation(sparsematrix_t *matrix, const int32_t *values) {
    if(!values || !matrix->m_permutationSeen) return 0;
    memset(matrix->m_permutationSeen, 0, (size_t)order_n(matrix));
    for(int i=0; i<order_n(matrix); ++i) {
        int value=values[i];
        if(value<0 || value>=order_n(matrix) || matrix->m_permutationSeen[value]) return 0;
        matrix->m_permutationSeen[value]=1;
    }
    return 1;
}

static int status(klu_common *common) {
    if(common->status==KLU_OUT_OF_MEMORY) return SPARSE_MATRIX_ALLOCATION_FAILED;
    if(common->status==KLU_TOO_LARGE) return SPARSE_MATRIX_INVALID_SIZE;
    return -3100-common->status;
}

static void release_panels(wwpg_klu *o);
void wwpg_klu_free(sparsematrix_t *matrix) {
    wwpg_klu *owner=matrix->m_klu;
    if(!owner) return;
    release_panels(owner);
    free(owner->maps);owner->maps=NULL;
    klu_free_numeric(&owner->numeric, &owner->common);
    klu_free_symbolic(&owner->symbolic, &owner->common);
    wide_release(owner->wide);
    free(owner->low_terms);
    free(owner->groups);free(owner->block);free(owner->result); free(owner->correction); free(owner->row_layout); free(owner);
    matrix->m_klu=NULL;
}

int wwpg_klu_ready(sparsematrix_t *matrix) {
    return matrix->m_klu && matrix->m_klu->numeric && matrix->m_klu->symbolic && matrix->m_klu->row_layout;
}

static int original_validate(sparsematrix_t *matrix) {
    wwpg_klu *owner=matrix->m_klu;
    if(!wwpg_klu_ready(matrix)) return -1003;
    if(owner->symbolic->n!=order_n(matrix) || owner->numeric->n!=order_n(matrix)) return -1003;
    if(!permutation(matrix,owner->symbolic->P) || !permutation(matrix,owner->numeric->Pnum) ||
       !permutation(matrix,owner->numeric->Pinv)) return -1001;
    if(!permutation(matrix,owner->symbolic->Q)) return -1002;
    for(int i=0;i<order_n(matrix);++i)
        if(owner->numeric->Pinv[owner->numeric->Pnum[i]]!=i) return -1001;
    return 0;
}

/* Only successful permutations can seed a snapshot. Numeric replacement
   discards it. Never cache a numerical coefficient or a solution. */
static int validate_factors(sparsematrix_t *matrix) {
    if(!wwpg_klu_ready(matrix))return -1003;
    wwpg_klu *o=matrix->m_klu;
    if(!o->plan && matrix->m_size<=P3_ROWS)return original_validate(matrix);
    const int n=order_n(matrix);
    if(o->symbolic->n!=n || o->numeric->n!=n)return -1003;
    if(!matrix->m_permutationSeen || n<1 || n>65535)return original_validate(matrix);
    const size_t bytes=(size_t)n*sizeof(int32_t);
    const int32_t *v[4]={o->symbolic->P,o->symbolic->Q,o->numeric->Pnum,o->numeric->Pinv};
    if(o->maps) {
        int i=0;
        if(o->maps[0]==n) {
            for(;i<4;++i) if(!v[i] || memcmp(o->maps+1+n*i,v[i],bytes)!=0)break;
            if(i==4)return 0;
        }
        release_panels(o);
        if(o->groups)o->groups->rc_ready=0;
        free(o->maps);o->maps=NULL;
    }
    int result=original_validate(matrix);
    if(result)return result;
    o->maps=malloc(sizeof(int32_t)+4*bytes);
    if(o->maps) {
        o->maps[0]=n;
        for(int i=0;i<4;i++)memcpy(o->maps+1+n*i,v[i],bytes);
    }
    return 0;
}

/* Pattern-only indices live and die with the existing factor owner. Values
   are always read from the current CSC storage; none are copied or cached. */
static int row_layout_build(sparsematrix_t *matrix,wwpg_klu *owner) {
    size_t n=(size_t)matrix->m_size,nz=(size_t)matrix->m_elementCount;
    if(n+1>SIZE_MAX/sizeof(int32_t)||nz>(SIZE_MAX/sizeof(int32_t)-(n+1))/2)return SPARSE_MATRIX_INVALID_SIZE;
    owner->row_layout=malloc((n+1+2*nz)*sizeof(int32_t));
    if(!owner->row_layout)return SPARSE_MATRIX_ALLOCATION_FAILED;
    int32_t *offsets=owner->row_layout,*positions=offsets+n+1,*columns=positions+nz;
    memset(offsets,0,(n+1)*sizeof(int32_t));
    for(size_t i=0;i<nz;i++)offsets[matrix->m_rowIndices[i]+1]++;
    for(size_t r=1;r<=n;r++)offsets[r]+=offsets[r-1];
    /* Fill backwards, yielding ascending original columns within every row. */
    for(int col=matrix->m_size-1;col>=0;col--){
        for(int i=matrix->m_columns[col+1]-1;i>=matrix->m_columns[col];i--){
            int position=--offsets[matrix->m_rowIndices[i]+1];positions[position]=i;columns[position]=col;
        }
    }
    for(size_t r=0;r<n;r++)offsets[r]=offsets[r+1];offsets[n]=(int32_t)nz;
    return 0;
}
#include "step_mask.h"
#include "nested.h"
static int cut_full(sparsematrix_t *matrix,int force_full) {
    full_low_changed(matrix->m_klu);
    step_mask *smap=step_access(matrix);
    if(smap){smap->state=0;smap->checked=0;smap->plan=NULL;}
    if(force_full && smap)smap->choice=NULL;
    int n=matrix->m_size, count=matrix->m_elementCount;
    if(n<1 || (size_t)n>SIZE_MAX/sizeof(double) || !matrix->m_columns ||
       count<1 || !matrix->m_rowIndices || !matrix->m_elements) return SPARSE_MATRIX_INVALID_SIZE;
    if(matrix->m_columns[0]!=0 || matrix->m_columns[n]!=count) return SPARSE_MATRIX_INVALID_SIZE;
    for(int col=0;col<n;++col) {
        int begin=matrix->m_columns[col], end=matrix->m_columns[col+1];
        if(begin<0 || end<begin || end>count) return SPARSE_MATRIX_INVALID_SIZE;
        for(int i=begin;i<end;++i) {
            int row=matrix->m_rowIndices[i];
            if(row<0 || row>=n || (i>begin && row<=matrix->m_rowIndices[i-1])) return SPARSE_MATRIX_INVALID_SIZE;
            if(!isfinite(matrix->m_elements[i])) return -1004;
        }
    }
    if(force_full||matrix->m_opts.Fact==DOFACT) wwpg_klu_free(matrix);
    if(!matrix->m_klu) {
        wwpg_klu *owner=calloc(1,sizeof(*owner));
        if(!owner) return SPARSE_MATRIX_ALLOCATION_FAILED;
        klu_defaults(&owner->common);
        owner->common.ordering=0; owner->common.btf=1;
        owner->common.tol=1.0; owner->common.scale=0; owner->common.halt_if_singular=1;
        owner->result=malloc((size_t)n*sizeof(double));
        owner->correction=malloc((size_t)n*sizeof(double));
        matrix->m_klu=owner;
        if(!owner->result || !owner->correction)return SPARSE_MATRIX_ALLOCATION_FAILED;
        
        int layout=row_layout_build(matrix,owner);if(layout)return layout;
        if(!force_full && n>P3_ROWS && wide_scope(matrix)){
            wide_make(owner,matrix);
        }else if(!force_full && smap && smap->choice){
            owner->layout=smap->choice;
            owner->plan=&owner->layout->plan;
            owner->block=malloc(sizeof(double)*(owner->plan->nz+owner->plan->n));
            if(!owner->block){owner->plan=NULL;owner->layout=NULL;smap->choice=NULL;}
            else owner->groups=make_groups(owner,matrix);
        }
    }
    wwpg_klu *owner=matrix->m_klu;

    const cut_plan *p=owner->plan;
    int *cols=matrix->m_columns,*rows=matrix->m_rowIndices;
    double *vals=matrix->m_elements;
    if(p){
        if(!(owner->wide ? wide_fill(owner,matrix) : assemble(owner,matrix)))return -3201;
        cols=(int*)p->cc;rows=(int*)p->rr;n=p->n;vals=owner->block;
        atomic_fetch_add(cut_stats,1);
    }else atomic_fetch_add(cut_stats+1,1);
    release_panels(owner);
    if(owner->groups)owner->groups->rc_ready=0;
    free(owner->maps);owner->maps=NULL;
    klu_free_numeric(&owner->numeric,&owner->common);
    if(ng_active(owner)&&ng_refresh(matrix))return validate_factors(matrix);
    if(!owner->symbolic) {
        owner->symbolic=klu_analyze(n,cols,rows,&owner->common);
        if(!owner->symbolic || owner->common.status!=KLU_OK) return status(&owner->common);
    }
    if(!permutation(matrix,owner->symbolic->P)) return -1001;
    if(!permutation(matrix,owner->symbolic->Q)) return -1002;
    owner->numeric=WWPG_PROFILE_VALUE(matrix->m_profile,WWPG_LU_KERNEL,klu_numeric *,
        klu_factor(cols,rows,vals,owner->symbolic,&owner->common));
    if(!owner->numeric || owner->common.status!=KLU_OK) return status(&owner->common);
    int checked=validate_factors(matrix);
    if(!checked && p && owner->maps && owner->groups)
        owner->groups->rc_ready=rc_prepare(owner->symbolic,owner->numeric,&owner->common,p->cc,p->rr,&owner->groups->cell_map);
    return checked;
}

/* The extended residual is scoped to this calculation. Never change MXCSR or
   leave the caller's x87 precision mode changed, including on rejected output. */
/* Each row sees exactly the original CSC column order. Running sums stay
   local instead of being loaded/stored in a scratch vector for every entry. */
/* Keep each row's original column order and extended-precision arithmetic. */
static inline int ordered_equations(sparsematrix_t *matrix,const double *rhs,
        unsigned short original,int certify,int defer_finite) {
    wwpg_klu *owner=matrix->m_klu;int n=matrix->m_size;
    const int32_t *offsets=owner->row_layout,*positions=offsets+n+1,*columns=positions+matrix->m_elementCount;
    unsigned short wide=(original&~0x0300u)|0x0300u;
    __asm__ volatile("fldcw %0"::"m"(wide));
    int valid=1;
    for(int row=0;row<n;++row) {
        long double sum=(long double)rhs[row],scale=fabsl((long double)rhs[row]);
        for(int p=offsets[row];p<offsets[row+1];++p) {
            long double product=(long double)matrix->m_elements[positions[p]]*(long double)owner->result[columns[p]];
            sum-=product;
            if(certify) scale+=fabsl(product);
        }
        owner->correction[row]=(double)sum;
        if(!defer_finite && !isfinite(owner->correction[row])) valid=0;
        if(certify) {
            long double error=fabsl((long double)owner->correction[row]);
            /* With zero magnitude, the same bound already requires zero error. */
            if(!__builtin_isfinite(scale) || error>4.0L*DBL_EPSILON*scale) valid=0;
        }
    }
    if(defer_finite) {
        for(int row=0;row<n;++row) if(!isfinite(owner->correction[row])) valid=0;
    }
    __asm__ volatile("fldcw %0"::"m"(original));
    return valid;
}
static inline int equation_residual(sparsematrix_t *matrix,const double *rhs,int certify) {
    unsigned short original;
    __asm__ volatile("fnstcw %0":"=m"(original));
    if(matrix->m_klu->groups && matrix->m_size>=P3_MIN && matrix->m_size<=FN && matrix->m_elementCount<=FZ &&
       (original&0x3fu)==0x3fu && (_mm_getcsr()&0x1f80u)==0x1f80u){
        if(certify)return by_degree(matrix,rhs,original,1);
        return by_degree(matrix,rhs,original,0);
    }
    if(certify) return ordered_equations(matrix,rhs,original,1,0);
    unsigned mx;
    __asm__ volatile("stmxcsr %0":"=m"(mx));
    /* One contiguous finiteness pass is safe only when exceptions are masked.
       With traps enabled, preserve the original check at each row. */
    if((original&0x3fu)!=0x3fu || (mx&0x1f80u)!=0x1f80u)
        return ordered_equations(matrix,rhs,original,0,0);
    return ordered_equations(matrix,rhs,original,0,1);
}
static int residual(sparsematrix_t *matrix,const double *rhs){return equation_residual(matrix,rhs,0);}

