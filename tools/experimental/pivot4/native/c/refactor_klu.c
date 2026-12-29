/* Experimental guarded numeric refactor. Recompute coefficients on every call;
   fresh pivoting remains the fallback. No stale factors or relaxed PG criteria. */
#define wwpg_klu_factor wwpg_klu_full_factor
#define wwpg_klu_solve wwpg_klu_original_solve
#include "live_klu.c"
#undef wwpg_klu_factor
#undef wwpg_klu_solve
#include <stdatomic.h>
#include <float.h>
#include "rejected_capture.h"

static _Atomic uint64_t full_factors, refactors, refactor_fallbacks, accuracy_fallbacks;
static _Atomic uint64_t correction_retries, warm_initial_estimates;
__declspec(dllexport) uint64_t wwpg_warm_count(void) { return atomic_load(&warm_initial_estimates); }
__declspec(dllexport) uint64_t wwpg_refine_count(void) { return atomic_load(&correction_retries); }
__declspec(dllexport) void wwpg_refactor_stats(uint64_t *out) {
    out[0]=atomic_load(&full_factors); out[1]=atomic_load(&refactors);
    out[2]=atomic_load(&refactor_fallbacks); out[3]=atomic_load(&accuracy_fallbacks);
}
__declspec(dllexport) int wwpg_refactor_matrix_stats(sparsematrix_t *matrix,uint64_t *out) {
    if(matrix->m_factorInfo || !wwpg_klu_ready(matrix)) return -1003;
    out[0]=matrix->m_klu->numeric->lnz;
    out[1]=matrix->m_klu->numeric->unz;
    out[2]=matrix->m_klu->numeric->nzoff;
    return 0;
}

#include "step_assemble.h"
static int cells_ref(wwpg_klu *o,const cut_plan *p) {
    if(o->groups && o->groups->rc_ready && o->maps){
        ++o->groups->rc_calls;
        o->groups->rc_groups+=o->groups->cell_map.total;
        return rc_factor((int*)p->cc,(int*)p->rr,o->block,p->nz,o->symbolic,o->numeric,&o->common,&o->groups->cell_map);
    }
    if(o->groups)++o->groups->rc_misses;
    return fast71((int*)p->cc,(int*)p->rr,o->block,p->nz,o->symbolic,o->numeric,&o->common);
}
static int fresh(sparsematrix_t *matrix) {
    atomic_fetch_add(&full_factors,1);
    int result=cut_full(matrix,0);
    if(result && matrix->m_klu && matrix->m_klu->plan) {
        atomic_fetch_add(cut_stats+4,1);return cut_full(matrix,1);
    }
    return result;
}

int wwpg_klu_factor(sparsematrix_t *matrix) {
    full_low_changed(matrix->m_klu);
    step_mask *w=step_access(matrix);
    const observation *choice=select_layout(matrix,w);
    if(matrix->m_klu && matrix->m_klu->layout!=choice)wwpg_klu_free(matrix);
    if(matrix->m_opts.Fact==DOFACT || !wwpg_klu_ready(matrix)) return fresh(matrix);
    int valid=validate_factors(matrix);
    if(valid) return valid;
    wwpg_klu *owner=matrix->m_klu;
    /* The ordinary guarded matrix writer owns this exact CSC pattern. New
       structure/resize/clear destroys the owner before arriving here. */
    if(!slot_range_valid(matrix) && !p3_finite(matrix->m_elements,matrix->m_elementCount)) return -1004;
    atomic_fetch_add(&refactors,1);
    const cut_plan *p=owner->plan;
    if(p && !refresh_step(step_access(matrix),owner,matrix)){
        atomic_fetch_add(cut_stats+3,1);return cut_full(matrix,1);
    }
    if(p)atomic_fetch_add(cut_stats+2,1);
    int result=WWPG_PROFILE_VALUE(matrix->m_profile,WWPG_LU_KERNEL,int,
        (p ? cells_ref(owner,p)
                     : klu_refactor(matrix->m_columns,matrix->m_rowIndices,matrix->m_elements,owner->symbolic,owner->numeric,&owner->common)));
    if(result && owner->common.status==KLU_OK) {
        valid=validate_factors(matrix);
        if(valid) return valid;
        double *diagonal=owner->numeric->Udiag;
        int finite=1;
        for(int i=0;i<order_n(matrix);++i) if(!isfinite(diagonal[i]) || diagonal[i]==0) finite=0;
        if(finite) return 0;
    }
    atomic_fetch_add(&refactor_fallbacks,1);
    return fresh(matrix);
}

/* Check the actual solved equations after refinement. The temporary answer is
   still private: PG's RHS and state buffers have not been written. */
static int accurate(sparsematrix_t *matrix,const double *input) {
    return equation_residual(matrix,input,1);
}

/* Factors, RHS layout and finiteness were checked by the enclosing solve.
   Keep the answer private throughout both corrections and certification. */
#define SCAN_ADD
#include "four_scan.h"
#include "step_error.h"
void step_tail(const sparsematrix_t *,const double *,double *);
static int private_solve(sparsematrix_t *matrix,const double *input) {
    wwpg_klu *owner=matrix->m_klu;
    int warm=owner->result_valid;
    /* Eligibility is consumed before any operation can fail. A failed solve
       or certificate must cold-start the existing fresh-pivot fallback. */
    owner->result_valid=0;
    if(warm) {
        atomic_fetch_add(&warm_initial_estimates,1);
    } else {
        memcpy(owner->result,input,(size_t)matrix->m_size*sizeof(double));
        if(!substitute(owner,matrix->m_size,owner->result) ||
           owner->common.status!=KLU_OK) return status(&owner->common);
    }
    /* This is the CURRENT matrix and RHS. Old coefficients/factors are never
       reused: only the private initial estimate survives successful calls. */
    step_mask *w=step_access(matrix);
    int can=use_error(w,matrix,input,warm);
    if(can) {
        if(!selective_rows(w,matrix,input))return -1004;
    } else {
        if(w)w->checked=0;
        if(!residual(matrix,input))return -1004;
    }
    step_tail(matrix,owner->result,owner->correction);
    if(!substitute(owner,matrix->m_size,owner->correction) ||
       owner->common.status!=KLU_OK) return status(&owner->common);
    if(!ordered_step_add(owner->result,owner->correction,matrix->m_size))return -1004;
    return 0;
}

#include "first_rows.h"
static int certify(sparsematrix_t *matrix,const double *input) {
    if(before_retry(matrix,input)) return 1;
    wwpg_klu *owner=matrix->m_klu;
    /* accurate() left b-A*x in correction. Permit one additional correction
       before the fresh-pivot fallback; external RHS/state remain untouched. */
    if(!p3_finite(owner->correction,matrix->m_size)) return 0;
    step_tail(matrix,owner->result,owner->correction);
    atomic_fetch_add(&correction_retries,1);
    if(!substitute(owner,matrix->m_size,owner->correction) ||
       owner->common.status!=KLU_OK) return 0;
    if(!ordered_step_add(owner->result,owner->correction,matrix->m_size))return 0;
    return accurate(matrix,input);
}

/* Final-failure refinement only. Re-solve an inaccurate row for its diagonal
   unknown in extended precision, then certify the WHOLE original equation.
   Two bounded sweeps, no allocation, no changed tolerance or published trial. */
static int polish_equations(sparsematrix_t *matrix,const double *input) {
    wwpg_klu *owner=matrix->m_klu;int n=matrix->m_size;
    const int32_t *offsets=owner->row_layout,*positions=offsets+n+1,*columns=positions+matrix->m_elementCount;
    unsigned short previous,wide;
    __asm__ volatile("fnstcw %0" : "=m"(previous));wide=(previous&~0x0300u)|0x0300u;
    __asm__ volatile("fldcw %0" : : "m"(wide));
    int accepted=0;
    for(int sweep=0;sweep<2 && !accepted;sweep++) {
        for(int row=0;row<n;row++) {
            long double residual=input[row],other=input[row],scale=fabsl((long double)input[row]),diagonal=0;
            for(int p=offsets[row];p<offsets[row+1];p++) {
                long double coefficient=matrix->m_elements[positions[p]];
                long double product=coefficient*(long double)owner->result[columns[p]];
                residual-=product;scale+=fabsl(product);
                if(columns[p]==row)diagonal=coefficient;else other-=product;
            }
            if(diagonal!=0 && isfinite(diagonal) && isfinite(residual) && isfinite(scale) &&
               fabsl(residual)>4.0L*DBL_EPSILON*scale) {
                double value=(double)(other/diagonal);
                if(isfinite(value))owner->result[row]=value;
            }
        }
        accepted=accurate(matrix,input);
    }
    __asm__ volatile("fldcw %0" : : "m"(previous));return accepted;
}

#include "coupled_repair.h"

int wwpg_klu_solve(sparsematrix_t *matrix,SuperMatrix *rhs) {
    /* A changed model owner can have no edits. Never retain the reduced
       factorization on a solve that bypassed refactorization in that case. */
    if(matrix->m_klu && matrix->m_klu->plan){
        step_mask *w=step_access(matrix);
        const observation *current=select_layout(matrix,w);
        if(!matrix->m_klu || !current || matrix->m_klu->layout!=current){
            int rc=cut_full(matrix,1);
            if(rc)return rc;
        }
    }
    int valid=validate_factors(matrix);
    if(valid) return valid;
    if(!rhs || rhs->Stype!=SLU_DN || rhs->Dtype!=SLU_D || rhs->ncol!=1 ||
       rhs->nrow!=matrix->m_size || !rhs->Store) return -3105;
    DNformat *storage=rhs->Store;
    if(storage->lda<matrix->m_size || !storage->nzval) return -3105;
    double *input=storage->nzval;
    if(!p3_finite(input,matrix->m_size)) return -1004;
    int result=private_solve(matrix,input);
    if(result==SPARSE_MATRIX_ALLOCATION_FAILED) return result;
    if(result || !certify(matrix,input)) {
        atomic_fetch_add(&accuracy_fallbacks,1);
        if(matrix->m_klu->plan){
            atomic_fetch_add(cut_stats+4,1);
            /* One fresh reduced pivot search, before cold full fallback.
               Never reuse a failed correction or weaken the full certificate. */
            result=fresh(matrix);
            if(!result && matrix->m_klu->plan){
                result=private_solve(matrix,input);
                if(!result && certify(matrix,input))goto certified;
                result=cut_full(matrix,1);
            }else if(result)result=cut_full(matrix,1);
        }else result=fresh(matrix);
        if(result) return result;
        result=private_solve(matrix,input);
        if(result) return result;
        if(!certify(matrix,input) && !polish_equations(matrix,input) && !repair_coupled_equations(matrix,input)) {
            wwpg_capture_rejected(matrix,input,matrix->m_klu->result,matrix->m_klu->correction,-3110);
            return -3110;
        }
    }
certified:
    remember_error(matrix,input);
    /* Re-enable the estimate only after the unchanged certificate passed. */
    if(matrix->m_klu->plan)atomic_fetch_add(cut_stats+5,1);
    matrix->m_klu->result_valid=1;
    memcpy(input,matrix->m_klu->result,(size_t)matrix->m_size*sizeof(double));
    return 0;
}
