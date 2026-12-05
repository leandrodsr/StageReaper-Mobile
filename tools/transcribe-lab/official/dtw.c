#include <stdlib.h>
#include <float.h>
/* DTW com passos (1,1),(1,0),(0,1) e penalidade nas não diagonais; devolve caminho (i,j) de trás pra frente. */
int dtw(const float* C, int n, int m, float pen, int* pi, int* pj) {
    float* D = malloc(sizeof(float) * (size_t)n * m); unsigned char* B = malloc((size_t)n * m);
    for (int i = 0; i < n; i++) for (int j = 0; j < m; j++) {
        float c = C[(size_t)i * m + j], best; unsigned char b = 0;
        if (i == 0 && j == 0) { D[0] = c; B[0] = 0; continue; }
        best = FLT_MAX;
        if (i > 0 && j > 0 && D[(size_t)(i-1)*m + j-1] < best) { best = D[(size_t)(i-1)*m + j-1]; b = 0; }
        if (i > 0 && D[(size_t)(i-1)*m + j] + pen < best) { best = D[(size_t)(i-1)*m + j] + pen; b = 1; }
        if (j > 0 && D[(size_t)i*m + j-1] + pen < best) { best = D[(size_t)i*m + j-1] + pen; b = 2; }
        D[(size_t)i*m + j] = best + c; B[(size_t)i*m + j] = b;
    }
    int i = n - 1, j = m - 1, k = 0;
    while (1) { pi[k] = i; pj[k] = j; k++; if (i == 0 && j == 0) break;
        unsigned char b = B[(size_t)i*m + j]; if (b == 0) { i--; j--; } else if (b == 1) i--; else j--; }
    free(D); free(B); return k;
}
