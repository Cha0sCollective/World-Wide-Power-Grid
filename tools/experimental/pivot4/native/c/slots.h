/* Experiment only. One set of fixed PG stamps, usable solely during the
   synchronous callback of this solver. No slots live past singleTick. */
#include <math.h>
#include "step_mask.h"
#include "five.h"
#include "full_low.h"
#include "range_claim.h"
#define BATCH_LIMIT 1024
#include "tail.h"
/* A synchronous capability for just the first late trial. The native
   singleTick receiver is live until this callback returns. No global refs. */
typedef struct {
    jobject owner;
    uint64_t revision;
    int rows, budget;
    int issued, debited, spent, offered;
    double ordinary[128];
} late_trial;

typedef struct {
    solver_t *s;
    late_trial *late;
    jobject pattern;
    int used;
    struct {uint16_t pos,col;} terms[P3_ENTRIES];
    int length;
    int count;
    int in_update, five;
    uint64_t revision;
    int slots[4*BATCH_LIMIT];
    range_claim bounded;
    step_mask mask;
} stamp_scope;
static _Thread_local stamp_scope *scope;

static late_trial *late_owner(JNIEnv *env, jobject owner) {
    stamp_scope *b = scope;
    if (!b || !b->late || !b->in_update || !owner || b->s->m_env != env) return NULL;
    late_trial *t = b->late;
    solver_t *s = b->s;
    if (s->m_size != t->rows || s->m_A.m_size != t->rows || s->m_A.m_factorInfo ||
        s->m_matrixRevision != t->revision || !(*env)->IsSameObject(env, owner, t->owner))
        return NULL;
    return t;
}

JNIEXPORT jint JNICALL Java_np_LateTrial_checkpoint(JNIEnv *env, jclass type,
                                                    jobject owner, jdoubleArray initial) {
    (void)type;
    late_trial *t = late_owner(env, owner);
    if (!t || t->issued || !initial || (*env)->GetArrayLength(env, initial) != t->rows) return 0;
    (*env)->SetDoubleArrayRegion(env, initial, 0, t->rows, scope->s->m_checkpoint);
    if ((*env)->ExceptionCheck(env)) return 0;
    t->issued = 1;
    return t->budget;
}

JNIEXPORT jboolean JNICALL Java_np_LateTrial_debit(JNIEnv *env, jclass type,
                                                   jobject owner, jint spent, jboolean offered) {
    (void)type;
    late_trial *t = late_owner(env, owner);
    if (!t || !t->issued || t->debited) return JNI_FALSE;
    /* Consume even a malformed debit. The caller must leave the original
       trial untouched until it receives permission to seed the model. */
    t->debited = -1;
    if (spent < 0 || spent > t->budget ||
        memcmp(scope->s->m_state, t->ordinary, (size_t)t->rows * sizeof(double)))
        return JNI_FALSE;
    t->spent = spent;
    t->offered = offered != JNI_FALSE;
    t->debited = 1;
    return JNI_TRUE;
}

/* No eligibility across substeps, changed coordinate sets, arbitrary
   Jacobian writes, reentry, resize or a change of matrix owner. */
step_mask *step_access(const sparsematrix_t *m) {
    stamp_scope *b=scope;
    if(!b||!b->pattern||b->in_update||&b->s->m_A!=m||b->revision!=b->s->m_matrixRevision||
       !b->five||m->m_size<P3_MIN||m->m_size>P3_ROWS||b->s->m_size!=m->m_size||
       b->length!=m->m_elementCount||b->length<1||b->length>P3_ENTRIES||
       (m->m_flags&SPARSE_MATRIX_STRUCTURE_MODIFIED)||m->m_factorInfo)return NULL;
    return &b->mask;
}
/* The private matrix is never handed to Java. The existing owner guard
   checks the solver, revision, supported shape and complete binding before
   consulting this proof. Buffer writes, resize, clear and a changed coordinate
   binding all require a fresh seed. No range is inferred for state or RHS. */
int slot_range_valid(const sparsematrix_t *m) {
    if(!step_access(m) || !p3_regular(m->m_elementCount))return 0;
    range_claim *proof=&scope->bounded;
#ifdef CHECK_PROOF
    int hot=proof->remaining && proof->owner==m->m_elements;
#endif
    int valid=range_can_prove(proof,m->m_elements,m->m_elementCount);
#ifdef CHECK_PROOF
    static _Thread_local unsigned long long passed,seeded,miss;
    if(valid) {
        if(!trial_bounded(m->m_elements,m->m_elementCount) ||
           !solver_finite(m->m_elements,m->m_elementCount)) abort();
        ++passed;seeded+=!hot;
    } else ++miss;
    if(((passed+miss)&8191)==1)
        fprintf(stderr,"range checked %llu seed %llu miss %llu\n",passed,seeded,miss);
#endif
    return valid;
}
static int bind_slots(JNIEnv *env,stamp_scope *b,jintArray coords,int n) {
    b->bounded.remaining=0;
    b->mask.state=0;b->mask.checked=0;
    b->mask.choice=NULL;b->mask.sampled=0;b->mask.plan=NULL;
    sparsematrix_t *m=&b->s->m_A;
    if(!m->m_columns||!m->m_rowIndices||!m->m_elements||m->m_elementCount<1||
       m->m_size!=b->s->m_size||m->m_size>32767||
       (*env)->GetArrayLength(env,coords)!=4*n) return 0;
    if(b->pattern){(*env)->DeleteGlobalRef(env,b->pattern);b->pattern=NULL;}
    (*env)->GetIntArrayRegion(env,coords,0,4*n,b->slots);
    if((*env)->ExceptionCheck(env))return 0;
    for(int i=0;i<4*n;i++){
        int c=b->slots[i];
        if(!c)continue;
        int tag=c<0?~c:c;
        int col=tag>>16,row=(tag&65535)-1;
        if(row<0||row>=m->m_size||col<0||col>=m->m_size)return 0;
        int at=m->m_columns[col],end=m->m_columns[col+1];
        if(at<0||end>m->m_elementCount||at>=end)return 0;
        while(at<end && m->m_rowIndices[at]!=row)++at;
        if(at==end)return 0; /* an insertion needs the original PG writer */
        b->slots[i]=c<0?-(at+1):at+1;
    }
    b->pattern=(*env)->NewGlobalRef(env,coords);
    b->five=five_pattern(b->slots,n);
    b->mask.slots=b->slots;b->mask.span=4*n;
    b->count=n;b->length=m->m_elementCount;
    b->used=0;
    if(m->m_windingPrecision && b->five && b->pattern && b->length<=P3_ENTRIES && m->m_size>=P3_MIN && m->m_size<=P3_ROWS) {
        unsigned char stamp[P3_ENTRIES]={0};
        for(int i=0;i<4*n;++i)stamp[abs(b->slots[i])-1]=1;
        const double *low=m->m_elements+m->m_elementsSize;
        for(int i=0,col=0;i<b->length;++i)if(stamp[i]||low[i]!=0.){
            while(m->m_columns[col+1]<=i)++col;
            b->terms[b->used].pos=i;
            b->terms[b->used++].col=col;
        }
    }
    return b->pattern!=NULL;
}

JNIEXPORT jint JNICALL Java_offline_OrderedStamps_apply(JNIEnv *env,jclass type,jintArray coords,jdoubleArray changes){
    stamp_scope *b=scope;
    if(!b||!b->in_update||!coords||!changes)return -1;
    solver_t *s=b->s;
    sparsematrix_t *m=&s->m_A;
    if(s->m_env!=env||s->m_maxCmdCount!=256||m->m_factorInfo||!m->m_elements)return -1;
    int n=(*env)->GetArrayLength(env,changes);
    if(n<1||n>BATCH_LIMIT)return -1;
    if(!b->pattern||b->revision!=s->m_matrixRevision||m->m_elementCount!=b->length||
       n!=b->count||!(*env)->IsSameObject(env,b->pattern,coords)){
        if(!bind_slots(env,b,coords,n))return -1;
    }
    double delta[BATCH_LIMIT];
    (*env)->GetDoubleArrayRegion(env,changes,0,n,delta);
    if((*env)->ExceptionCheck(env))return -1;
    /* No fallback beyond this point. The validated pattern and matrix
       belong to this stack frame. Accumulate in the original stamp order. */
    double *values=m->m_elements;int edits=0;
    if(m->m_windingPrecision)b->bounded.remaining=0;
    else range_transfer(&b->bounded,values,delta,n,p3_regular(m->m_elementCount));
    if(b->five && (_mm_getcsr()&0xffc0u)==0x1f80u) {
        edits=m->m_windingPrecision ? tail_writes(values,values+m->m_elementsSize,b->slots,delta,n)
                                    : five_writes(values,delta,n,b->slots,1);
    } else for(int i=0;i<n;i++){
        double d=delta[i];
        if(d==0.)continue;
        const int *slots=b->slots+4*i;
        for(int j=0;j<4;j++){
            int q=slots[j];
            if(q==0)break;
            if(m->m_windingPrecision)tail_add(values,values+m->m_elementsSize,q,d);
            else values[abs(q)-1]+=q<0?-d:d;
            ++edits;
        }
    }
    if(edits){
        s->m_matrixRevision+=(edits+255)/256;
        m->m_flags|=SPARSE_MATRIX_REFACTORIZE;
    }
    b->in_update=0;
    b->revision=s->m_matrixRevision;
    return edits;
}
static jint invoke_model(solver_t *s,jobject owner,int i){
    stamp_scope *b=scope;
    if(b)b->in_update=1;
    jint n=(*s->m_env)->CallIntMethod(s->m_env,owner,s->m_iterHookMethod,i,s->m_stateBuffer);
    if(b && b->in_update){
        /* A non-owned callback or a failed bind cannot inherit a previous proof. */
        b->in_update=0;
        if(b->pattern){(*s->m_env)->DeleteGlobalRef(s->m_env,b->pattern);b->pattern=NULL;}
    }
    return n;
}

const double *live_low(const sparsematrix_t *m){
    return m->m_windingPrecision && m->m_elements && m->m_elementCount>0 && m->m_elementCount<=m->m_elementsSize ?
        m->m_elements+m->m_elementsSize:NULL;
}

void step_tail(const sparsematrix_t *m,const double *x,double *r){
    const double *low=live_low(m);
    if(!low)return;
    if(step_access(m)){
        for(int j=0;j<scope->used;++j){
            int i=scope->terms[j].pos;
            r[m->m_rowIndices[i]]-=low[i]*x[scope->terms[j].col];
        }
        return;
    }
    if(full_low_propose(m,low,x,r))return;
    for(int col=0;col<m->m_size;++col)
        for(int i=m->m_columns[col];i<m->m_columns[col+1];++i)
            if(low[i]!=0.)r[m->m_rowIndices[i]]-=low[i]*x[col];
}
