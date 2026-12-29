#include "sparse.h"
#include "pair.h"
#include <stddef.h>
_Static_assert(offsetof(sparsematrix_t,m_factorInfo)==offsetof(sparsematrix_t,m_flags)+4,"matrix layout");
#include "live_klu.h"
#include "util.h"

#include <stdlib.h>
#include <stdint.h>
#include <limits.h>

void sparsematrix_init(sparsematrix_t *matrix) {
    PG_TRACE("[SparseMatrix::SparseMatrix] entering");
    memset(matrix, 0, sizeof(sparsematrix_t));
    set_default_options(&matrix->m_opts);
    // m_opts.ColPerm = NATURAL;

    matrix->m_A.Store = &matrix->m_Astore;
    matrix->m_A.Stype = SLU_NC;
    matrix->m_A.Dtype = SLU_D;
    matrix->m_A.Mtype = SLU_GE;

    matrix->m_flags = SPARSE_MATRIX_STRUCTURE_MODIFIED | SPARSE_MATRIX_REFACTORIZE;

    /* StatInit aborts on OOM. Use its pinned layout with checked allocations. */
    int panel = sp_ienv(1), relax = sp_ienv(2);
    size_t width = (size_t)(panel > relax ? panel : relax) + 1;
    matrix->m_stats.panel_histo = calloc(width, sizeof(int));
    matrix->m_stats.utime = calloc(NPHASES, sizeof(double));
    matrix->m_stats.ops = calloc(NPHASES, sizeof(flops_t));
    if(!matrix->m_stats.panel_histo || !matrix->m_stats.utime || !matrix->m_stats.ops)
        matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
    PG_TRACE("[SparseMatrix::SparseMatrix] returning");
}

void sparsematrix_free_arrays(sparsematrix_t *matrix) {
    free(matrix->m_columns);
    free(matrix->m_rowIndices);
    free(matrix->m_elements);
    free(matrix->m_permC);
    free(matrix->m_permR);
    free(matrix->m_etree);
    free(matrix->m_permutationSeen);
    matrix->m_columns = 0;
    matrix->m_rowIndices = 0;
    matrix->m_elements = 0;
    matrix->m_permC = 0;
    matrix->m_permR = 0;
    matrix->m_etree = 0;
    matrix->m_permutationSeen = 0;
}

void sparsematrix_destroy(sparsematrix_t *matrix) {
    sparsematrix_free_logical(matrix);
    sparsematrix_free_arrays(matrix);
    StatFree(&matrix->m_stats);
    memset(matrix, 0, sizeof(*matrix));
}

void sparsematrix_free_logical(sparsematrix_t *matrix) {
    wwpg_klu_free(matrix);
    PG_TRACE("[SparseMatrix::freeMatrices] entering");
    matrix->m_opts.Fact = DOFACT;
    if(matrix->m_AC.Store != 0) {
        Destroy_CompCol_Permuted(&matrix->m_AC);
        matrix->m_AC.Store = 0;
    }
    // GlobalLU owns the buffers, including partial factors on an error exit.
    // L/U are views and may still point at buffers replaced during refactorization.
    if(matrix->m_L.Store) Destroy_SuperMatrix_Store(&matrix->m_L);
    if(matrix->m_U.Store) Destroy_SuperMatrix_Store(&matrix->m_U);
    matrix->m_L.Store = matrix->m_U.Store = NULL;
    free(matrix->m_GLU.xsup); free(matrix->m_GLU.supno);
    free(matrix->m_GLU.lsub); free(matrix->m_GLU.xlsub);
    free(matrix->m_GLU.lusup); free(matrix->m_GLU.xlusup);
    free(matrix->m_GLU.ucol); free(matrix->m_GLU.usub);
    free(matrix->m_GLU.xusub); free(matrix->m_GLU.expanders);
    memset(&matrix->m_GLU, 0, sizeof(matrix->m_GLU));
    PG_TRACE("[SparseMatrix::freeMatrices] returning");
}

void sparsematrix_resize(sparsematrix_t *matrix, int size) {
    if(size < 0 || size == INT_MAX || (size_t)size + 1 > SIZE_MAX / sizeof(double)) {
        matrix->m_factorInfo = SPARSE_MATRIX_INVALID_SIZE;
        return;
    }
    if(!matrix->m_stats.panel_histo || !matrix->m_stats.utime || !matrix->m_stats.ops) {
        matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
        return;
    }
    if(matrix->m_size == size && !matrix->m_factorInfo) return;
    unsigned char *seen = size ? malloc((size_t)size) : NULL;
    int *pc = size ? calloc((size_t)size, sizeof(int)) : NULL;
    int *pr = size ? calloc((size_t)size, sizeof(int)) : NULL;
    int *tree = size ? calloc((size_t)size, sizeof(int)) : NULL;
    int *columns = size ? calloc((size_t)size + 1, sizeof(int)) : NULL;
    if(size && (!seen || !pc || !pr || !tree || !columns)) {
        free(seen); free(pc); free(pr); free(tree); free(columns);
        matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
        return;
    }
    /* Commit the related arrays together, retaining the old matrix on failure. */
    sparsematrix_free_logical(matrix);
    sparsematrix_free_arrays(matrix);
    matrix->m_size = size;
    matrix->m_windingPrecision=0;
    matrix->m_permutationSeen = seen;
    matrix->m_permC = pc; matrix->m_permR = pr; matrix->m_etree = tree;
    matrix->m_columns = columns;
    matrix->m_A.ncol = matrix->m_A.nrow = size;
    matrix->m_Astore.colptr = columns;
    matrix->m_Astore.nzval = NULL; matrix->m_Astore.rowind = NULL;
    matrix->m_Astore.nnz = matrix->m_elementCount = matrix->m_elementsSize = 0;
    matrix->m_flags |= SPARSE_MATRIX_STRUCTURE_MODIFIED | SPARSE_MATRIX_REFACTORIZE;
    matrix->m_factorInfo = 0;
    if(size) sparsematrix_zero(matrix);
}

void sparsematrix_zero(sparsematrix_t *matrix) {
    if(!matrix->m_columns || !matrix->m_stats.panel_histo || !matrix->m_stats.utime || !matrix->m_stats.ops) {
        if(matrix->m_size) matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
        return;
    }
    matrix->m_factorInfo = 0;
    matrix->m_windingPrecision=0;
    PG_TRACE("[SparseMatrix::zero] Zeroing sparse matrix of size %d", matrix->m_size);
    matrix->m_opts.Fact = DOFACT;
    matrix->m_flags |= SPARSE_MATRIX_REFACTORIZE | SPARSE_MATRIX_STRUCTURE_MODIFIED;
    sparsematrix_free_logical(matrix);
    free(matrix->m_rowIndices);
    free(matrix->m_elements);
    matrix->m_rowIndices = 0;
    matrix->m_elements = 0;
    matrix->m_elementCount = 0;
    matrix->m_elementsSize = 0;
    memset(matrix->m_columns, 0, sizeof(int) * (matrix->m_size + 1));
    for(int i = 0; i < matrix->m_size; ++i) {
        matrix->m_permC[i] = i;
        matrix->m_permR[i] = i;
    }
}

double sparsematrix_get(sparsematrix_t *matrix, int row, int column) {
    PG_ASSERT(row < matrix->m_size && column < matrix->m_size, "Out of bounds matrix access (%d, %d)", row, column);
    if(matrix->m_rowIndices == 0)
        return 0;
    
    int start = matrix->m_columns[column];
    int end = matrix->m_columns[column + 1];
    
    // TODO: Since row indices should always be sorted we could use binary search here.
    for(int i = start; i < end; ++i) {
        if(matrix->m_rowIndices[i] == row) {
            return matrix->m_elements[i];
        }
        if(matrix->m_rowIndices[i] > row)
            break;
    }
    return 0;
}

double *sparsematrix_ptr(sparsematrix_t *matrix, int row, int column) {
    if(matrix->m_factorInfo == SPARSE_MATRIX_ALLOCATION_FAILED || matrix->m_factorInfo == SPARSE_MATRIX_INVALID_SIZE) return NULL;
    if(row < 0 || column < 0 || row >= matrix->m_size || column >= matrix->m_size || !matrix->m_columns) {
        matrix->m_factorInfo = SPARSE_MATRIX_INVALID_SIZE;
        return NULL;
    }
    PG_ASSERT(row < matrix->m_size && column < matrix->m_size, "Out of bounds matrix access (%d, %d)", row, column);

    // A column is sorted and contains at most one entry per row. Scan short
    // columns directly. For long ones, first narrow the possible insertion range.
    const int *rows = matrix->m_rowIndices;
    int insertPos = matrix->m_columns[column];
    int end = matrix->m_columns[column + 1];
    if (end - insertPos > 8 && rows[insertPos] < row) {
        ++insertPos;
        while (end - insertPos > 8) {
            int mid = insertPos + (end - insertPos) / 2;
            if (rows[mid] < row)
                insertPos = mid + 1;
            else
                end = mid;
        }
    }
    while (insertPos < end && rows[insertPos] < row)
        ++insertPos;
    if (insertPos < matrix->m_columns[column + 1] && rows[insertPos] == row)
        return matrix->m_elements + insertPos;

    // Not found in existing allocations
    matrix->m_flags |= SPARSE_MATRIX_STRUCTURE_MODIFIED;
    if(matrix->m_elementCount >= matrix->m_elementsSize) {
        // Needs to be reallocated to allow for another element.
        // Expand allocation by an additional block.
        if(matrix->m_elementsSize > INT_MAX - SPARSE_MATRIX_ELEMENT_BLOCK_SIZE) {
            matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
            return NULL;
        }
        int capacity = matrix->m_elementsSize + SPARSE_MATRIX_ELEMENT_BLOCK_SIZE;
        if((size_t)capacity > SIZE_MAX / (2*sizeof(double))) {
            matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
            return NULL;
        }
        int *rows = malloc((size_t)capacity * sizeof(int));
        double *values = malloc((size_t)capacity * ((matrix->m_windingPrecision?2:1)*sizeof(double)));
        if(!rows || !values) {
            free(rows); free(values);
            matrix->m_factorInfo = SPARSE_MATRIX_ALLOCATION_FAILED;
            return NULL;
        }
        if(matrix->m_elementCount) {
            memcpy(rows, matrix->m_rowIndices, (size_t)matrix->m_elementCount * sizeof(int));
            memcpy(values, matrix->m_elements, (size_t)matrix->m_elementCount * sizeof(double));
            if(matrix->m_windingPrecision) memcpy(values + capacity, matrix->m_elements + matrix->m_elementsSize, (size_t)matrix->m_elementCount * sizeof(double));
        }
        free(matrix->m_rowIndices); free(matrix->m_elements);
        matrix->m_rowIndices = rows; matrix->m_elements = values;
        matrix->m_elementsSize = capacity;
    }
    // Append in position which preserves ordering.
    for(int i = matrix->m_elementCount; i > insertPos; --i) {
        matrix->m_rowIndices[i] = matrix->m_rowIndices[i - 1];
        matrix->m_elements[i] = matrix->m_elements[i - 1];
        if(matrix->m_windingPrecision) (matrix->m_elements + matrix->m_elementsSize)[i] = (matrix->m_elements + matrix->m_elementsSize)[i-1];
    }
    matrix->m_rowIndices[insertPos] = row;
    matrix->m_elements[insertPos] = 0;
    if(matrix->m_windingPrecision) (matrix->m_elements + matrix->m_elementsSize)[insertPos] = 0;
    // Offset all columns after the modified index
    for(int i = column + 1; i < matrix->m_size + 1; ++i) {
        ++matrix->m_columns[i];
    }
    ++matrix->m_elementCount;
    return matrix->m_elements + insertPos;
}

void sparsematrix_set(sparsematrix_t *matrix, int row, int column, double value) {
    double *slot = sparsematrix_ptr(matrix, row, column);
    if(!slot) return;
    *slot = value;
    if(matrix->m_windingPrecision) slot[matrix->m_elementsSize]=0;
    matrix->m_factorInfo = 0;
    matrix->m_flags |= SPARSE_MATRIX_REFACTORIZE;
}

void sparsematrix_add(sparsematrix_t *matrix, int row, int column, double value) {
    double *slot = sparsematrix_ptr(matrix, row, column);
    if(!slot) return;
    if(matrix->m_windingPrecision) tail_add(slot,slot+matrix->m_elementsSize,1,value);
    else *slot += value;
    matrix->m_factorInfo = 0;
    matrix->m_flags |= SPARSE_MATRIX_REFACTORIZE;
}

void sparsematrix_form_logical_a(sparsematrix_t *matrix) {
    PG_TRACE("[SparseMatrix::formLogicalA] entering");
    sparsematrix_free_logical(matrix);
    matrix->m_Astore.nnz = matrix->m_elementCount;
    matrix->m_Astore.nzval = matrix->m_elements;
    matrix->m_Astore.rowind = matrix->m_rowIndices;
    matrix->m_flags &= ~SPARSE_MATRIX_STRUCTURE_MODIFIED;
    matrix->m_flags |= SPARSE_MATRIX_REFACTORIZE;
    matrix->m_opts.Fact = DOFACT;
    PG_TRACE("[SparseMatrix::formLogicalA] returning");
}

SuperMatrix *sparsematrix_supermatrix(sparsematrix_t *matrix) {
    if(matrix->m_flags & SPARSE_MATRIX_STRUCTURE_MODIFIED)
        WWPG_PROFILE_VOID(matrix->m_profile, WWPG_MATERIALIZE, sparsematrix_form_logical_a(matrix));
    return &matrix->m_A;
}

void sparsematrix_same_pattern(sparsematrix_t *matrix, int value) {
    matrix->m_opts.Fact = value ? SamePattern_SameRowPerm : DOFACT;
}

// Negative values distinguish guard failures from SuperLU's positive INFO.
static int permutation_valid(sparsematrix_t *matrix, const int *permutation) {
    if(!permutation || !matrix->m_permutationSeen) return 0;
    memset(matrix->m_permutationSeen, 0, matrix->m_size);
    for(int i = 0; i < matrix->m_size; ++i) {
        int value = permutation[i];
        if(value < 0 || value >= matrix->m_size || matrix->m_permutationSeen[value]) return 0;
        matrix->m_permutationSeen[value] = 1;
    }
    return 1;
}

static int factor_failed(sparsematrix_t *matrix, int info) {
    matrix->m_factorInfo = info;
    matrix->m_flags |= SPARSE_MATRIX_REFACTORIZE;
    sparsematrix_free_logical(matrix);
    return info;
}

int sparsematrix_factorize(sparsematrix_t *matrix) {
    if(matrix->m_factorInfo) return matrix->m_factorInfo;
    if(matrix->m_flags & SPARSE_MATRIX_STRUCTURE_MODIFIED)
        WWPG_PROFILE_VOID(matrix->m_profile,WWPG_MATERIALIZE,sparsematrix_form_logical_a(matrix));
    int info=wwpg_klu_factor(matrix);
    if(info) return factor_failed(matrix,info);
    matrix->m_flags &= ~SPARSE_MATRIX_REFACTORIZE;
    return 0;
}

int sparsematrix_solve(sparsematrix_t *matrix, SuperMatrix *B) {
    if(matrix->m_factorInfo) return matrix->m_factorInfo;
    if(matrix->m_flags & SPARSE_MATRIX_REFACTORIZE) {
        int info=WWPG_PROFILE_VALUE(matrix->m_profile,WWPG_FACTORIZATION,int,sparsematrix_factorize(matrix));
        if(info) return info;
    }
    int info=WWPG_PROFILE_VALUE(matrix->m_profile,WWPG_TRIANGULAR_SOLVE,int,wwpg_klu_solve(matrix,B));
    return info ? factor_failed(matrix,info) : 0;
}

/*
std::string SparseMatrix::printMatrix() {
    std::string output = "";
    for(int r = 0; r < m_size; ++r) {
        std::string line = "";
        for(int c = 0; c < m_size; ++c) {
            line += std::format("{:+010.3e} ", get(r, c));
        }
        output += line;
        output += "\n";
    }
    std::cerr << output;
    return output;
}
*/
