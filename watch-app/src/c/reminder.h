// Reminders on the watch (reminder.c).

#pragma once
#include <pebble.h>

// After view_init/voice_init: rings if the app was started by a wakeup
void reminder_init(void);
void reminder_deinit(void);

// From the settings; both off is treated as vibration on
void reminder_set_signals(bool tone, bool vibe);

// Sync from the phone: first begin, then add per reminder
void reminder_sync_begin(void);
void reminder_sync_add(int32_t id, time_t at, const char *text);

void reminder_stopped_on_phone(int32_t id);

// Ringing reminder shown: Select does nothing then
bool reminder_showing(void);

// Back on a reminder (ringing or done): acknowledge and leave the app
bool reminder_back(void);

// Cancel a pending auto-close, e.g. when the user starts a new command
void reminder_cancel_close(void);
