/* Uses the compiled candidate's actual componentwise certificate. */
#include "refactor_klu.c"
#include <assert.h>

enum { max_n = coupled_limit+1 };

static unsigned short x87_control(void) {
    unsigned short value;
    __asm__ volatile("fnstcw %0" : "=m"(value));
    return value;
}

static unsigned short x87_flags(void) {
    unsigned short value;
    __asm__ volatile("fnstsw %0" : "=am"(value));
    return value & 63;
}

static void expect(int n, double a[max_n][max_n], const double *rhs, double *x,
                   int accepted, int unmask_sse) {
    double values[max_n*max_n], correction[max_n], before[max_n], original_residual[max_n];
    double rhs_before[max_n];
    int32_t layout[max_n+1+2*max_n*max_n];
    int nz=0;
    for (int row=0; row<n; ++row) {
        layout[row]=nz;
        for (int col=0; col<n; ++col) if (a[row][col]!=0) values[nz++]=a[row][col];
    }
    layout[n]=nz;
    int k=0;
    for (int row=0; row<n; ++row) for (int col=0; col<n; ++col) {
        if (a[row][col]==0) continue;
        layout[n+1+k]=k;
        layout[n+1+nz+k]=col;
        ++k;
    }
    sparsematrix_t matrix={0}; wwpg_klu owner={0};
    owner.row_layout=layout; owner.result=x; owner.correction=correction;
    matrix.m_klu=&owner; matrix.m_size=n; matrix.m_elementCount=nz; matrix.m_elements=values;
    size_t bytes=(size_t)n*sizeof(double);
    memcpy(before,x,bytes); memcpy(rhs_before,rhs,bytes);
    assert(!accurate(&matrix,rhs));
    memcpy(original_residual,correction,bytes);
    unsigned original=_mm_getcsr();
    if (unmask_sse) _mm_setcsr((original & ~0x200u) & ~63u);
    unsigned csr=_mm_getcsr(); unsigned short cw=x87_control(), flags=x87_flags();
    int observed=repair_coupled_equations(&matrix,rhs);
    assert(x87_control()==cw && x87_flags()==flags && _mm_getcsr()==csr);
    _mm_setcsr(original);
    assert(observed==accepted && memcmp(rhs_before,rhs,bytes)==0);
    if (accepted) {
        assert(accurate(&matrix,rhs));
        for (int i=0; i<n; ++i) assert(x[i]==1.0);
    } else {
        assert(memcmp(before,x,bytes)==0 && memcmp(original_residual,correction,bytes)==0);
    }
}

int main(void) {
    double a[max_n][max_n]={{0}}, rhs[max_n], x[max_n];
    const double e=0x1p-32;
    /* Each accepted correction to row i exposes the initially exact row i+1. */
    for (int n=2;n<=4;n+=2) {
        for (int i=0;i<n;++i) {
            a[i][i]=1.0; if(i) a[i][i-1]=1.0;
            rhs[i]=i ? 2.0 : 1.0; x[i]=1.0+(i&1 ? -e : e);
        }
        expect(n,a,rhs,x,n==2,0);
    }
    memset(a,0,sizeof(a)); a[0][1]=a[1][0]=1.0;
    rhs[0]=rhs[1]=1.0; x[0]=1.0+e; x[1]=1.0-e;
    expect(2,a,rhs,x,0,1); /* Caller enabled FP traps. */
    expect(2,a,rhs,x,1,0); /* Both diagonal entries zero, real local pivot needed. */
    x[0]=x[1]=0.0; expect(2,a,rhs,x,0,0);
    a[0][0]=a[1][1]=1.0; rhs[0]=rhs[1]=2.0; x[0]=x[1]=1.0+e;
    expect(2,a,rhs,x,0,0); /* Singular submatrix. */
    memset(a,0,sizeof(a));
    for (int i=0;i<max_n;++i) { a[i][i]=1.0; rhs[i]=1.0; x[i]=1.0+e; }
    expect(max_n,a,rhs,x,0,0);
    expect(coupled_limit,a,rhs,x,1,0);
    rhs[0]=NAN; expect(1,a,rhs,x,0,0);
    puts("PASS local pivots, boundary size, second-round propagation, rollback, singularity, gross/nonfinite errors, FP environment and unchanged public RHS");
    return 0;
}
