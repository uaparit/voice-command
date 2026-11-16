// Reminders on the watch: the sync from the phone sets one wakeup per reminder.
// At that time the app starts, aborts whatever is running, shows the text (Up/Down scroll)
// and rings 3x short with a 3 s pause, at most 60 s. Back stops it and tells
// the phone; if the phone stops it or it was deleted there, the watch stops too.
// Without a speaker always vibration.
// Persist budget: two bools plus MAX_REMINDERS values of 256 bytes each (2 KB together).

#include "reminder.h"
#include "comm.h"
#include "view.h"
#include "voice.h"

#define PERSIST_KEY_TONE 6
#define PERSIST_KEY_VIBE 7
#define PERSIST_KEY_FIRST 10
#define MAX_REMINDERS 8
#define TEXT_LEN 252  // with the id exactly PERSIST_DATA_MAX_LENGTH
#define RING_MS 60000
#define PULSE_MS 150
#define CYCLE_MS (5 * PULSE_MS + 3000)
#define SEND_RETRY_MS 1000
#define SEND_TRIES 60
#define CLOSE_MS 1500  // after Back: show "done" briefly, let the ack reach the phone, then leave

typedef struct {
  int32_t id;
  char text[TEXT_LEN];
} SbReminder;

static const uint32_t s_pulses[] = {PULSE_MS, PULSE_MS, PULSE_MS, PULSE_MS, PULSE_MS};

#if defined(PBL_SPEAKER)
#define BEEP {88, SpeakerWaveformSquare, PULSE_MS, 0, 0}
#define GAP {0, SpeakerWaveformSine, PULSE_MS, 0, 0}
static const SpeakerNote s_beeps[] = {BEEP, GAP, BEEP, GAP, BEEP};
#endif

static int s_synced;
static bool s_tone = true;
static bool s_vibe = true;
static int32_t s_active_id;
static int32_t s_send_id;     // to send to PKJS; negative: stop, positive: query
static int s_cycles_left;
static int s_send_tries;
static AppTimer *s_ring_timer;
static AppTimer *s_send_timer;
static AppTimer *s_close_timer;
static SbReminder s_current;

static void prv_cancel_close(void) {
  if (s_close_timer) {
    app_timer_cancel(s_close_timer);
    s_close_timer = NULL;
  }
}

static void prv_ring_cycle(void *context) {
  s_ring_timer = NULL;
  if (s_cycles_left-- <= 0) {
    return;
  }
  // Like an alarm clock: also in quiet time. Without a speaker always vibration
#if defined(PBL_SPEAKER)
  bool vibe = s_vibe || !s_tone;
#else
  bool vibe = true;
#endif
  if (vibe) {
    VibePattern pattern = {.durations = s_pulses, .num_segments = ARRAY_LENGTH(s_pulses)};
    vibes_enqueue_custom_pattern(pattern);
  }
#if defined(PBL_SPEAKER)
  if (s_tone) {
    speaker_play_notes(s_beeps, ARRAY_LENGTH(s_beeps), 100);
  }
#endif
  s_ring_timer = app_timer_register(CYCLE_MS, prv_ring_cycle, NULL);
}

static void prv_stop_ringing(void) {
  if (s_ring_timer) {
    app_timer_cancel(s_ring_timer);
    s_ring_timer = NULL;
  }
  s_cycles_left = 0;
  vibes_cancel();
#if defined(PBL_SPEAKER)
  speaker_stop();
#endif
}

static void prv_sent(bool delivered) {
  if (delivered) {
    s_send_id = 0;
  }
}

// Send only once PKJS is ready; until then and after errors retry every second
static void prv_send(void *context) {
  s_send_timer = NULL;
  if (s_send_id == 0 || s_send_tries-- <= 0) {
    return;
  }
  if (comm_phone_ready()) {
    comm_send_reminder(s_send_id, prv_sent);
  }
  s_send_timer = app_timer_register(SEND_RETRY_MS, prv_send, NULL);
}

static void prv_queue_send(int32_t value) {
  s_send_id = value;
  s_send_tries = SEND_TRIES;
  if (!s_send_timer) {
    prv_send(NULL);
  }
}

static bool prv_load(int32_t id, SbReminder *out) {
  for (int i = 0; i < MAX_REMINDERS; i++) {
    if (persist_read_data(PERSIST_KEY_FIRST + i, out, sizeof(*out)) == (int)sizeof(*out) && out->id == id) {
      return true;
    }
  }
  return false;
}

static void prv_ring(int32_t id) {
  prv_cancel_close();
  if (!prv_load(id, &s_current)) {
    s_current.text[0] = '\0';
  }
  s_active_id = id;
  voice_abort();
  view_set_quit_asking(false);
  view_show(SbViewReminder, s_current.text);
  prv_stop_ringing();
  s_cycles_left = RING_MS / CYCLE_MS + 1;
  prv_ring_cycle(NULL);
  prv_queue_send(id);
}

static void prv_wakeup(WakeupId wakeup_id, int32_t cookie) {
  prv_ring(cookie);
}

void reminder_init(void) {
  s_tone = !persist_exists(PERSIST_KEY_TONE) || persist_read_bool(PERSIST_KEY_TONE);
  s_vibe = !persist_exists(PERSIST_KEY_VIBE) || persist_read_bool(PERSIST_KEY_VIBE);
  wakeup_service_subscribe(prv_wakeup);
  if (launch_reason() == APP_LAUNCH_WAKEUP) {
    WakeupId wakeup_id;
    int32_t cookie;
    if (wakeup_get_launch_event(&wakeup_id, &cookie)) {
      prv_ring(cookie);
    }
  }
}

void reminder_deinit(void) {
  prv_stop_ringing();
  prv_cancel_close();
  if (s_send_timer) {
    app_timer_cancel(s_send_timer);
    s_send_timer = NULL;
  }
}

void reminder_set_signals(bool tone, bool vibe) {
  if (tone != s_tone || !persist_exists(PERSIST_KEY_TONE)) {
    s_tone = tone;
    persist_write_bool(PERSIST_KEY_TONE, tone);
  }
  if (vibe != s_vibe || !persist_exists(PERSIST_KEY_VIBE)) {
    s_vibe = vibe;
    persist_write_bool(PERSIST_KEY_VIBE, vibe);
  }
}

void reminder_sync_begin(void) {
  wakeup_cancel_all();
  for (int i = 0; i < MAX_REMINDERS; i++) {
    persist_delete(PERSIST_KEY_FIRST + i);
  }
  s_synced = 0;
}

void reminder_sync_add(int32_t id, time_t at, const char *text) {
  if (s_synced >= MAX_REMINDERS || id <= 0) {
    return;
  }
  // Fails e.g. for two reminders in the same minute (E_RANGE): that one rings only on the phone
  WakeupId wakeup = wakeup_schedule(at, id, false);
  if (wakeup < 0) {
    APP_LOG(APP_LOG_LEVEL_WARNING, "Wakeup %d: %d", (int)id, (int)wakeup);
    return;
  }
  SbReminder r = {.id = id};
  strncpy(r.text, text, TEXT_LEN - 1);
  r.text[TEXT_LEN - 1] = '\0';
  if (persist_write_data(PERSIST_KEY_FIRST + s_synced, &r, sizeof(r)) < 0) {
    APP_LOG(APP_LOG_LEVEL_WARNING, "Reminder not saved");
  }
  s_synced++;
}

void reminder_stopped_on_phone(int32_t id) {
  if (id != s_active_id) {
    return;
  }
  prv_stop_ringing();
  s_active_id = 0;
  s_send_id = 0;
  if (view_state() == SbViewReminder) {
    view_show(SbViewReminderDone, s_current.text);
  }
}

bool reminder_showing(void) {
  return view_state() == SbViewReminder;
}

static void prv_close(void *context) {
  s_close_timer = NULL;
  window_stack_pop(true);  // back to the watchface, not to the start screen
}

void reminder_cancel_close(void) {
  prv_cancel_close();
}

bool reminder_back(void) {
  SbViewState state = view_state();
  if (state != SbViewReminder && state != SbViewReminderDone) {
    return false;
  }
  prv_stop_ringing();
  if (s_active_id) {
    prv_queue_send(-s_active_id);  // tell the phone it was acknowledged here
    s_active_id = 0;
  }
  if (state == SbViewReminder) {
    // First Back: acknowledge, show it briefly, then leave the app (the user
    // rarely keeps using Voice Command right after a reminder)
    view_show(SbViewReminderDone, s_current.text);
    if (!s_close_timer) {
      s_close_timer = app_timer_register(CLOSE_MS, prv_close, NULL);
    }
  } else {
    prv_close(NULL);  // already acknowledged: a second Back leaves at once
  }
  return true;
}
