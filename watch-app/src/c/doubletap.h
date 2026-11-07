// Touch control (doubletap.c).

#pragma once
#include <pebble.h>

typedef void (*SbDoubleTapHandler)(void);
typedef void (*SbDragHandler)(int16_t dy);

void doubletap_init(SbDoubleTapHandler handler, SbDragHandler drag);
void doubletap_deinit(void);

void doubletap_set_enabled(bool enabled);
bool doubletap_enabled(void);
