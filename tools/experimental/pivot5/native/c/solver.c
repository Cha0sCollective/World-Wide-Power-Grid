#include "solver.h"
#include "live_klu.h"
#include "jni.h"
#include "sparse.h"
#include "util.h"
#include "blas.h"
#include <stdint.h>
#include <limits.h>
#include <xmmintrin.h>

void solver_init(solver_t *solver, void *rhsOpBuf, void *jacobianOpBuf, int cmdCount, void *auxBuf, JNIEnv *env, jobject mnaObj) {
    PG_TRACE("[Solver::Solver] entering");
    memset(solver, 0, sizeof(solver_t));
    solver->m_env = env;
    solver->m_mnaObject = mnaObj;
    solver->m_maxCmdCount = cmdCount;
    solver->m_rhsOpBuffer = (rhsop_t *) rhsOpBuf;
    solver->m_jacobianOpBuffer = (jacobianop_t *) jacobianOpBuf;
    solver->m_aux = (auxbuf_t *) auxBuf;

    sparsematrix_init(&solver->m_A);
    if(solver->m_A.m_factorInfo) return;

    solver->m_B.ncol = 1;
    solver->m_B.Stype = SLU_DN;
    solver->m_B.Dtype = SLU_D;
    solver->m_B.Mtype = SLU_GE;
    solver->m_B.Store = &solver->m_Bstore;

    solver->m_minimumAllowedPrecision = 1e-6;
    solver->m_absoluteStoppingCriterion = 1e-7;
    solver->m_relativeStoppingCriterion = 1e-12;
    solver->m_maxSearchAlpha = 0.99;

    jclass clazz = (*env)->GetObjectClass(env, mnaObj);
    solver->m_iterHookMethod = (*env)->GetMethodID(env, clazz, "runIterHooks", "(ILjava/nio/ByteBuffer;)I");
    PG_ASSERT_(solver->m_iterHookMethod != 0, "runIterHooks method not found!");
    solver->m_residualAddMethod = (*env)->GetMethodID(env, clazz, "runAddResidual", "(Ljava/nio/ByteBuffer;)V");
    PG_ASSERT_(solver->m_residualAddMethod != 0, "runAddResidual method not found!");
    solver->m_reportProblemsMethod = (*env)->GetMethodID(env, clazz, "reportConvergenceProblems", "(DILjava/nio/ByteBuffer;)V");
    PG_ASSERT_(solver->m_reportProblemsMethod != 0, "reportConvergenceProblems method not found!");

    PG_TRACE("[Solver::Solver] returning");
}

static void solver_free_bufs(solver_t *solver) {
    free(solver->m_b);
    free(solver->m_rhs);
    free(solver->m_state);
    free(solver->m_residual);
    free(solver->m_stateDelta);
    free(solver->m_checkpoint);
    solver->m_b = 0;
    solver->m_rhs = 0;
    solver->m_state = 0;
    solver->m_residual = 0;
    solver->m_stateDelta = 0;
    solver->m_checkpoint = 0;

    PG_TRACE("[Solver::free_bufs] Deleting old jBuffers");
    if(solver->m_stateBuffer != 0) {
        (*solver->m_env)->DeleteGlobalRef(solver->m_env, solver->m_stateBuffer);
        solver->m_stateBuffer = 0;
    }
    if(solver->m_bBuffer != 0) {
        (*solver->m_env)->DeleteGlobalRef(solver->m_env, solver->m_bBuffer);
        solver->m_bBuffer = 0;
    }
}

void solver_destroy(solver_t *solver) {
    PG_TRACE("[Solver::~Solver] entering");
    sparsematrix_destroy(&solver->m_A);
    pivot_clear(&solver->tracking);
    solver_free_bufs(solver);
    PG_TRACE("[Solver::~Solver] returning");
}

static void solver_allocation_failed(solver_t *solver) {
    solver->m_converged = FALSE;
    solver->m_aux->status = 0;
    solver->m_A.m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
    if(!(*solver->m_env)->ExceptionCheck(solver->m_env)) {
        jclass type = (*solver->m_env)->FindClass(solver->m_env, "java/lang/OutOfMemoryError");
        if(type) (*solver->m_env)->ThrowNew(solver->m_env, type, "Cannot allocate PG native matrix/state buffers");
    }
}

void solver_resize(solver_t *solver, int size) {
    ++solver->m_matrixRevision;
    if(size < 0 || size == INT_MAX || (size_t)size > SIZE_MAX / (2 * sizeof(double))) {
        jclass type = (*solver->m_env)->FindClass(solver->m_env, "java/lang/IllegalArgumentException");
        if(type) (*solver->m_env)->ThrowNew(solver->m_env, type, "Invalid PG native matrix size");
        return;
    }
    if(solver->m_size == size && !solver->m_A.m_factorInfo) return;
    double *bufs[6] = {0};
    jobject refs[2] = {0};
    for(int i = 0; size && i < 6; ++i) {
        // Once a trial is accepted its delta is dead. Reserve one extra
        // vector beside that scratch space for the two callback inputs.
        bufs[i] = malloc((size_t)size * sizeof(double) * (i == 4 ? 2 : 1));
        if(!bufs[i]) goto failed;
    }
    if(size) {
        memset(bufs[1], 0, (size_t)size * sizeof(double));
        memset(bufs[2], 0, (size_t)size * sizeof(double));
        for(int i = 0; i < 2; ++i) {
            jobject local = (*solver->m_env)->NewDirectByteBuffer(solver->m_env, bufs[i ? 0 : 2], (jlong)size * sizeof(double));
            if(!local) goto failed;
            refs[i] = (*solver->m_env)->NewGlobalRef(solver->m_env, local);
            (*solver->m_env)->DeleteLocalRef(solver->m_env, local);
            if(!refs[i]) goto failed;
        }
    }
    sparsematrix_resize(&solver->m_A, size);
    if(solver->m_A.m_factorInfo) goto failed;
    /* A failed resize retains the previous matrix and all its borrowed inputs. */
    pivot_clear(&solver->tracking);
    solver_free_bufs(solver);
    solver->m_size = size;
    solver->m_b = bufs[0]; solver->m_rhs = bufs[1]; solver->m_state = bufs[2];
    solver->m_residual = bufs[3]; solver->m_stateDelta = bufs[4]; solver->m_checkpoint = bufs[5];
    solver->m_stateBuffer = refs[0]; solver->m_bBuffer = refs[1];
    solver->m_Bstore.lda = solver->m_B.nrow = size;
    solver->m_Bstore.nzval = solver->m_b;
    return;
failed:
    for(int i = 0; i < 2; ++i) if(refs[i]) (*solver->m_env)->DeleteGlobalRef(solver->m_env, refs[i]);
    for(int i = 0; i < 6; ++i) free(bufs[i]);
    solver_allocation_failed(solver);
}

void solver_zero_state(solver_t *solver) {
    if(solver->m_state == 0)
        return;
    memset(solver->m_state, 0, sizeof(double) * solver->m_size);
}

void solver_zero_rhs(solver_t *solver) {
    if(solver->m_rhs == 0)
        return;
    memset(solver->m_rhs, 0, sizeof(double) * solver->m_size);
}

void solver_zero_jacobian(solver_t *solver) {
    ++solver->m_matrixRevision;
    if(solver->m_size == 0)
        return;
    PG_TRACE("[Solver::zeroJacobian] zeroing");
    sparsematrix_zero(&solver->m_A);
}

static void solver_swap_buffers(solver_t *solver) {
    double *buf = solver->m_state;
    solver->m_state = solver->m_b;
    solver->m_b = buf;

    solver->m_Bstore.nzval = solver->m_b;

    jobject jbuf = solver->m_stateBuffer;
    solver->m_stateBuffer = solver->m_bBuffer;
    solver->m_bBuffer = jbuf;
}

static void solver_process_jacobian_buffer_body(solver_t *solver, int cmdCount) {
    if(solver->m_size == 0)
        return;
    PG_TRACE("[Solver::processJacobianBuffer] entering");
    PG_ASSERT_(cmdCount <= solver->m_maxCmdCount, "Command buffer overrun");
    for(int i = 0; i < cmdCount; ++i) {
        jacobianop_t *op = solver->m_jacobianOpBuffer + i;
        PG_ASSERT(op->row >= 0 && op->column >= 0 && op->row < solver->m_size && op->column < solver->m_size, "Out of bounds Jacobian write (%d, %d)", op->row, op->column);
        PG_TRACE("[Solver::processJacobianBuffer] adding %lf to J(%d, %d)", op->change, op->row, op->column);
        sparsematrix_add(&solver->m_A, op->row, op->column, op->change);
        if(solver->m_A.m_factorInfo == SPARSE_MATRIX_ALLOCATION_FAILED) {
            solver_allocation_failed(solver);
            return;
        }
    }
    PG_TRACE("[Solver::processJacobianBuffer] returning");
}

void solver_process_jacobian_buffer(solver_t *solver,int cmdCount) {
    ++solver->m_matrixRevision;
    uint64_t *p=solver->m_A.m_profile;
    int stage=solver->m_profile_callback?WWPG_CALLBACK_JACOBIAN:solver->m_profile_in_solve?WWPG_JACOBIAN:WWPG_OUTSIDE_JACOBIAN;
    uint64_t start=p?wwpg_profile_clock():0;
    solver_process_jacobian_buffer_body(solver,cmdCount);
    wwpg_profile_record(p,stage,start);
}

void solver_process_rhs_buffer(solver_t *solver) {
    if(solver->m_size == 0)
        return;
    PG_TRACE("[Solver::processRHSBuffer] entering");
    for(int i = 0; i < solver->m_maxCmdCount; ++i) {
        rhsop_t *op = solver->m_rhsOpBuffer + i;
        if(op->row == -1)
            break;
        PG_ASSERT(op->row >= 0 && op->row < solver->m_size, "Out of bounds RHS write (%d)", op->row);
        PG_TRACE("[Solver::processRHSBuffer] adding %lf to RHS(%d)", op->change, op->row);
        solver->m_rhs[op->row] += op->change;
    }
    PG_TRACE("[Solver::processRHSBuffer] returning");
}

static int solver_convergence_problems(solver_t *solver, jobject mnaObj, double norm, int i) {
    /* A callback can retain the direct diagnostic view for this solver's lifetime. */
    JNIEnv *env = solver->m_env;
    jobject buf = (*env)->NewDirectByteBuffer(env, solver->m_residual, (jlong)solver->m_size * sizeof(double));
    if (!buf || (*env)->ExceptionCheck(env)) return -1005;
    solver->m_residualExposed = 1;
    (*env)->CallVoidMethod(env, mnaObj, solver->m_reportProblemsMethod, norm, i, buf);
    (*env)->DeleteLocalRef(env, buf);
    return (*env)->ExceptionCheck(env) ? -1005 : 0;
}

// Inspect every row: BLAS idamax can select a finite row while other rows are NaN.
static int wwpg_scalar_finite(const double *values, int size) {
    for(int row = 0; row < size; ++row) if(!isfinite(values[row])) return FALSE;
    return TRUE;
}

static double wwpg_scalar_norm(solver_t *solver) {
    double norm = 0;
    for(int row = 0; row < solver->m_size; ++row) {
        double value = fabs(solver->m_residual[row]);
        if(!isfinite(value)) return NAN;
        if(value > norm) norm = value;
    }
    return norm;
}

#include "reduction.h"
#define SCAN_SOLVER
#include "four_scan.h"
#define solver_finite all_finite
#define solver_residual_norm full_norm
int slot_range_valid(const sparsematrix_t *m);
#include "trial_witness.h"


static __attribute__((noinline,noclone)) double wwpg_complete_residual(solver_t *solver) {
    char trans = 'N';
    WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_COPY, memcpy(solver->m_residual, solver->m_b, solver->m_size * sizeof(double)));
    WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_RESIDUAL_MULTIPLY, sp_dgemv(&trans, 1.0, sparsematrix_supermatrix(&solver->m_A), solver->m_state, 1, -1.0, solver->m_residual, 1));
    return WWPG_PROFILE_VALUE(solver->m_A.m_profile, WWPG_RESIDUAL_NORM, double, solver_residual_norm(solver));
}


#include "trial_single.h"
#include "relay.h"
static jobject solver_failed(solver_t *solver, int info) {
    solver->m_converged = FALSE;
    solver->m_aux->status = 0;
    // A Java hook can already hold either direct buffer. Restore both on failure.
    memcpy(solver->m_state, solver->m_checkpoint, solver->m_size * sizeof(double));
    memcpy(solver->m_b, solver->m_checkpoint, solver->m_size * sizeof(double));
    if(!(*solver->m_env)->ExceptionCheck(solver->m_env)) {
        char message[320];
        snprintf(message, sizeof(message),
            "PG native solve rejected: info=%d, rows=%d, nnz=%d (row permutation=-1001, column permutation=-1002, missing LU=-1003, nonfinite state/residual=-1004, callback=-1005, settings=-1007, late protocol=-1008, late residual=-1009)",
            info, solver->m_size, solver->m_A.m_elementCount);
        jclass type = (*solver->m_env)->FindClass(solver->m_env, "java/lang/IllegalStateException");
        if(type) (*solver->m_env)->ThrowNew(solver->m_env, type, message);
    }
    return NULL;
}

#include "slots.h"
int wide_scope(const sparsematrix_t *m){
    return scope && !scope->in_update && &scope->s->m_A==m &&
        scope->s->m_size==m->m_size && (_mm_getcsr()&0xffc0u)==0x1f80u;
}

/* The reduced factor belongs to this large matrix. This is independent
   of the small stamp map. Never widen that map or reuse across calls. */
static int wide_trial(const solver_t *s) {
    const sparsematrix_t *m=&s->m_A;
    return m->m_size>P3_ROWS && m->m_klu && m->m_klu->wide && m->m_klu->plan &&
        !m->m_flags && !m->m_factorInfo && wide_scope(m);
}

/* For a wide trial also require the unchanged x87 environment. Returning
   zero excludes unsupported modes. Small trials retain the MXCSR check. */
static uint64_t trial_environment(int wide) {
    unsigned mx=_mm_getcsr();
    if((mx&0x1f80u)!=0x1f80u)return 0;
    if(!wide)return mx;
    unsigned short cw,sw;
    __asm__ volatile("fnstcw %0":"=m"(cw)::"memory");
    __asm__ volatile("fnstsw %0":"=m"(sw)::"memory");
    if((mx&0xffc0u)!=0x1f80u || (cw&0x0c3fu)!=0x003fu)return 0;
    return mx | ((uint64_t)cw<<32) | ((uint64_t)sw<<48);
}

static int trial_candidate(solver_t *s,double alpha,int recovery) {
    if(s->m_size>P3_ROWS)return !recovery && alpha==0 && wide_trial(s);
    return step_access(&s->m_A) &&
        (alpha + (1 - alpha) * 0.5 < s->m_maxSearchAlpha ||
         (alpha==0.984375 && p3_regular(s->m_size)));
}

// Initial and trial evaluations must observe the same failure boundaries.
static int evaluate_model(solver_t *solver, jobject mnaObj, int i) {
    int count = WWPG_PROFILE_CALLBACK_VALUE(solver, jint, invoke_model(solver,mnaObj,i));
    if ((*solver->m_env)->ExceptionCheck(solver->m_env)) return -1005;
    if (count < 0 || count > solver->m_maxCmdCount) return -1005;
    if (count) solver_process_jacobian_buffer(solver, count);
    if ((*solver->m_env)->ExceptionCheck(solver->m_env)) return -1006;
    return solver->m_A.m_factorInfo;
}

static inline int add_trial_residual(solver_t *solver, jobject mnaObj) {
    WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_COPY, memcpy(solver->m_b, solver->m_rhs, solver->m_size * sizeof(double)));
    PG_ASSERT_(solver->m_bBuffer, "jBuffer 'b' not initialized!");
    WWPG_PROFILE_CALLBACK_VOID(solver, (*solver->m_env)->CallVoidMethod(solver->m_env, mnaObj, solver->m_residualAddMethod, solver->m_bBuffer));
    return (*solver->m_env)->ExceptionCheck(solver->m_env) ? -1005 : 0;
}

/* The proposed state must pass PG's ordinary all-row A*x-b test, even
   when a smaller step could be accepted by the line search. Also check
   the complete low part when winding precision is in use. */
static double late_full_norm(solver_t *s) {
    double norm = wwpg_complete_residual(s);
    const sparsematrix_t *m = &s->m_A;
    if (!isfinite(norm) || !m->m_windingPrecision) return norm;
    const double *low = live_low(m);
    if (!low) return NAN;
    for (int col = 0; col < m->m_size; ++col)
        for (int j = m->m_columns[col]; j < m->m_columns[col+1]; ++j)
            s->m_residual[m->m_rowIndices[j]] += low[j] * s->m_state[col];
    double full = wwpg_scalar_norm(s);
    return !isfinite(full) || full > norm ? full : norm;
}

/* Called once at most, after the ordinary solve and before any damping.
   Always evaluate the model exactly once. Only an authorized replacement
   consumes its residual here. A decline takes the original search path. */
static __attribute__((noinline,noclone)) int evaluate_late_model(
        solver_t *s, jobject owner, int i, int *limit, double *prior, int *fitted) {
    int budget = *limit - i - 2;
    double absolute = s->m_absoluteStoppingCriterion;
    double minimum = s->m_minimumAllowedPrecision;
    if (!scope || scope->s != s || budget <= 0 || s->m_size < 1 || s->m_size > 128 ||
        !isfinite(absolute) || absolute < 1e-8 || !isfinite(minimum) || minimum < 1e-8 ||
        !isfinite(*prior) || *prior < absolute)
        return evaluate_model(s, owner, i);

    late_trial t = { .owner = owner, .revision = s->m_matrixRevision,
                     .rows = s->m_size, .budget = budget < 67 ? budget : 67 };
    size_t bytes = (size_t)t.rows * sizeof(double);
    memcpy(t.ordinary, s->m_state, bytes);
    scope->late = &t;
    int error = evaluate_model(s, owner, i);
    scope->late = NULL;
    if (error || !t.issued) return error;
    if (t.debited != 1 || s->m_size != t.rows || s->m_A.m_size != t.rows ||
        s->m_absoluteStoppingCriterion != absolute || s->m_minimumAllowedPrecision != minimum)
        return -1008;
    *limit -= t.spent;
    if (!t.offered) return memcmp(t.ordinary, s->m_state, bytes) ? -1008 : 0;

    /* No re-use of the ordinary step delta, cached residual or relay hints.
       The residual callback may write b, but cannot change the stamped point. */
    if (!solver_finite(s->m_state, t.rows)) return -1004;
    uint64_t revision = s->m_matrixRevision;
    memcpy(t.ordinary, s->m_state, bytes);
    error = add_trial_residual(s, owner);
    if (error) return error;
    if (s->m_A.m_factorInfo) return s->m_A.m_factorInfo;
    if (s->m_size != t.rows || s->m_A.m_size != t.rows || s->m_matrixRevision != revision ||
        s->m_absoluteStoppingCriterion != absolute || s->m_minimumAllowedPrecision != minimum ||
        memcmp(t.ordinary, s->m_state, bytes)) return -1008;
    if (!solver_finite(s->m_b, t.rows)) return -1004;
    double norm = late_full_norm(s);
    if (!isfinite(norm) || !(norm < absolute && norm <= minimum && norm <= 5e-8 && norm < *prior))
        return -1009;
    *prior = norm;
    *fitted = 1;
    return 0;
}


/* Temporary continuation for a stalled nonlinear solve. Form the next trial
   using (J + W + gI)y = b + W x + g x_entry on positive diagonals.
   W tracks local error and g decays toward zero. x_entry is read only.
   No history or device values are advanced by this linear solve.
   Remove both terms before evaluating any device or checking convergence. */
static int switch_direction(solver_t *s, double g, double floor, int limited) {
    sparsematrix_t *m=&s->m_A;
    const int n=m->m_size;
    // Accepted-trial cache is dead before computing the next direction.
    double *save=s->m_stateDelta+n;
    for(int j=0;j<n;j++){
        save[j]=0;
        for(int p=m->m_columns[j];p<m->m_columns[j+1];p++){
            if(m->m_rowIndices[p]!=j)continue;
            double d=m->m_elements[p];
            if(d>0){
                // Limit the local pressure to correct a large residual in one jump.
                const double error=fabs(s->m_residual[j]);
                const double weight=fmin(0.1, floor>0. ? fmax(floor,error) : 2.*error);
                const double shifted=d+weight+g;
                double rhs=s->m_b[j]+(shifted-d)*s->m_state[j];
                rhs+=g*(s->m_checkpoint[j]-s->m_state[j]);
                if(shifted>d && isfinite(shifted) && isfinite(rhs)){
                    save[j]=d;
                    m->m_elements[p]=shifted;
                    s->m_b[j]=rhs;
                }
            }
            break;
        }
    }
    m->m_flags|=SPARSE_MATRIX_REFACTORIZE;
    step_mask *partial=step_access(m);
    if(partial) {
        partial->state=0;partial->checked=0;partial->plan=NULL;
        scope->bounded.remaining=0;
        scope->five=0;
    }
    int info=sparsematrix_solve(m,&s->m_B);
    if(partial)scope->five=1;
    // Numeric factorization cannot change the source CSC pattern. Restore
    // the exact original bits, including when the native solve failed.
    for(int j=0;j<n;j++)if(save[j]>0){
        for(int p=m->m_columns[j];p<m->m_columns[j+1];p++)
            if(m->m_rowIndices[p]==j){m->m_elements[p]=save[j];break;}
        // On a restarted runaway search, bound only the trial on the
        // rows just regularized. Match the unit step implicit in W=|r|.
        // Leave the original equations and the final Newton step alone.
        if(limited && !info){
            const double x=s->m_state[j], delta=s->m_b[j]-x;
            if(!isfinite(delta))info=-1004;
            else if(fabs(delta)>1.)s->m_b[j]=x+copysign(1.,delta);
        }
    }
    m->m_flags|=SPARSE_MATRIX_REFACTORIZE;
    if(m->m_klu)m->m_klu->result_valid=0;
    return info;
}


/* Identify a return held at zero by a single ideal source.
   Require both the source's equation and its current column to contain
   just the reciprocal unit stamp. No persistent row or topology cache. */
static int stalled_return(const solver_t *s, double norm) {
    const sparsematrix_t *m = &s->m_A;
    const int *cc = m->m_columns, *rr = m->m_rowIndices;
    int n = s->m_size, r = 0;
    while (r < n && fabs(s->m_residual[r]) != norm) ++r;
    if (r == n || s->m_state[r] != 0) return -1;
    for (int k = cc[r]; k < cc[r+1]; ++k) {
        int j = rr[k];
        if (j == r || fabs(m->m_elements[k]) != 1 || s->m_b[j] != 0 ||
            cc[j+1] - cc[j] != 1 || rr[cc[j]] != r ||
            m->m_elements[cc[j]] != m->m_elements[k]) continue;
        for (int a = 0; a < cc[n]; ++a)
            if (rr[a] == j && a != k) return -1;
        return r;
    }
    return -1;
}

/* A trial can raise the sum at a common return even when the individual
   equations are small. This bound only selects a search direction. */
static int bounded_return_step(const solver_t *s, int r, double old, double trial, double bound) {
    const sparsematrix_t *m = &s->m_A;
    if (!wide_scope(m) || s->m_residualExposed || m->m_windingPrecision ||
        (m->m_flags & SPARSE_MATRIX_STRUCTURE_MODIFIED) || s->m_state[r] != 0 ||
        fabs(s->m_residual[r]) != trial || trial >= old * 128 ||
        trial / (m->m_columns[r+1] - m->m_columns[r]) >= old / 4) return 0;
    for (int j = 0; j < s->m_size; ++j)
        if (j != r && fabs(s->m_residual[j]) >= bound) return 0;
    return 1;
}

static jobject solver_single_tick_body(solver_t *solver, int maxIters, jobject mnaObj, int cmdCount) {
    solver->m_aux->status = 0;
    if (solver->m_size == 0) {
        solver->m_converged = FALSE;
        return NULL;
    }
    PG_TRACE("[Solver::singleTick] entering");
    WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_COPY, memcpy(solver->m_checkpoint, solver->m_state, solver->m_size * sizeof(double)));
    solver_process_jacobian_buffer(solver, cmdCount);
    if((*solver->m_env)->ExceptionCheck(solver->m_env)) return solver_failed(solver, -1006);
    WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_RHS, solver_process_rhs_buffer(solver));
    if(!WWPG_PROFILE_VALUE(solver->m_A.m_profile, WWPG_FINITE, int, solver_finite(solver->m_state, solver->m_size)) || !WWPG_PROFILE_VALUE(solver->m_A.m_profile, WWPG_FINITE, int, solver_finite(solver->m_rhs, solver->m_size))) return solver_failed(solver, -1004);
    PG_TRACE("[Solver::singleTick] RHS buffer processed");
    if (solver->m_A.m_factorInfo) return solver_failed(solver, solver->m_A.m_factorInfo);
    // Initialization may ask for the state view without permitting a solve.
    if (maxIters == 0) {
        solver->m_converged = FALSE;
        return solver->m_stateBuffer;
    }
    // PG permits zero thresholds and an undamped solve. Nonfinite or
    // negative tolerances must not turn a failed comparison into success.
    if (maxIters < 0 ||
        !isfinite(solver->m_absoluteStoppingCriterion) || solver->m_absoluteStoppingCriterion < 0 ||
        !isfinite(solver->m_relativeStoppingCriterion) || solver->m_relativeStoppingCriterion < 0 ||
        !isfinite(solver->m_minimumAllowedPrecision) || solver->m_minimumAllowedPrecision < 0 ||
        !(solver->m_maxSearchAlpha >= 0 && solver->m_maxSearchAlpha <= 1))
        return solver_failed(solver, -1007);

    int i;
    double norm = 0;
    double acceptedNorm = -1;
    double entryNorm = 0;
    int shortStart = 0, fullStart = 0, weakOpening = 0, substantial = 0;
    int distributed=0, indirect=0, deferred=0, improvedAt=0;
    double milestone=0.;
    double reference=0.;
    int stalls = 0, advances = 0, refined = 0, earlyFinish = 0;
    int recent[2]={-1,-1};
    int shortened=0;
    int uphill=0, stalled=0, proposed=0, used=0, polishing=0;
    double anchor=0.1;
    int runaway=0, restarted=0, rebound=0, limited=0;
    uint64_t revision = 0;
    uint64_t fp = 0;
    for(i = 0; i < maxIters; ++i) {
        if(i == 0) {
            // Run inner hooks
            PG_ASSERT_(solver->m_stateBuffer, "jBuffer 'state' not initialized!");
            int error = evaluate_model(solver, mnaObj, i);
            if (error) return solver_failed(solver, error);
        }

        // A zero residual must not turn a latched factorization failure into acceptance.
        if(solver->m_A.m_factorInfo) return solver_failed(solver, solver->m_A.m_factorInfo);

        // Compute residual vector
        WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_COPY, memcpy(solver->m_b, solver->m_rhs, solver->m_size * sizeof(double)));
        PG_ASSERT_(solver->m_bBuffer, "jBuffer 'b' not initialized!");
        WWPG_PROFILE_CALLBACK_VOID(solver, (*solver->m_env)->CallVoidMethod(solver->m_env, mnaObj, solver->m_residualAddMethod, solver->m_bBuffer));
        if((*solver->m_env)->ExceptionCheck(solver->m_env)) return solver_failed(solver, -1005);
        int inc = 1;
        // Always call PG above. Both direct buffers can change. Only the
        // immediately preceding accepted trial owns a reusable residual.
        size_t bytes = (size_t)solver->m_size * sizeof(double);
        int same = acceptedNorm >= 0 && revision == solver->m_matrixRevision &&
            !solver->m_residualExposed &&
            (solver->m_size<=P3_ROWS || wide_trial(solver)) &&
            fp == trial_environment(solver->m_size>P3_ROWS) &&
            !memcmp(solver->m_stateDelta, solver->m_state, bytes) &&
            !memcmp(solver->m_stateDelta + solver->m_size, solver->m_b, bytes);
        double nextNorm = same ? acceptedNorm : checked_trial(solver);
        acceptedNorm = -1;
        if(!isfinite(nextNorm)) return solver_failed(solver, -1004);
        double dNorm = fabs(nextNorm - norm);
        norm = nextNorm;
        if (!proposed && norm < solver->m_absoluteStoppingCriterion) {
            if (i + 2 >= maxIters) break;
            if (earlyFinish) {
                // A small current mismatch can still move a high-impedance pin.
                // Spend at most two remaining steps on the original equations.
                if (refined >= 2 || norm < solver->m_absoluteStoppingCriterion / 1000) break;
            } else if ((!advances && !indirect && !deferred && !runaway) ||
                       refined || norm < solver->m_absoluteStoppingCriterion / 10) break;
            ++refined;
        } else if (!proposed && !used && !advances && !indirect && !deferred && dNorm < solver->m_relativeStoppingCriterion) break;

        // Solve A * x = b
        sparsematrix_t *matrix=&solver->m_A;
        // Current substep only. No layout, reduction status or row count
        // selects a direction. The same model and full residual grade every trial.
        const int ordinary=wide_scope(matrix) && !solver->m_residualExposed &&
            !matrix->m_windingPrecision && !(matrix->m_flags&SPARSE_MATRIX_STRUCTURE_MODIFIED) &&
            solver->m_absoluteStoppingCriterion>0 && solver->m_maxSearchAlpha>0;
        if(!i) {
            reference=entryNorm=norm;
            if(maxIters>=160 && norm>solver->m_minimumAllowedPrecision && ordinary){
                // Existing non-monotone line search for mixed starting errors.
                int active=0, strong=0;
                double cutoff=fmax(norm/256.,solver->m_minimumAllowedPrecision);
                for(int j=0;j<solver->m_size;j++){
                    double error=fabs(solver->m_residual[j]);
                    active+=error>cutoff;
                    strong+=error>=norm/4.;
                }
                distributed=strong>=4 && strong<active-strong;
            }
        }
        const int halfway=maxIters/2;
        if(!i || norm<=milestone*.5){milestone=norm;improvedAt=i;}
        if(shortStart && norm<=entryNorm/16.)shortStart=0;
        // A full factor-of-two reduction resets the plateau clock. A small
        // improvement near an old minimum is not evidence of divergence.
        const int stalledWindow=i-improvedAt>=16 && norm>2.*milestone;
        const int lostStart=shortStart && norm>=entryNorm;
        const int repeated=uphill>i/3 || (i>=32 && uphill>=8);
        const int diverging=solver->m_converged && !used && !advances && !shortStart &&
            i>=16 && repeated && milestone>entryNorm/16. && norm/256.>entryNorm;
        // Changing directions after multiple orders of progress can
        // destroy a settling solution. Keep earned progress for this substep only.
        if (norm<entryNorm/256.) substantial=1;
        // Repeated severe cuts with setbacks can leave too little of the
        // budget to settle. Do not restart a previously productive search.
        const int slow=shortened>=(i+1)/2 && norm<entryNorm && !advances;
        const int recover=i>=32 && !substantial && (lostStart || stalledWindow || slow);
        const int struggling=weakOpening || distributed || i>=maxIters*2LL/3;
        // Once close, finish with ordinary unmodified Newton steps only.
        if(used && norm<=solver->m_minimumAllowedPrecision)polishing=1;
        // Leave the final fifth of a long recovery to ordinary Newton.
        // Preserve the existing runaway and unconfirmed-entry paths.
        if(used && !polishing && !runaway && solver->m_converged &&
           maxIters>=160 && i>=maxIters-maxIters/5) {
            earlyFinish=1;
            polishing=1;
        }
        const int eligible=ordinary && matrix->m_klu && maxIters>=160 &&
            i<maxIters-2 && norm>solver->m_minimumAllowedPrecision;
        proposed=eligible && !polishing &&
            (used || (struggling && stalled && (diverging || (recover && uphill>=8))));
        // Never pull a cold search back to a poor, unconfirmed starting point.
        if(proposed && !used && !solver->m_converged && milestone<entryNorm/256.){
            proposed=0;
            deferred=1;
        }
        int ref=-1;
        if(eligible && stalls>=2 && (advances<2 || stalls>=4) && !used && !proposed &&
           (i<halfway || stalls>=16) && norm<entryNorm/16.)
            ref=stalled_return(solver,norm);
        // A shared return can dominate late, too. Only extend the search
        // after a full 16-iteration stall window with other rows still in error.
        double rest=0.;
        if(ref>=0 && stalls>=4)for(int j=0;j<solver->m_size;j++)
            if(j!=ref)rest=fmax(rest,fabs(solver->m_residual[j]));
        if(i>=halfway && !(rest>0.))ref=-1;
        double limit=norm;
        if(eligible && distributed && i>0 && i<halfway && !used &&
           !proposed && ref<0 && !advances)
            limit=fmin(reference,fmin(entryNorm*4.,norm*16.));
        reference=reference*.875+.125*norm;
        const int restart=proposed && !used && !advances && solver->m_converged &&
            (diverging || recover) && entryNorm>solver->m_minimumAllowedPrecision &&
            norm>entryNorm;
        if (proposed && restart) {
            restarted=1;
            limited=1;
            // Same circuit and time. Evaluate the current model and all rows
            // again at entry instead of carrying forward the overshoot.
            memcpy(solver->m_state,solver->m_checkpoint,bytes);
            int error=evaluate_model(solver,mnaObj,i);
            if(!error)error=add_trial_residual(solver,mnaObj);
            if(error)return solver_failed(solver,error);
            if(matrix->m_factorInfo)return solver_failed(solver,matrix->m_factorInfo);
            if(!wide_scope(matrix) || matrix->m_windingPrecision ||
               (matrix->m_flags & SPARSE_MATRIX_STRUCTURE_MODIFIED) ||
               !matrix->m_klu || solver->m_residualExposed ||
               memcmp(solver->m_state,solver->m_checkpoint,bytes))
                return solver_failed(solver,-1005);
            norm=checked_trial(solver);
            if(!isfinite(norm))return solver_failed(solver,-1004);
        }
        if (proposed && (diverging || restart)) runaway=1;
        // During runaway recovery let the worst rows move farther, while
        // giving quiet neighbours a small restoring weight to the current
        // iterate. This vanishes with the error and never enters a check.
        const double floor=runaway ? fmin(1e-5,0.1*norm) : 0.;
        used|=proposed;
        int info = WWPG_PROFILE_VALUE(solver->m_A.m_profile, WWPG_SPARSE_SOLVE, int,
            (proposed ? switch_direction(solver,anchor,floor,limited) : sparsematrix_solve(matrix, &solver->m_B)));
        // Fade the entry pull faster after a restart. The original
        // equations and stopping criteria always grade the result.
        if(proposed)anchor*=restarted ? 0.5 : 0.75;
        if(info) return solver_failed(solver, info);
        if(!WWPG_PROFILE_VALUE(solver->m_A.m_profile, WWPG_FINITE, int, solver_finite(solver->m_b, solver->m_size))) return solver_failed(solver, -1004);
        // B is now the state vector
        solver_swap_buffers(solver);
        // x = new state, b = old state
        {
            double alpha = -1.0;
            WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_COPY, memcpy(solver->m_stateDelta, solver->m_state, solver->m_size * sizeof(double)));
            WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_DELTA, daxpy_(&solver->m_size, &alpha, solver->m_b, &inc, solver->m_stateDelta, &inc));
            // Early recovery can reach a small residual, then overshoot
            // again. Use the same progress and stall gates as the ordinary
            // search. Limit only large rebounds, never the final test.
            // Like the initial runaway gate this uses only current
            // solve scalars. An exposed residual still disables reuse.
            // Never retry a cutback if damping already failed at entry.
            const int checking=proposed && runaway && !restarted && fullStart &&
                (rebound || (i<halfway && stalls>=2 && norm<entryNorm/16.));
            if(checking)limit=rebound ? 16.*norm : entryNorm;
            // Perform solution fitting
            int hint = -1;
            double lastFullNorm = norm;
            alpha = 0;
            // A search limit of zero disables damping, never model evaluation.
            for (;;) {
                // Run inner hooks
                PG_ASSERT_(solver->m_stateBuffer, "jBuffer 'state' not initialized!");
                int error;
                if (!proposed && i == 128 && alpha == 0) {
                    int fitted = 0;
                    error = evaluate_late_model(solver, mnaObj, i, &maxIters, &norm, &fitted);
                    if (fitted) {
                        maxIters = i + 1; // Finish via the common pattern and convergence checks.
                        break;
                    }
                } else error = evaluate_model(solver, mnaObj, i);
                if (error) return solver_failed(solver, error);
                // Compute residual vector
                error = add_trial_residual(solver, mnaObj);
                if (error) return solver_failed(solver, error);
                // Never move the voltage without evaluating the corresponding
                // stamps. The final point needs a complete residual, including
                // when the search stops because no smaller step is allowed.
                double deltaAlpha = -(1 - alpha) * 0.5;
                double nextAlpha = alpha - deltaAlpha;
                // Keep the original backtrack limit.
                int last = (used && !checking) || nextAlpha >= solver->m_maxSearchAlpha || nextAlpha <= alpha;
                if (checking || last || !step_access(&solver->m_A) || !relay_reject(solver, &hint, recent, lastFullNorm, norm, alpha)) {
                    double testNorm = checked_trial(solver);
                    if(!isfinite(testNorm)) return solver_failed(solver, -1004);
                    // Arm continued guarding only if an actual cut is
                    // needed to avoid losing the entire initial gain.
                    if(checking && !last && testNorm>=limit)rebound=1;
                    // End this line search only. Neither row scaling nor the
                    // temporary increase is allowed in a convergence decision.
                    if (ref >= 0 && !last && (alpha==0 || rest>0.) && testNorm >= norm &&
                        testNorm < entryNorm && bounded_return_step(solver, ref, norm, testNorm, rest>0. ? rest*(1.-(1.-alpha)*.25) : norm*.25)) {
                        ++advances;
                        last = 1;
                    }
                    if (testNorm < norm || last || testNorm < limit) {
                        if(!last && testNorm>=norm) indirect=1;
                        // A heavily shortened first voltage move is evidence
                        // that the tangent at the saved state predicted poorly.
                        if(!i) {
                            fullStart = alpha == 0.;
                            weakOpening = testNorm>entryNorm*.75;
                            shortStart = alpha >= 1. - 1./16.;
                        }
                        stalled=testNorm>=norm;
                        uphill+=stalled;
                        shortened+=alpha>=1.-1./16.;
                        stalls = stalled ? stalls + 1 : 0;
                        // No next outer pass at the iteration limit. Grade the
                        // returned point, not the one preceding the solve.
                        if (i + 1 == maxIters) norm = testNorm;
                        else if (!solver->m_residualExposed && solver->m_size > 0 &&
                                 bytes == (size_t)solver->m_size * sizeof(double) &&
                                 !used && trial_candidate(solver,alpha,used)) {
                            fp = trial_environment(solver->m_size>P3_ROWS);
                            if(fp) {
                                revision = solver->m_matrixRevision;
                                memcpy(solver->m_stateDelta, solver->m_state, bytes);
                                memcpy(solver->m_stateDelta + solver->m_size, solver->m_b, bytes);
                                acceptedNorm = testNorm;
                            }
                        }
                        break;
                    }
                    hint = -1;
                    lastFullNorm = testNorm;
                }
                alpha = nextAlpha;
                WWPG_PROFILE_VOID(solver->m_A.m_profile, WWPG_DELTA, daxpy_(&solver->m_size, &deltaAlpha, solver->m_stateDelta, &inc, solver->m_state, &inc));
            }
        }

        sparsematrix_same_pattern(&solver->m_A, wwpg_klu_ready(&solver->m_A));
    }
    PG_TRACE("[Solver::singleTick] post loop");

    if(!WWPG_PROFILE_VALUE(solver->m_A.m_profile, WWPG_FINITE, int, solver_finite(solver->m_state, solver->m_size))) return solver_failed(solver, -1004);
    if(norm > solver->m_minimumAllowedPrecision || ((used || advances || indirect || deferred) && (proposed || norm >= solver->m_absoluteStoppingCriterion))) {
        if (solver->m_converged && solver_convergence_problems(solver, mnaObj, norm, i))
            return solver_failed(solver, -1005);
        solver->m_converged = FALSE;
    } else {
        solver->m_converged = TRUE;
    }

    solver->m_aux->status = solver->m_converged ? 1 : 0;
    PG_TRACE("[Solver::singleTick] returning");
    return solver->m_stateBuffer;
}

static jobject solve_scoped(solver_t *solver, int maxIters, jobject mnaObj, int cmdCount) {
    uint64_t *p=solver->m_A.m_profile;
    if(!p) return solver_single_tick_body(solver,maxIters,mnaObj,cmdCount);
    if(solver->m_profile_in_solve) { p[3]++; return solver_single_tick_body(solver,maxIters,mnaObj,cmdCount); }
    solver->m_profile_in_solve=1;
    uint64_t start=wwpg_profile_clock();
    jobject result=solver_single_tick_body(solver,maxIters,mnaObj,cmdCount);
    wwpg_profile_record(p,WWPG_TOTAL,start);solver->m_profile_in_solve=0;
    return result;
}

void solver_set_precision(solver_t *solver, double absolute, double relative, double minimum, double searchAlpha) {
    solver->m_absoluteStoppingCriterion = absolute;
    solver->m_relativeStoppingCriterion = relative;
    solver->m_minimumAllowedPrecision = minimum;
    solver->m_maxSearchAlpha = searchAlpha;
}


extern void tree_enter(void);
extern void tree_exit(void);
jobject solver_single_tick(solver_t *solver, int maxIters, jobject obj, int cmdCount){
    tree_enter();
    stamp_scope local;
    local.mask.tracking=&solver->tracking;
    local.mask.choice=NULL;local.mask.sampled=0;
    local.pattern=NULL;local.in_update=0;local.s=solver;local.late=NULL;
    stamp_scope *parent=scope;scope=&local;
    jobject result=solve_scoped(solver,maxIters,obj,cmdCount);
    /* Wide factors own their complete numeric data and never borrow a slot map. */
    if(!result || !solver->m_converged ||
        (!local.pattern && !(solver->m_A.m_klu && solver->m_A.m_klu->wide))){
        /* On rejection detach any borrower before discarding layout observations. */
        if(solver->m_A.m_klu && solver->m_A.m_klu->plan){
            wwpg_klu_free(&solver->m_A);
            solver->m_A.m_flags|=SPARSE_MATRIX_REFACTORIZE;
        }
        pivot_clear(&solver->tracking);
    }
    scope=parent;
    JNIEnv *env=solver->m_env;
    if(local.pattern)(*env)->DeleteGlobalRef(env,local.pattern);
    tree_exit();
    return result;
}

int p3_finite(const double *x,int n) {
    return solver_finite(x,n);
}
