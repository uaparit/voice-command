// Signal tones (sound.c).

#pragma once
#include <pebble.h>

typedef enum {
  SbSoundShort,
  SbSoundSuccess,
  SbSoundSent,
  SbSoundError,
} SbSound;

void sound_init(void);
void sound_deinit(void);

void sound_set_enabled(bool enabled);

void sound_play(SbSound sound);
