/* Included by refactor_klu.c. One pool per loaded library. The lifetime
 * mutex serializes attach/detach only. Workers never take it, so the last
 * owner may join every thread before the library is released. */
static pthread_mutex_t service_lock=PTHREAD_MUTEX_INITIALIZER;
static struct {
    pthread_mutex_t lock;
    pthread_cond_t ready,drained;
    tree_team *jobs[PARTS-1];
    int pending,stopping;
} queue={
    .lock=PTHREAD_MUTEX_INITIALIZER,
    .ready=PTHREAD_COND_INITIALIZER,
    .drained=PTHREAD_COND_INITIALIZER
};

static int linux_cpu_limit(void){
    cpu_set_t mask;
    if(sched_getaffinity(0,sizeof(mask),&mask)!=0)return 1;
    int cpus=CPU_COUNT(&mask);
    return cpus>PARTS ? PARTS : cpus;
}

static void tree_callback(tree_team *t);
static void *linux_worker(void *unused){
    pthread_mutex_lock(&queue.lock);
    for(;;){
        while(!queue.pending&&!queue.stopping)
            pthread_cond_wait(&queue.ready,&queue.lock);
        if(queue.stopping)break;
        tree_team *t=queue.jobs[--queue.pending];
        t->active_jobs++;
        pthread_mutex_unlock(&queue.lock);
        tree_callback(t);
        pthread_mutex_lock(&queue.lock);
        if(!--t->active_jobs)pthread_cond_broadcast(&queue.drained);
    }
    pthread_mutex_unlock(&queue.lock);
    return NULL;
}

/* All running callbacks have already drained when the last client leaves.
 * On partial startup the new threads have never been given work. */
static void linux_stop(int created){
    pthread_mutex_lock(&queue.lock);
    queue.stopping=1;
    pthread_cond_broadcast(&queue.ready);
    pthread_mutex_unlock(&queue.lock);
    for(int i=0;i<created;i++)pthread_join(service.threads[i],NULL);
    queue.stopping=0;
}

static int tree_attach(tree_team *t){
    int slots=linux_cpu_limit()-1;
    if(slots<1||lab("single")||lab("work"))return 0;
    pthread_mutex_lock(&service_lock);
    if(!service.users){
        if(lab("pool")||lab("minimum"))goto done;
        for(int i=0;i<slots;i++){
            if((i==1&&lab("partial_thread")) ||
               pthread_create(&service.threads[i],NULL,linux_worker,NULL)!=0){
                linux_stop(i);
                goto done;
            }
        }
        service.slots=slots;
        atomic_store(&service.peak,0);
    }
    service.users++;
    t->attached=1;
done:
    pthread_mutex_unlock(&service_lock);
    return t->attached;
}

static void linux_submit(tree_team *t,int count){
    pthread_mutex_lock(&queue.lock);
    /* The shared loan budget bounds all clients together. The owner can
     * process every queue itself if helpers cannot be scheduled. */
    if(count<=service.slots-queue.pending){
        for(int i=0;i<count;i++)queue.jobs[queue.pending++]=t;
        if(count==1)pthread_cond_signal(&queue.ready);
        else pthread_cond_broadcast(&queue.ready);
    }
    pthread_mutex_unlock(&queue.lock);
}

/* Cancel only this team's unclaimed callbacks and join the ones that did
 * start. Neither factors nor scratch may be reused until this returns. */
static void linux_drain(tree_team *t){
    pthread_mutex_lock(&queue.lock);
    int kept=0;
    for(int i=0;i<queue.pending;i++)
        if(queue.jobs[i]!=t)queue.jobs[kept++]=queue.jobs[i];
    queue.pending=kept;
    while(t->active_jobs)pthread_cond_wait(&queue.drained,&queue.lock);
    pthread_mutex_unlock(&queue.lock);
}

static void tree_detach(tree_team *t){
    if(!t->attached)return;
    linux_drain(t);
    pthread_mutex_lock(&service_lock);
    if(!--service.users){
        linux_stop(service.slots);
#ifdef TREE_RECORD
        fprintf(stderr,"Pool %d %d %d\n",service.slots,atomic_load(&service.peak),atomic_load(&service.running));
        report_budget();
#endif
    }
    pthread_mutex_unlock(&service_lock);
}
