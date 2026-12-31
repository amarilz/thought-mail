#include "recognize.h"
#include "tinyasr.h"
#include "tinylid.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static unsigned char *read_bytes(const char *path, size_t *size) {
    FILE *file = fopen(path, "rb");
    if (!file) return NULL;
    unsigned char *bytes = NULL;
    if (fseek(file, 0, SEEK_END) == 0) {
        long length = ftell(file);
        if (length > 0 && fseek(file, 0, SEEK_SET) == 0) {
            *size = length;
            bytes = malloc(*size);
            if (bytes && fread(bytes, 1, *size, file) != *size) {
                free(bytes);
                bytes = NULL;
            }
        }
    }
    fclose(file);
    return bytes;
}

static int language(const char *lid, const char *vad, const float *pcm, size_t count, char *code) {
    size_t size;
    unsigned char *data = read_bytes(lid, &size);
    if (!data) return 0;
    TinylidModel *model = tinylid_load(data, size);
    free(data);
    if (!model) return 0;
    tinylid_set_threads(model, 2);
    data = read_bytes(vad, &size);
    int ready = data && tinylid_set_vad(model, data, size) == 0;
    free(data);
    int detected = ready && tinylid_detect(model, pcm, count, "it,en", code, 16, NULL) == 1;
    tinylid_free(model);
    return detected;
}

char *thought_recognize(const char *model, const char *vad, const char *lid,
                        const float *pcm, size_t count) {
    char code[16];
    if (!count || !language(lid, vad, pcm, count, code)) return NULL;
    tinyasr_models *models = tinyasr_load_file(model, vad, NULL, 0);
    if (!models) return NULL;
    tinyasr_set_threads(models, 2);
    tinyasr_file *file = tinyasr_file_new(models, code, 0, NULL, 0);
    char *result = NULL;
    if (file) {
        tinyasr_file_push(file, pcm, count);
        tinyasr_file_finish(file);
        const char *chunk;
        size_t length = 0;
        while ((chunk = tinyasr_file_next(file))) {
            size_t size = strlen(chunk);
            char *next = realloc(result, length + size + 2);
            if (!next) {
                free(result);
                result = NULL;
                break;
            }
            result = next;
            memcpy(result + length, chunk, size);
            length += size;
            result[length++] = '\n';
            result[length] = 0;
        }
        tinyasr_file_free(file);
    }
    tinyasr_free(models);
    return result;
}
