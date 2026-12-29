#include "step_mask.h"
/* Pivot3 reduced systems only. Fused copy/negate, then original SuperLU
   column order for y=A*x-b with unit strides. No fused multiply-add. */
static __attribute__((noinline,noclone)) double checked_trial(solver_t *s) {
    sparsematrix_t *m=&s->m_A;
    unsigned saved=_mm_getcsr();
    if(!m->m_klu || !m->m_klu->plan || s->m_size!=m->m_size || !step_access(m) ||
       m->m_elementCount<1 || m->m_factorInfo || (m->m_flags&SPARSE_MATRIX_STRUCTURE_MODIFIED) ||
       m->m_A.Store!=&m->m_Astore || m->m_Astore.colptr!=m->m_columns ||
       m->m_Astore.rowind!=m->m_rowIndices || m->m_Astore.nzval!=m->m_elements ||
       m->m_Astore.nnz!=m->m_elementCount || (saved&0x9fc0u)!=0x1f80u)
        return wwpg_complete_residual(s);

    const int *cc=m->m_columns,*ri=m->m_rowIndices;
    const double *a=m->m_elements,*x=s->m_state,*b=s->m_b;
    WWPG_PROFILE_VOID(m->m_profile,WWPG_RESIDUAL_MULTIPLY,{
        double *restrict r=s->m_residual;
        for(int i=0;i<m->m_size;i++)r[i]=-b[i];
        for(int j=0;j<m->m_size;j++){
            double t=x[j];
            if(t!=0.) for(int k=cc[j];k<cc[j+1];k++)r[ri[k]]+=t*a[k];
        }
    });
    double norm=WWPG_PROFILE_VALUE(m->m_profile,WWPG_RESIDUAL_NORM,double,solver_residual_norm(s));
    if(isfinite(norm))return norm;
    _mm_setcsr(saved);
    return wwpg_complete_residual(s);
}
