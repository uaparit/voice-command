// Animation after sending (sent.c).

#pragma once
#include <pebble.h>
#include "view.h"

void sent_start(Layer *layer, SbMessageKind kind);
void sent_stop(void);

// box: free area between banner and footer
void sent_draw(GContext *ctx, GRect box, int16_t screen_w, SbMessageKind kind);
