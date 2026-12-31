#include <stddef.h>

// UTF-8 JSON arrays, one per line. The caller frees the result.
char *thought_recognize(const char *model, const char *vad, const char *lid,
                        const float *pcm, size_t count);
