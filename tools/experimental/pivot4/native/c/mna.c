#include <jni.h>
#include <stdint.h>

#include "solver.h"
#include "exception_handler.h"

#define MANGLE(methodName) Java_org_patryk3211_powergrid_electricity_sim_solver_NativeMNA_##methodName

// The code assumes that these assumptions are valid.
static_assert(sizeof(jlong) == sizeof(uintptr_t), "Invalid uintptr_t size");
static_assert(sizeof(double) == 8, "Invalid double size");
static_assert(sizeof(int) == 4, "Invalid int size");
static_assert(sizeof(jdouble) == sizeof(double), "Size of jdouble and double don't match");
static_assert(sizeof(jint) == sizeof(int), "Size of jint and int don't match");

#define SOLVER(intptr) ((solver_t *) (intptr))

extern int verificationFunc();

JNIEXPORT jint JNICALL MANGLE(verifySupport)(JNIEnv *env, jobject obj) {
    return powergrid_run_safely(verificationFunc);
}

JNIEXPORT jlong JNICALL MANGLE(allocateNativeObject)(JNIEnv *env, jobject mnaObj, jobject rhsOpBuf, jobject jOpBuf, jint maxCmdCount, jobject auxBuf) {
    void *rhs = (*env)->GetDirectBufferAddress(env, rhsOpBuf);
    void *j = (*env)->GetDirectBufferAddress(env, jOpBuf);
    void *aux = (*env)->GetDirectBufferAddress(env, auxBuf);

    solver_t *solver = malloc(sizeof(solver_t));
    if(!solver) {
        jclass type = (*env)->FindClass(env, "java/lang/OutOfMemoryError");
        if(type) (*env)->ThrowNew(env, type, "Cannot allocate PG native solver");
        return 0;
    }
    solver_init(solver, rhs, j, maxCmdCount, aux, env, mnaObj);
    if(solver->m_A.m_factorInfo || (*env)->ExceptionCheck(env)) {
        solver_destroy(solver); free(solver);
        if(!(*env)->ExceptionCheck(env)) {
            jclass type = (*env)->FindClass(env, "java/lang/OutOfMemoryError");
            if(type) (*env)->ThrowNew(env, type, "Cannot allocate PG native matrix statistics");
        }
        return 0;
    }
    return (uintptr_t) solver;
}

JNIEXPORT void JNICALL MANGLE(deallocateNativeObject)(JNIEnv *env, jobject obj, jlong intptr) {
    solver_t *solver = SOLVER(intptr);
    if(!solver) return;
    solver_destroy(solver);
    free(solver);
}

JNIEXPORT void JNICALL MANGLE(setStateSize)(JNIEnv *env, jobject obj, jlong intptr, jint size) {
    solver_resize(SOLVER(intptr), size);
}

JNIEXPORT void JNICALL MANGLE(zeroRHS)(JNIEnv *env, jobject obj, jlong ptr) {
    solver_zero_rhs(SOLVER(ptr));
}

JNIEXPORT void JNICALL MANGLE(zeroState)(JNIEnv *env, jobject obj, jlong ptr) {
    solver_zero_state(SOLVER(ptr));
}

JNIEXPORT void JNICALL MANGLE(zeroJacobian)(JNIEnv *env, jobject obj, jlong ptr) {
    solver_zero_jacobian(SOLVER(ptr));
}

JNIEXPORT void JNICALL MANGLE(finishJacobianWrite)(JNIEnv *env, jobject obj, jlong ptr, jint cmdCount) {
    solver_process_jacobian_buffer(SOLVER(ptr), cmdCount);
}

JNIEXPORT void JNICALL MANGLE(processJacobianBuffer)(JNIEnv *env, jobject obj, jlong ptr, jint cmdCount) {
    solver_process_jacobian_buffer(SOLVER(ptr), cmdCount);
}

JNIEXPORT void JNICALL MANGLE(processRHSBuffer)(JNIEnv *env, jobject obj, jlong ptr) {
    solver_process_rhs_buffer(SOLVER(ptr));
}

JNIEXPORT jobject JNICALL MANGLE(singleTick)(JNIEnv *env, jobject mnaObj, jlong ptr, jint maxIters, jint jCmdCount) {
    return solver_single_tick(SOLVER(ptr), maxIters, mnaObj, jCmdCount);
}

JNIEXPORT void JNICALL MANGLE(setPrecision)(JNIEnv *env, jobject obj, jlong ptr, jdouble absolute, jdouble relative, jdouble minimum, jdouble searchAlpha) {
    solver_set_precision(SOLVER(ptr), absolute, relative, minimum, searchAlpha);
}


/* Private bridge. Invoked only by a full build in its owner's thread after
   zeroJacobian and before a single new coefficient has been flushed. */
JNIEXPORT jboolean JNICALL Java_org_cha0scollective_wwpg_bridge_MatrixBuildScope_enableWindingPrecision
(JNIEnv *env,jclass cls,jobject owner) {
    if(!owner)return JNI_FALSE;
    jclass type=(*env)->GetObjectClass(env,owner);
    if(!type)return JNI_FALSE;
    jfieldID id=(*env)->GetFieldID(env,type,"nativePtr","J");
    if(!id)return JNI_FALSE;
    solver_t *s=SOLVER((*env)->GetLongField(env,owner,id));
    if(!s || s->m_env!=env || s->m_size<1 || s->m_A.m_size!=s->m_size)return JNI_FALSE;
    sparsematrix_t *a=&s->m_A;
    if(a->m_elements || a->m_rowIndices || a->m_elementsSize || a->m_elementCount ||
       a->m_factorInfo || !a->m_columns || !(a->m_flags&SPARSE_MATRIX_STRUCTURE_MODIFIED))return JNI_FALSE;
    a->m_windingPrecision=1;
    return JNI_TRUE;
}
