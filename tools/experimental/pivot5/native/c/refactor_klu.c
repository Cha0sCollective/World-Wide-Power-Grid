/* Experimental guarded numeric refactor. Recompute coefficients on every call;
   fresh pivoting remains the fallback. No stale factors or relaxed PG criteria. */
#ifdef _WIN32
#define _WIN32_WINNT 0x0601
#define WIN32_LEAN_AND_MEAN
#define NOMINMAX
#include <windows.h>
#define tree_ms GetTickCount64
#define tree_yield SwitchToThread
#define tree_stamp LARGE_INTEGER
#define tree_now QueryPerformanceCounter
#define tree_hz QueryPerformanceFrequency
#define tree_counter(x) ((x).QuadPart)
#else
#include <pthread.h>
#include <sched.h>
#include <stdint.h>
#include <time.h>
typedef uint64_t tree_stamp;
static inline void tree_now(tree_stamp *stamp){
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC,&ts);
    *stamp=(uint64_t)ts.tv_sec*UINT64_C(1000000000)+ts.tv_nsec;
}
static inline void tree_hz(tree_stamp *freq){*freq=UINT64_C(1000000000);}
static inline uint64_t tree_ms(void){
    tree_stamp stamp;
    tree_now(&stamp);
    return stamp/1000000;
}
#define tree_yield sched_yield
#define tree_counter(x) (x)
#endif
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
/* Local experiment for the single real 32-bit KLU block used by wide Pivot.
   Group only identical predecessor steps. Preserve the order of all products
   in each lane. No coefficient, factor or result persists in the schedule.
   KLU refactor algorithm by T. A. Davis and E. Palamadai, University of
   Florida, SuiteSparse KLU, LGPL-2.1+. */
#define PARTS 8
#define TREE_RECORD 1
#include <limits.h>
/* Compile a partition from the actual validated
 * pivoted U. Keep complete eight-column strips; order within a lane is fixed. */
typedef struct tree_team tree_team;
static void tree_close(tree_team *t);
typedef struct {
    tree_team *t;
    double *scalar,*stripe;
    int begin,end;
    uint64_t private_work;
} tree_lane;
typedef struct {
    int root,mark,col,width,which;
    uint64_t cost,weight;
} tree_node;
struct tree_team {
    wwpg_klu *o;
    const cut_plan *p;
    size_t bytes;
    int split,end,private_tasks,private_roots;
    unsigned epoch;
#ifdef _WIN32
    PTP_WORK jobs;
#else
    int attached,active_jobs;
#endif
    _Atomic int next_lane,next_queue;
    _Atomic int cancelled;
    _Atomic int next;
    _Atomic unsigned *published;
    tree_node *node;
    int *work;
    tree_lane lanes[PARTS];
    uint64_t calls,leases[PARTS],helpers,replays,numeric,wraps;
};
/* One private pool per loaded solver library. Its clients have
 * independent factors, scratch and work objects. Only helpers are shared.
 * The lender never waits for a free CPU. The unfunded path is simple3. */
enum { TREE_REPLAY=1, TREE_NUMERIC=2 };
typedef struct {
#ifdef _WIN32
    PTP_POOL handle;
#else
    pthread_t threads[PARTS-1];
#endif
    unsigned users;
    int slots;
    _Atomic int running, peak;
} worker_pool;
#ifdef _WIN32
static SRWLOCK service_lock=SRWLOCK_INIT;
#endif
static worker_pool service;
static void tree_max(_Atomic int *a,int k){
    int old=atomic_load_explicit(a,memory_order_relaxed);
    while(k>old && !atomic_compare_exchange_weak_explicit(a,&old,k,memory_order_relaxed,memory_order_relaxed)){}
}
static void tree_cancel(tree_team *t,int reason){
    int expected=0;
    atomic_compare_exchange_strong(&t->cancelled,&expected,reason);
}
#ifdef TREE_LAB
static int lab(const char *what){
    const char *s=getenv("P5_GUARD_TEST");
    return s && !strcmp(s,what);
}
static _Atomic int injected;
#else
#define lab(s) 0
#endif
/* The dependency wait is cooperative. On a stalled producer every task
 * stops and the owner drains the work before rebuilding from scratch. */
static int tree_spin(tree_team *t,int col){
    unsigned spins=0;
    uint64_t then=tree_ms();
    while(atomic_load_explicit(&t->published[col],memory_order_acquire)!=t->epoch){
        if(atomic_load_explicit(&t->cancelled,memory_order_acquire))return 0;
        _mm_pause();
        if(++spins==1024){
            if(tree_ms()-then>=64){
                tree_cancel(t,TREE_REPLAY);return 0;
            }
            tree_yield();spins=0;
        }
    }
    return 1;
}
static void report_budget(void);
#ifdef _WIN32
static void CALLBACK tree_callback(PTP_CALLBACK_INSTANCE ignored,PVOID raw,PTP_WORK work);
static int tree_attach(tree_team *t){
    DWORD_PTR mask,system;
    if(!GetProcessAffinityMask(GetCurrentProcess(),&mask,&system))return 0;
    int slots=__builtin_popcountll((unsigned long long)mask)-1;
    if(slots<1||lab("single"))return 0;
    if(slots>PARTS-1)slots=PARTS-1;
    AcquireSRWLockExclusive(&service_lock);
    if(!service.handle){
        if(!lab("pool"))service.handle=CreateThreadpool(NULL);
        if(!service.handle)goto done;
        SetThreadpoolThreadMaximum(service.handle,slots);
        if(lab("minimum")||!SetThreadpoolThreadMinimum(service.handle,slots))goto done;
        service.slots=slots;

        atomic_store(&service.peak,0);
    }
    TP_CALLBACK_ENVIRON env;
    TpInitializeCallbackEnviron(&env);
    TpSetCallbackThreadpool(&env,service.handle);
    if(!lab("work"))t->jobs=CreateThreadpoolWork(tree_callback,t,&env);
    TpDestroyCallbackEnviron(&env);
    if(t->jobs)service.users++;
done:
    if(service.handle&&!service.users){CloseThreadpool(service.handle);service.handle=NULL;}
    ReleaseSRWLockExclusive(&service_lock);
    return t->jobs!=NULL;
}
static void tree_detach(tree_team *t){
    if(!t->jobs)return;
    /* All submissions are drained in the submitting factor call. */
    WaitForThreadpoolWorkCallbacks(t->jobs,TRUE);
    CloseThreadpoolWork(t->jobs);
    AcquireSRWLockExclusive(&service_lock);
    if(!--service.users){
        CloseThreadpool(service.handle);service.handle=NULL;
#ifdef TREE_RECORD
        fprintf(stderr,"Pool %d %d %d\n",service.slots,atomic_load(&service.peak),atomic_load(&service.running));
        report_budget();
#endif
    }
    ReleaseSRWLockExclusive(&service_lock);
}
#else
#include "linux_pool.h"
#endif
/* Account for external solver calls as well as worker callbacks.
 * Never wait for another caller to finish a tick. If a helper has already
 * taken an incoming caller's slot it will release it at the end of this
 * numerical refactor, without any JNI callback or game lock. */
#ifdef _WIN32
static SRWLOCK budget_lock=SRWLOCK_INIT;
static CONDITION_VARIABLE returned=CONDITION_VARIABLE_INIT;
#define budget_acquire() AcquireSRWLockExclusive(&budget_lock)
#define budget_release() ReleaseSRWLockExclusive(&budget_lock)
#define budget_wait() SleepConditionVariableSRW(&returned,&budget_lock,2,0)
#define budget_wake() WakeAllConditionVariable(&returned)
#else
static pthread_mutex_t budget_lock=PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t returned=PTHREAD_COND_INITIALIZER;
#define budget_acquire() pthread_mutex_lock(&budget_lock)
#define budget_release() pthread_mutex_unlock(&budget_lock)
#define budget_wait() pthread_cond_wait(&returned,&budget_lock)
#define budget_wake() pthread_cond_broadcast(&returned)
#endif
static int admitted,waiting,loaned,ceiling,high_water,max_admitted;
static uint64_t waits,wait_ns;
static _Thread_local int local_depth;
void tree_enter(void){
    if(local_depth++)return;
    budget_acquire();
    if(!ceiling){
#ifdef _WIN32
        DWORD_PTR m,z;
        ceiling=GetProcessAffinityMask(GetCurrentProcess(),&m,&z)?__builtin_popcountll((unsigned long long)m):1;
#else
        ceiling=linux_cpu_limit();
#endif
        if(ceiling<1)ceiling=1;
        if(ceiling>PARTS)ceiling=PARTS;
    }
    waiting++;
    if(loaned && admitted+loaned>=ceiling){
        tree_stamp a,b,f;tree_now(&a);
        while(loaned && admitted+loaned>=ceiling)
            budget_wait();
        tree_now(&b);tree_hz(&f);
        waits++;wait_ns+=(uint64_t)((double)(tree_counter(b)-tree_counter(a))*1.e9/tree_counter(f));
    }
    waiting--;admitted++;
    /* External callers are not created here. If upstream already exceeds
       the cap, refuse all helpers until demand falls. */
    if(admitted>max_admitted)max_admitted=admitted;
    if(admitted+loaned>high_water)high_water=admitted+loaned;
    budget_release();
}
void tree_exit(void){
    if(--local_depth)return;
    budget_acquire();
    admitted--;
    if(waiting)budget_wake();
    budget_release();
}
static int tree_borrow(void){
    if(!local_depth)return 0;
    budget_acquire();
    int available=ceiling-admitted-loaned;
    int take=0;
    if(!waiting && available>0){
        int share=(ceiling-admitted+admitted-1)/admitted;
        take=share<available?share:available;
        if(take>service.slots)take=service.slots;
        loaned+=take;
        if(admitted+loaned>high_water)high_water=admitted+loaned;
    }
    budget_release();
    return take;
}
static void tree_give_back(int count){
    budget_acquire();
    loaned-=count;
    if(waiting)budget_wake();
    budget_release();
}
static void report_budget(void){
#ifdef TREE_RECORD
    budget_acquire();
    fprintf(stderr,"Budget %d %d %d %d %llu %llu\n",ceiling,high_water,max_admitted,loaned,
        (unsigned long long)waits,(unsigned long long)wait_ns);
    budget_release();
#endif
}

static inline int tree_need(tree_team *t,int col){
    return !t||atomic_load_explicit(&t->published[col],memory_order_acquire)==t->epoch||tree_spin(t,col);
}


typedef struct panel_plan {
    tree_team *tree;
    size_t bytes;
    int width, groups, events, steps;
    uint64_t vector_work, all_work;
    double *x;
    uint16_t *program;
    int start[]; /* if a group ends before another, the offsets still agree */
} panel_plan;

static void release_panels(wwpg_klu *o){
    if(o->panels){
        tree_close(o->panels->tree);
        size_t b=o->panels->bytes;
        free(o->panels);o->panels=NULL;
        atomic_fetch_sub(&reserved,b);
    }
}
static int panel_eligible(wwpg_klu *o,const cut_plan *p){
    klu_numeric *v=o->numeric;klu_symbolic *s=o->symbolic;
    return o->wide && p->n>=16 && p->n<=W_MAX && p->nz>0 && p->nz<=W_NNZ &&
        s->nblocks==1 && v->nblocks==1 && s->R && !s->R[0] && s->R[1]==p->n &&
        s->maxblock==p->n && !s->nzoff && !v->nzoff && s->nz==p->nz &&
        v->Rs && v->LUsize && v->LUbx && v->LUbx[0] && v->Xwork && v->Udiag &&
        v->Lip && v->Llen && v->Uip && v->Ulen &&
        o->common.scale==2 && o->common.halt_if_singular &&
        o->maps && (_mm_getcsr()&0xffc0u)==0x1f80u;
}
static const p3_index *p_rows(double *lu,int start){
    return (const p3_index*)(lu+start);
}
static double *p_data(double *lu,int start,int length){
    return lu+start+((length+1)>>1);
}
/* Build only on a validated new numeric layout. A group cannot cross its first
   internal dependency. No per-refactor intersections or numerical thresholds. */
static int panel_make(wwpg_klu *o,int width){
    klu_numeric *v=o->numeric;const int n=v->n;
    if(v->unz<n || v->unz>4000000)return 0;
    const size_t code_limit=2*(size_t)v->unz;
    const size_t bytes=sizeof(panel_plan)+(size_t)(n+1)*sizeof(int)+
        sizeof(uint16_t)*code_limit+63+(size_t)width*n*sizeof(double);
    if(!reserve_bytes(bytes))return 0;
    panel_plan *w=calloc(1,bytes);
    if(!w){atomic_fetch_sub(&reserved,bytes);return 0;}
    w->bytes=bytes;o->panels=w;w->width=width;
    uint16_t *ops=w->program=(uint16_t*)(w->start+n+1);
    w->x=(double*)(((uintptr_t)(ops+code_limit)+63)&~(uintptr_t)63);
    double *lu=v->LUbx[0];
    for(int i=0;i<n;i++){
        int l=v->Llen[i],u=v->Ulen[i];
        if(l<0 || l>=n-i || u<0 || u>i || v->Lip[i]<0 || v->Uip[i]<0 ||
            (size_t)v->Lip[i]+((l+1)>>1)+l>v->LUsize[0] ||
            (size_t)v->Uip[i]+((u+1)>>1)+u>v->LUsize[0])return -1;
        const p3_index *li=p_rows(lu,v->Lip[i]),*ui=p_rows(lu,v->Uip[i]);
        for(int a=0;a<l;a++)if(li[a]<=i || li[a]>=n)return -1;
        for(int a=0;a<u;a++){
            if(ui[a]<0||ui[a]>=i)return -1;
            w->all_work+=v->Llen[ui[a]];
        }
    }
    if(width==1)return 1;
    /* Scratch is private on setup. The upper bits tag the current group. */
    uint32_t *lookup=(uint32_t*)w->x;
    int used=0;
    for(int k=n%width;k<n;k+=width){
        const uint32_t tag=(uint32_t)(k+1)<<16;
        int lim[8],pos[8];int old=used,last=-1,steps=0;
        uint64_t cost=0;
        w->start[k]=used;
        for(int a=0;a<width;a++){
            const p3_index *ui=p_rows(lu,v->Uip[k+a]);
            int i=0;
            for(;i<v->Ulen[k+a] && ui[i]<k;i++)
                if(a)lookup[(a-1)*n+ui[i]]=tag|(unsigned)i;
            lim[a]=i;
        }
        const p3_index *first=p_rows(lu,v->Uip[k]);
        for(int t=lim[0]-1;t>=0;t--){
            const int j=first[t];
            if(v->Llen[j]<8)continue;
            int lane=1;
            pos[0]=t;
            for(;lane<width;lane++){
                uint32_t map=lookup[(lane-1)*n+j];
                int at=(int)(map&65535u);
                if((map&0xffff0000u)!=tag || at>=lim[lane])break;
                pos[lane]=at;
            }
            if(lane!=width)continue;
            int contiguous=last>=0;
            for(int a=0;a<width;a++){
                if(lim[a]!=pos[a]+1)contiguous=0;
                lim[a]=pos[a];
            }
            if(!contiguous){
                if((size_t)(used+width+1)>code_limit)return -1;
                last=used;used+=width+1;ops[last]=0;
            }
            ops[last]++;
            for(int a=0;a<width;a++)ops[last+1+a]=(uint16_t)pos[a];
            steps++;cost+=(uint64_t)width*v->Llen[j];
        }
        if(cost<512){ used=old; }
        else{
            w->groups++;w->events+=(used-old)/(width+1);w->steps+=steps;
            w->vector_work+=cost;
        }
        w->start[k+width]=used;
    }
    return 1;
}


typedef struct {
    int col, end, u;
    const p3_index *pred;
    double *upper;
} strip;
#define INLINE_P static inline __attribute__((always_inline))
INLINE_P void start_col(wwpg_klu *o,const cut_plan *p,strip *s,int k,double *x,int stride){
    klu_numeric *v=o->numeric;const int c=o->symbolic->Q[k];
    for(int h=p->cc[c];h<p->cc[c+1];h++){
        int r=p->rr[h];x[stride*v->Pinv[r]]=o->block[h]/v->Rs[r];
    }
    s->col=k;s->end=v->Ulen[k];s->u=0;
    s->pred=p_rows(v->LUbx[0],v->Uip[k]);
    s->upper=p_data(v->LUbx[0],v->Uip[k],s->end);
}
INLINE_P int run_scalar(klu_numeric *v,strip *s,int stop,double *x,int stride,tree_team *gate){
    double *lu=v->LUbx[0];
    for(int u=s->u;u<stop;u++){
        int j=s->pred[u],length=v->Llen[j];
        if(!tree_need(gate,j))return 0;
        double val=x[j*stride];x[j*stride]=0;s->upper[u]=val;
        const p3_index *li=p_rows(lu,v->Lip[j]);
        const double *lx=p_data(lu,v->Lip[j],length);
        for(int b=0;b<length;b++)x[li[b]*stride]-=lx[b]*val;
    }
    s->u=stop;return 1;
}
INLINE_P int finish_col(wwpg_klu *o,strip *s,double *x,int stride,tree_team *gate,tree_team *signal){
    klu_numeric *v=o->numeric;
    if(!run_scalar(v,s,s->end,x,stride,gate))return 0;
    int k=s->col;double d=x[stride*k];x[stride*k]=0;
    if(d==0||!isfinite(d)){
        if(signal)return 0;
        o->common.status=KLU_SINGULAR;o->common.numerical_rank=k;o->common.singular_col=o->symbolic->Q[k];
        return 0;
    }
    ((double*)v->Udiag)[k]=d;
    int length=v->Llen[k];
    const p3_index *li=p_rows(v->LUbx[0],v->Lip[k]);
    double *lx=p_data(v->LUbx[0],v->Lip[k],length);
    for(int i=0;i<length;i++){int h=li[i]*stride;lx[i]=x[h]/d;x[h]=0;}
    if(signal)atomic_store_explicit(&signal->published[k],signal->epoch,memory_order_release);
    return 1;
}
/* first is relative to the recorded group. A half strip still consumes
   the original instructions in the same order and waits on every predecessor. */
INLINE_P int run_strip_part(wwpg_klu *o,const cut_plan *p,int group,int recorded,
                           int first,int width,double *x,tree_team *gate,tree_team *signal){
    const int base=group+first;
    klu_numeric *v=o->numeric;panel_plan *w=o->panels;
    strip s[8];double *lu=v->LUbx[0];
    for(int lane=0;lane<width;lane++)start_col(o,p,&s[lane],base+lane,x+lane,width);
    /* Instructions were recorded in reverse order. Each lane advances in its
       original KLU order, including any individual work before a shared run. */
    for(int i=w->start[group+recorded];i>w->start[group];){
        i-=recorded+1;
        const uint16_t *op=w->program+i;
        for(int a=0;a<width;a++)
            if(s[a].u<op[1+first+a]&&!run_scalar(v,&s[a],op[1+first+a],x+a,width,gate))return 0;
        for(int h=0;h<*op;h++){
            int j=s[0].pred[s[0].u],len=v->Llen[j];
            const p3_index *li=p_rows(lu,v->Lip[j]);
            const double *lx=p_data(lu,v->Lip[j],len);
            if(!tree_need(gate,j))return 0;
            double *z=x+j*width;
            __m256d u0=_mm256_load_pd(z),u1=_mm256_setzero_pd();
            if(width==8)u1=_mm256_load_pd(z+4);
            for(int a=0;a<width;a++)s[a].upper[s[a].u++]=z[a];
            _mm256_store_pd(z,_mm256_setzero_pd());
            if(width==8)_mm256_store_pd(z+4,_mm256_setzero_pd());
            for(int b=0;b<len;b++){
                double *d=x+width*li[b];
                __m256d l=_mm256_set1_pd(lx[b]);
                _mm256_store_pd(d,_mm256_sub_pd(_mm256_load_pd(d),_mm256_mul_pd(l,u0)));
                if(width==8)_mm256_store_pd(d+4,_mm256_sub_pd(_mm256_load_pd(d+4),_mm256_mul_pd(l,u1)));
            }
        }
    }
    /* A column depending on one in this group finishes only after it. */
    for(int a=0;a<width;a++)if(!finish_col(o,&s[a],x+a,width,gate,signal))return 0;
    return 1;
}
INLINE_P int run_strip(wwpg_klu *o,const cut_plan *p,int base,int width,double *x,tree_team *gate,tree_team *signal){
    return run_strip_part(o,p,base,width,0,width,x,gate,signal);
}
#undef INLINE_P
/* Collapse connected predecessor subtrees. A task exceeding the work budget,
 * or joining an existing separator, enters the shared pipeline. Verify every
 * dependency against the final queue assignment before starting a worker. */
typedef struct {int col; uint64_t weight;} tree_root;
static int tree_heavy(const void *l,const void *r){
    const tree_root *a=l,*b=r;
    return a->weight==b->weight?a->col-b->col:(a->weight>b->weight?-1:1);
}
static int tree_find(tree_node *a,int k){
    while(k>=0&&a[k].root!=k){
        int r=a[k].root;
        if(r>=0)a[k].root=a[r].root;
        k=a[k].root;
    }
    return k;
}
/* At most the last 24 shared tasks. Keep small groups intact. Both halves
   use the existing release/acquire gate. The first half always precedes
   the second in the queue, even when the caller drains it alone. */
static int split_tail(tree_team *t){
    const int count=t->end-t->split;
    if(!count)return 1;
    const int from=count>24?t->end-24:t->split;
    tree_node *a=t->node;
    uint64_t total=0;
    for(int i=t->split;i<t->end;i++)total+=a[t->work[i]].cost;
    int extra=0;
    for(int i=from;i<t->end;i++){
        int k=t->work[i];
        if(a[k].width!=8 || a[k].cost*(uint64_t)count<total)continue;
        if(k<0 || k>t->p->n-8 || (t->p->n-k)%8 || a[k].which!=PARTS)return 0;
        /* Preserve the original per-column work estimate for diagnostics. */
        klu_numeric *v=t->o->numeric;
        uint64_t right=0;
        for(int h=k+4;h<k+8;h++){
            const p3_index *u=p_rows(v->LUbx[0],v->Uip[h]);
            right+=24+3*v->Llen[h];
            for(int b=0;b<v->Ulen[h];b++)right+=8+v->Llen[u[b]];
            a[h].col=k+4;
        }
        if(right>=a[k].cost)return 0;
        a[k].cost-=right;a[k+4].cost=right;
        a[k+4].which=PARTS;a[k].width=a[k+4].width=4;
        extra++;
    }
    if(extra>t->p->n-t->end)return 0;
    int to=t->end+extra;
    for(int i=t->end;i>from;){
        int k=t->work[--i];
        if(a[k].width==4)t->work[--to]=k+4;
        t->work[--to]=k;
    }
    t->end+=extra;
    return to==from;
}
static int tree_build(tree_team *t,tree_root *rank,int *tmp){
    klu_numeric *v=t->o->numeric;
    const int n=v->n;panel_plan *w=t->o->panels;
    tree_node *a=t->node;
    uint64_t total=0;
    for(int k=0;k<n;){
        int width=((n-k)%8==0&&w->start[k+8]>w->start[k])?8:1;
        a[k].width=width;
        uint64_t cost=0;
        for(int i=k;i<k+width;i++){
            a[i].col=k;
            const p3_index *u=p_rows(v->LUbx[0],v->Uip[i]);
            cost+=24+3*v->Llen[i];
            for(int j=0;j<v->Ulen[i];j++)cost+=8+v->Llen[u[j]];
        }
        a[k].cost=cost;total+=cost;
        k+=width;
    }
    uint64_t cap=total/(PARTS*8);
    for(int k=0;k<n;k+=a[k].width){
        int m=0,shared=0;
        uint64_t cost=a[k].cost;
        for(int i=k;i<k+a[k].width&&!shared;i++){
            const p3_index *u=p_rows(v->LUbx[0],v->Uip[i]);
            for(int j=0;j<v->Ulen[i];j++)if(u[j]<k){
                int r=tree_find(a,a[u[j]].col);
                if(r<0){shared=1;break;}
                if(a[r].mark!=k+1){
                    a[r].mark=k+1;
                    tmp[m++]=r;
                    cost+=a[r].weight;
                }
            }
        }
        if(shared||cost>cap){a[k].root=-1;a[k].which=PARTS;continue;}
        a[k].root=k;a[k].weight=cost;
        for(int i=0;i<m;i++)a[tmp[i]].root=k;
        t->private_tasks++;
    }
    for(int k=0;k<n;k+=a[k].width)if(a[k].root==k)
        rank[t->private_roots++]=(tree_root){k,a[k].weight};
    qsort(rank,t->private_roots,sizeof(tree_root),tree_heavy);
    for(int r=0;r<t->private_roots;r++){
        int q=0;
        for(int i=1;i<PARTS;i++)if(t->lanes[i].private_work<t->lanes[q].private_work)q=i;
        a[rank[r].col].which=q;
        t->lanes[q].private_work+=rank[r].weight;
    }
    int count[PARTS+1]={0};
    for(int k=0;k<n;k+=a[k].width){
        int r=tree_find(a,k);
        if(r>=0)a[k].which=a[r].which;
        count[a[k].which]++;
        if(r>=0)for(int i=k;i<k+a[k].width;i++){
            const p3_index *u=p_rows(v->LUbx[0],v->Uip[i]);
            for(int j=0;j<v->Ulen[i];j++)if(a[a[u[j]].col].which!=a[k].which)return 0;
        }
    }
    int at[PARTS+1];
    for(int i=0;i<PARTS;i++){
        t->lanes[i].begin=at[i]=t->split;
        t->split+=count[i];t->lanes[i].end=t->split;
    }
    at[PARTS]=t->split;t->end=t->split+count[PARTS];
    for(int k=0;k<n;k+=a[k].width)t->work[at[a[k].which]++]=k;
    if(t->end>n||t->split!=t->private_tasks)return 0;
    return split_tail(t);
}


/* Each task writes its own columns and uses private scratch. Its predecessors
 * are read only after the producing column has published, in original order. */
static int tree_task(tree_lane *l,int k,int pipe){
    tree_team *t=l->t;
    const cut_plan *p=t->p;
    tree_team *gate=pipe?t:NULL;
    if(t->node[k].width==8)return run_strip(t->o,p,k,8,l->stripe,gate,t);
    if(t->node[k].width==4){
        /* Original groups are aligned from the last column. */
        int first=(p->n-k)&4;
        return pipe && run_strip_part(t->o,p,k-first,8,first,4,l->stripe,gate,t);
    }
    strip s;start_col(t->o,p,&s,k,l->scalar,1);
    return finish_col(t->o,&s,l->scalar,1,gate,t);
}
/* Each queue is indivisible, so a caller can drain all work even when
 * zero helpers start. Private queues have no dependencies on one another. */
static void tree_execute(tree_lane *l){
    tree_team *t=l->t;
    size_t bytes=(size_t)t->p->n*sizeof(double);
    memset(l->scalar,0,bytes);
    memset(l->stripe,0,8*bytes);
    for(;;){
        int q=atomic_fetch_add_explicit(&t->next_queue,1,memory_order_relaxed);
        if(q>=PARTS)break;
        for(int i=t->lanes[q].begin;i<t->lanes[q].end;i++){
            if(atomic_load_explicit(&t->cancelled,memory_order_acquire))return;
            if(!tree_task(l,t->work[i],0))goto fail;
        }
    }
    for(;;){
        if(atomic_load_explicit(&t->cancelled,memory_order_acquire))return;
        int pos=atomic_fetch_add_explicit(&t->next,1,memory_order_relaxed);
        if(pos>=t->end)return;
#ifdef TREE_LAB
        if((lab("cancel")||lab("numeric"))&&t->calls==3&&!atomic_exchange(&injected,1)){
            tree_cancel(t,lab("numeric")?TREE_NUMERIC:TREE_REPLAY);
            fprintf(stderr,"Injected partial cancellation\n");return;
        }
#endif
        if(!tree_task(l,t->work[pos],1))goto fail;
    }
    return;
fail:
    tree_cancel(t,TREE_NUMERIC);
}
#ifdef _WIN32
static void CALLBACK tree_callback(PTP_CALLBACK_INSTANCE ignored,PVOID raw,PTP_WORK work){
    tree_team *t=raw;
#else
static void tree_callback(tree_team *t){
#endif
    int lane=atomic_fetch_add_explicit(&t->next_lane,1,memory_order_relaxed);
    int active=atomic_fetch_add(&service.running,1)+1;
    tree_max(&service.peak,active);
    if(lane>=PARTS || (_mm_getcsr()&0xffc0u)!=0x1f80u)tree_cancel(t,TREE_REPLAY);
    else tree_execute(t->lanes+lane);
    atomic_fetch_sub(&service.running,1);
}
static void tree_close(tree_team *t){
    if(!t)return;
    tree_detach(t);
#ifdef TREE_RECORD
    if(t->calls){
        uint64_t dispatched=0;
        for(int i=1;i<PARTS;i++)dispatched+=(uint64_t)i*t->leases[i];
        fprintf(stderr,"Bound %llu %llu %llu %llu %llu %llu %llu %zu\n",
            (unsigned long long)t->calls,(unsigned long long)t->leases[0],
            (unsigned long long)dispatched,(unsigned long long)t->helpers,
            (unsigned long long)t->replays,(unsigned long long)t->numeric,
            (unsigned long long)t->wraps,t->bytes);
    }
#endif
    atomic_fetch_sub(&reserved,t->bytes);free(t);
}
static tree_team *tree_open(wwpg_klu *o,const cut_plan *p){
    /* Avoid queue setup on layouts with little refactor work. */
    if(o->panels->all_work<1000000 || lab("small"))return NULL;
    const int n=p->n;
    size_t unit=((size_t)n*sizeof(double)+63)&~(size_t)63;
    size_t bytes=sizeof(tree_team)+(size_t)n*(sizeof(tree_node)+sizeof(int)+sizeof(_Atomic unsigned))+63+
        (PARTS-1)*9*unit;
    size_t temporary=(size_t)n*(sizeof(tree_root)+sizeof(int));
    if(lab("memory")||!reserve_bytes(bytes+temporary))return NULL;
    tree_team *t=calloc(1,bytes);
    tree_root *q=lab("partial")?NULL:malloc(temporary);
    if(!t||!q){free(t);free(q);atomic_fetch_sub(&reserved,bytes+temporary);return NULL;}
    t->bytes=bytes;t->o=o;t->p=p;t->node=(tree_node*)(t+1);
    t->work=(int*)(t->node+n);t->published=(_Atomic unsigned*)(t->work+n);
    atomic_init(&t->next_lane,1);atomic_init(&t->next_queue,0);
    atomic_init(&t->cancelled,0);atomic_init(&t->next,0);
    for(int i=0;i<n;i++)atomic_init(t->published+i,0);
    int ok=tree_build(t,q,(int*)(q+n));
    free(q);atomic_fetch_sub(&reserved,temporary);
    if(!ok||!tree_attach(t)){tree_close(t);return NULL;}
    char *buf=(char*)(((uintptr_t)(t->published+n)+63)&~(uintptr_t)63);
    for(int i=0;i<PARTS;i++){
        tree_lane *l=t->lanes+i;
        l->t=t;
        if(!i){l->scalar=o->numeric->Xwork;l->stripe=o->panels->x;continue;}
        l->scalar=(double*)buf;l->stripe=(double*)(buf+unit);buf+=9*unit;
    }
    if(lab("wrap"))t->epoch=UINT_MAX-1;
    return t;
}
/* 1 = published, 0 = full serial rebuild from the current inputs,
 * -1 = actual numeric failure, use the existing fresh-pivot recovery. */
static int tree_run(tree_team *t){
    int count=tree_borrow();
    t->calls++;t->leases[count]++;
    if(!count)return 0;
    if(!++t->epoch){
        for(int i=0;i<t->p->n;i++)atomic_store(t->published+i,0);
        ++t->epoch;t->wraps++;
    }
    atomic_store(&t->cancelled,0);
    atomic_store(&t->next,t->split);
    atomic_store(&t->next_lane,1);
    atomic_store(&t->next_queue,0);
#ifdef _WIN32
    if(!lab("nohelpers"))for(int i=0;i<count;i++)SubmitThreadpoolWork(t->jobs);
    tree_execute(t->lanes);
    WaitForThreadpoolWorkCallbacks(t->jobs,TRUE);
#else
    if(!lab("nohelpers"))linux_submit(t,count);
    tree_execute(t->lanes);
    linux_drain(t);
#endif
    t->helpers+=(uint64_t)(atomic_load(&t->next_lane)-1);
    tree_give_back(count);
    int status=atomic_load(&t->cancelled);
    if(status==TREE_REPLAY){t->replays++;return 0;}
    if(status==TREE_NUMERIC){t->numeric++;return -1;}
    return 1;
}

/* This plan is a private validated CSC with finite current coefficients.
 * Scale 2 depends on row and magnitude only. Keep the original slot order. */
static int row_max(const cut_plan *p,const double *restrict x,double *restrict scale,klu_common *c){
    if(!p->cc || !p->rr || !x || !scale || p->cc[0] || p->cc[p->n]!=p->nz){c->status=KLU_INVALID;return 0;}
    unsigned invalid=0;
    for(int j=0;j<p->n;j++)invalid|=p->cc[j+1]<p->cc[j];
    for(int j=0;j<p->nz;j++)invalid|=(unsigned)p->rr[j]>=(unsigned)p->n;
    if(invalid){c->status=KLU_INVALID;return 0;}
    memset(scale,0,(size_t)p->n*sizeof(double));
    for(int j=0;j<p->nz;j++){
        int r=p->rr[j];
        double z=fabs(x[j]);
        _mm_store_sd(scale+r,_mm_max_sd(_mm_load_sd(scale+r),_mm_set_sd(z)));
    }
    for(int r=0;r<p->n;r++)if(scale[r]==0.)scale[r]=1.;
    return 1;
}
static int grouped(wwpg_klu *o,const cut_plan *p){
    klu_numeric *v=o->numeric;klu_symbolic *s=o->symbolic;
    klu_common *c=&o->common;
    const int width=8;
    if(!panel_eligible(o,p))goto ordinary;
    if(!o->panels){
        int rc=panel_make(o,width);
        if(rc<0){release_panels(o);c->status=KLU_INVALID;return 0;}
        if(!rc)goto ordinary;
        o->panels->tree=tree_open(o,p);
#ifdef TREE_RECORD
        if(!o->panels->tree)fprintf(stderr,"Serial layout %llu\n",(unsigned long long)o->panels->all_work);
#endif
    }
    panel_plan *w=o->panels;
    int n=p->n;
    c->status=KLU_OK;c->numerical_rank=-1;c->singular_col=-1;c->nrealloc=0;
    if(!row_max(p,o->block,v->Rs,c))return 0;
    double *scalar=v->Xwork;
    int k;
    int rc=w->tree?tree_run(w->tree):0;
    if(rc<0){c->status=KLU_INVALID;return 0;}
    if(!rc){
    memset(scalar,0,(size_t)n*sizeof(double));
    if(w->groups)memset(w->x,0,(size_t)n*width*sizeof(double));
    int alignment=n%width;k=0;
    while(k<n){
        if(width>1 && k>=alignment && (k-alignment)%width==0 && w->start[k+width]>w->start[k]){
            int ok=width==4?run_strip(o,p,k,4,w->x,NULL,NULL):run_strip(o,p,k,8,w->x,NULL,NULL);
            if(!ok)return 0;
            k+=width;
        }else{
            strip col;start_col(o,p,&col,k++,scalar,1);
            if(!finish_col(o,&col,scalar,1,NULL,NULL))return 0;
        }
    }
    }
    for(k=0;k<n;k++)scalar[k]=v->Rs[v->Pnum[k]];
    memcpy(v->Rs,scalar,(size_t)n*sizeof(double));
    return 1;
ordinary:
    release_panels(o);
    return klu_refactor((int*)p->cc,(int*)p->rr,o->block,s,v,c);
}

static int cells_ref(wwpg_klu *o,const cut_plan *p) {
    if(o->wide)return grouped(o,p);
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
    if(p && !(owner->wide ? (wide_scope(matrix) && wide_fill(owner,matrix))
                         : refresh_step(step_access(matrix),owner,matrix))){
        atomic_fetch_add(cut_stats+3,1);return cut_full(matrix,1);
    }
    if(p)atomic_fetch_add(cut_stats+2,1);
    if(owner->wide){
        if(ng_try(matrix))return validate_factors(matrix);
        if(ng_active(owner)){
            ++owner->wide->calls;
            if(owner->wide->calls==3 && (ng_inject("refresh")||ng_inject("escape")))return fresh(matrix);
        }
    }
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
    if(matrix->m_klu && matrix->m_klu->wide){
        if(!wide_scope(matrix) || !wide_current(matrix->m_klu,matrix)){
            atomic_fetch_add(cut_stats+3,1);
            int rc=cut_full(matrix,1);
            if(rc)return rc;
        }
    }else if(matrix->m_klu && matrix->m_klu->plan){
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
                if(ng_active(matrix->m_klu)){
                    /* A local repivot did not suffice. Cold-start the original
                       unrestricted reduced solve before full-system recovery. */
                    ng_disable(matrix->m_klu);
                    result=cut_full(matrix,0);
                    if(!result)result=private_solve(matrix,input);
                    if(!result && certify(matrix,input))goto certified;
                }
                result=cut_full(matrix,1);
            }else if(result)result=cut_full(matrix,1);
        }else result=fresh(matrix);
        if(result) return result;
        result=private_solve(matrix,input);
        if(result) return result;
        if(!certify(matrix,input) && !polish_equations(matrix,input) && !repair_coupled_equations(matrix,input)) {

            /* The original full-size equation check, pivot search and both
               polishing methods all failed. Do not touch any successful path.
               Only reuse valid factors, never the rejected trial or its RHS.
               Recompute the full residual after each correction. */
            wwpg_klu *o=matrix->m_klu;
            if(!o->plan && !o->result_valid && !matrix->m_factorInfo &&
               o->common.status==KLU_OK && wwpg_klu_ready(matrix) &&
               p3_finite(o->result,matrix->m_size) &&
               p3_finite(o->correction,matrix->m_size)){
                result=private_solve(matrix,input);
                if(result)return result;
                /* Extra corrections are private and cannot change an already certified trial.
                   Stop at the first noncontracting tail or unsafe factor state. */
                double previous_error=DBL_MAX;
                for(int k=0;k<8;k++){
                    if(accurate(matrix,input)){
                        fprintf(stderr,"LateCertified %d %d\n",matrix->m_size,k+1);
                        goto certified;
                    }
                    if(!p3_finite(o->correction,matrix->m_size) || !p3_finite(o->result,matrix->m_size))break;
                    double error=0.;
                    for(int j=0;j<matrix->m_size;++j)error=fmax(error,fabs(o->correction[j]));
                    if(k==7 || (k>=3 && !(error<previous_error)))break;
                    previous_error=error;
                    step_tail(matrix,o->result,o->correction);
                    atomic_fetch_add(&correction_retries,1);
                    if(!substitute(o,matrix->m_size,o->correction) ||
                       o->common.status!=KLU_OK) return status(&o->common);
                    if(!ordered_step_add(o->result,o->correction,matrix->m_size))return -1004;
                }
            }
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
