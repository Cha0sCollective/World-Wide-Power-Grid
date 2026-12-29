/* Bounded, opt-in capture at the original certificate rejection boundary.
   The caller still returns its original error and publishes no answer. */
#include "rejected_capture.h"
#include <errno.h>
#include <fenv.h>
#include <fcntl.h>
#include <io.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <xmmintrin.h>

static _Atomic uint32_t ordinal;

void wwpg_capture_rejected(const sparsematrix_t *matrix, const double *rhs,
                          const double *answer, const double *residual, int status) {
    const char *enabled = getenv("WWPG_CAPTURE_REJECTED_EQUATIONS");
    if (!enabled || strcmp(enabled, "1")) return;
    if (!matrix || matrix->m_size < 1 || matrix->m_size > 16384 ||
        matrix->m_elementCount < 1 || matrix->m_elementCount > 262144 ||
        !matrix->m_columns || !matrix->m_rowIndices || !matrix->m_elements ||
        !rhs || !answer || !residual) return;
    uint32_t sequence = atomic_fetch_add(&ordinal, 1);
    if (sequence >= 16) return;

    int saved_errno = errno;
    fenv_t environment;
    fegetenv(&environment);
    unsigned fp = _mm_getcsr();
    unsigned short control;
    __asm__ volatile("fnstcw %0" : "=m"(control));
    char filename[64];
    snprintf(filename, sizeof(filename), "rejected-equation-%04u.bin", sequence);
    int fd = _open(filename, _O_WRONLY | _O_CREAT | _O_EXCL | _O_BINARY,
                   _S_IREAD | _S_IWRITE);
    FILE *stream = fd < 0 ? NULL : _fdopen(fd, "wb");
    if (fd >= 0 && !stream) _close(fd);
    if (stream) {
        uint32_t header[] = {0x4e4c4631, 1, (uint32_t)matrix->m_size,
            (uint32_t)matrix->m_elementCount, sequence, (uint32_t)status,
            (uint32_t)matrix->m_opts.Fact, (uint32_t)matrix->m_flags, fp,
            control, 0, 0};
        int ok = fwrite(header, sizeof(header), 1, stream) == 1;
#define PUT(pointer, width, count) do { \
    if (ok && fwrite(pointer, width, count, stream) != (size_t)(count)) ok = 0; \
} while (0)
        PUT(matrix->m_columns, 4, matrix->m_size + 1);
        PUT(matrix->m_rowIndices, 4, matrix->m_elementCount);
        PUT(matrix->m_elements, 8, matrix->m_elementCount);
        PUT(rhs, 8, matrix->m_size);
        PUT(answer, 8, matrix->m_size);
        PUT(residual, 8, matrix->m_size);
        uint32_t end = 0x454e4631;
        PUT(&end, 4, 1);
#undef PUT
        if (fclose(stream)) ok = 0;
        fprintf(stderr, "WWPG rejected equation capture %s: %s (status %d)\n",
                filename, ok ? "complete" : "incomplete", status);
    }
    fesetenv(&environment);
    _mm_setcsr(fp);
    errno = saved_errno;
}
