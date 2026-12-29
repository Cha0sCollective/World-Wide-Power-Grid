/* Exercise the production queue without a JVM or a circuit fixture. */
#define _GNU_SOURCE
#include <assert.h>
#include <pthread.h>
#include <sched.h>
#include <stdatomic.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

#define PARTS 8
typedef struct {
    int attached, active_jobs;
    atomic_int started, finished, hold;
} tree_team;

static struct {
    pthread_t threads[PARTS-1];
    unsigned users;
    int slots;
    atomic_int peak;
} service;

static const char *fault;
static int lab(const char *tag) { return fault && !strcmp(tag, fault); }
#include "../native/c/linux_pool.h"

static void tree_callback(tree_team *t) {
    atomic_fetch_add(&t->started, 1);
    while (atomic_load(&t->hold)) sched_yield();
    atomic_fetch_add(&t->finished, 1);
}

static void await_started(tree_team *t, int n) {
    while (atomic_load(&t->started) < n) sched_yield();
}

int main(void) {
    alarm(15);
    int cpus = linux_cpu_limit();
    tree_team inactive = {0};
    if (cpus <= 1) {
        assert(!tree_attach(&inactive) && !service.users);
        puts("Single CPU uses the serial path.");
        return 0;
    }

    /* If a later create fails, the first thread must be joined too. */
    if (cpus >= 3) {
        fault = "partial_thread";
        assert(!tree_attach(&inactive));
        tree_detach(&inactive);
        assert(!service.users && !queue.stopping && !queue.pending);
        fault = NULL;
    }

    for (int cycle = 0; cycle < 16; cycle++) {
        tree_team first = {.hold=1}, other = {0};
        assert(tree_attach(&first) && tree_attach(&other));
        assert(service.users == 2 && service.slots == cpus-1);

        /* Occupy every worker. Cancel pending work on only one team. */
        linux_submit(&first, service.slots);
        await_started(&first, service.slots);
        linux_submit(&other, 1);
        linux_drain(&other);
        assert(!atomic_load(&other.started));
        atomic_store(&first.hold, 0);
        linux_drain(&first);
        assert(atomic_load(&first.finished) == service.slots);
        tree_detach(&first);
        assert(service.users == 1);

        linux_submit(&other, 1);
        await_started(&other, 1);
        tree_detach(&other);
        assert(atomic_load(&other.finished) == 1);
        assert(!service.users && !other.active_jobs && !queue.pending);
    }
    printf("Pool lifecycle passed with %d helper%s.\n", cpus-1, cpus == 2 ? "" : "s");
}
