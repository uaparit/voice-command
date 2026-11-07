// Signal tones through the speaker; silent without a speaker (Round 2).
// Persist budget: one bool (tones on/off).

#include "sound.h"

#define PERSIST_KEY_TONES 1
#define VOLUME 80

#if defined(PBL_SPEAKER)
#define NOTE(midi, ms) {(midi), SpeakerWaveformSine, (ms), 0, 0}
#define PAUSE(ms) {0, SpeakerWaveformSine, (ms), 0, 0}

static const SpeakerNote s_short[] = {NOTE(84, 80)};
static const SpeakerNote s_success[] = {NOTE(84, 80), PAUSE(70), NOTE(88, 80)};
static const SpeakerNote s_sent[] = {NOTE(84, 80), PAUSE(70), NOTE(88, 80), PAUSE(70), NOTE(91, 80)};
static const SpeakerNote s_error[] = {{67, SpeakerWaveformSquare, 600, 0, 0}};
#endif

static bool s_enabled;

void sound_init(void) {
  s_enabled = persist_exists(PERSIST_KEY_TONES) ? persist_read_bool(PERSIST_KEY_TONES) : true;
}

void sound_deinit(void) {
#if defined(PBL_SPEAKER)
  speaker_stop();
#endif
}

void sound_set_enabled(bool enabled) {
  if (enabled != s_enabled) {
    s_enabled = enabled;
    persist_write_bool(PERSIST_KEY_TONES, enabled);
  }
}

// Silent without a speaker (gabbro); the vibrations stay
void sound_play(SbSound sound) {
#if defined(PBL_SPEAKER)
  if (!s_enabled || quiet_time_is_active()) {
    return;
  }
  bool ok;
  switch (sound) {
    case SbSoundSuccess: ok = speaker_play_notes(s_success, ARRAY_LENGTH(s_success), VOLUME); break;
    case SbSoundSent:    ok = speaker_play_notes(s_sent, ARRAY_LENGTH(s_sent), VOLUME); break;
    case SbSoundError:   ok = speaker_play_notes(s_error, ARRAY_LENGTH(s_error), VOLUME); break;
    default:             ok = speaker_play_notes(s_short, ARRAY_LENGTH(s_short), VOLUME); break;
  }
  if (!ok) {
    APP_LOG(APP_LOG_LEVEL_WARNING, "Tone %d not played", (int)sound);
  }
#else
  (void)sound;
#endif
}
