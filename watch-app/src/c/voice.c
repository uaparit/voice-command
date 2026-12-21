// Flow of a voice command: recording (microphone stream or Pebble dictation), waiting
// for the phone, preview with confirmation, result, call and find my phone.
// Persist budget: one bool (dictation).

#include "voice.h"
#include "comm.h"
#include "lang.h"
#include "sound.h"
#include "view.h"

#define MAX_RECORD_MS 30000
#define ANSWER_TIMEOUT_MS 40000  // server (15 s) + hello (3 s) + service (20 s)
#define CONFIRM_TIMEOUT_MS 55000 // the service discards after 60 s
#define CONFIRM_ID_LEN 32
#define RING_WINDOW_MS 60000
#define HANGUP_SHOW_MS 2000
#define SENT_SHOW_MS 6000
#define DISCARD_TRIES 3
#define DISCARD_RETRY_MS 300
#define DICTATED_TRIES 3
#define DICTATED_RETRY_MS 500
#define DICTATED_MAX 256
#define PERSIST_KEY_DICTATION 2
#define PERSIST_KEY_TWO_STEP 9

typedef enum {
  VoiceIdle,
  VoiceStarting,
  VoiceListening,
  VoiceDictating,
  VoiceRecognizing,
  VoiceConfirm,
  VoiceTargetConfirm,
  VoiceCall,
} VoiceState;

static VoiceState s_state;
static AppTimer *s_timer;
static char s_confirm_id[CONFIRM_ID_LEN];
static bool s_sending;
static bool s_hanging_up;
static bool s_ringing;
static bool s_discarding;
static int s_discard_tries;
static bool s_dictation;
static bool s_two_step;
static int s_phase;  // current recording: 0 single, 1 target, 2 content
static DictationSession *s_session;
static char s_dictated[DICTATED_MAX];
static int s_dictated_tries;

static void prv_cancel_timer(void) {
  if (s_timer) {
    app_timer_cancel(s_timer);
    s_timer = NULL;
  }
}

static void prv_pulse(void) {
  if (!quiet_time_is_active()) {
    vibes_short_pulse();
  }
}

static void prv_show_error(const char *message) {
  view_show(SbViewError, message);
  sound_play(SbSoundError);
}

static void prv_error(const char *message) {
  prv_cancel_timer();
  s_state = VoiceIdle;
  s_phase = 0;
  prv_show_error(message);
}

static void prv_answer_timeout(void *context) {
  s_timer = NULL;
  prv_error(L("Keine Antwort vom Handy.", "No answer from the phone."));
}

static void prv_await_answer(void) {
  s_state = VoiceRecognizing;
  s_sending = false;
  s_hanging_up = false;
  s_ringing = false;
  view_show(SbViewRecognizing, NULL);
  sound_play(SbSoundShort);
  s_timer = app_timer_register(ANSWER_TIMEOUT_MS, prv_answer_timeout, NULL);
}

static void prv_finish_recording(void) {
  prv_cancel_timer();
  mic_stream_to_phone_stop();
  prv_await_answer();
}

static void prv_confirm_timeout(void *context) {
  s_timer = NULL;
  s_state = VoiceIdle;
  s_phase = 0;
  view_show(SbViewCancelled, NULL);
}

static void prv_back_to_start(void *context) {
  s_timer = NULL;
  s_state = VoiceIdle;
  s_phase = 0;
  view_show(SbViewIdle, NULL);
}

static void prv_wait_for_answer(bool sent, SbViewState view) {
  if (!sent) {
    prv_error(L("Senden an das Handy fehlgeschlagen.", "Sending to the phone failed."));
    return;
  }
  s_state = VoiceRecognizing;
  view_show(view, NULL);
  s_timer = app_timer_register(ANSWER_TIMEOUT_MS, prv_answer_timeout, NULL);
}

static void prv_record_limit(void *context) {
  s_timer = NULL;
  prv_finish_recording();
}

static void prv_stream_started(void *context) {
  if (s_state != VoiceStarting) {
    return;
  }
  s_state = VoiceListening;
  view_show(SbViewListening, NULL);
  prv_pulse();
  sound_play(SbSoundShort);
  s_timer = app_timer_register(MAX_RECORD_MS, prv_record_limit, NULL);
}

static void prv_stream_stopped(MicStreamStopReason reason, void *context) {
  if (s_state != VoiceStarting && s_state != VoiceListening) {
    return;
  }
  switch (reason) {
    case MicStreamStopReasonPhone:
      prv_error(L("Das Handy hat abgelehnt. Mikrofon für Voice Command in der Pebble-App erlauben.",
                  "The phone refused. Allow the microphone for Voice Command in the Pebble app."));
      break;
    case MicStreamStopReasonFocusLost:
      prv_error(L("Abgebrochen (Benachrichtigung).", "Interrupted (notification)."));
      break;
    case MicStreamStopReasonInterrupted:
      prv_error(L("Mikrofon wurde vom System belegt.", "The system took the microphone."));
      break;
    default:
      prv_error(L("Aufnahme abgebrochen.", "Recording stopped."));
      break;
  }
}

static const char *prv_start_error(MicStreamStartResult result) {
  switch (result) {
    case MicStreamStartErrBusy:          return L("Mikrofon ist belegt.", "Microphone is busy.");
    case MicStreamStartErrNoMemory:      return L("Zu wenig Speicher.", "Not enough memory.");
    case MicStreamStartErrUnavailable:   return L("Diese Uhr hat kein Mikrofon.", "This watch has no microphone.");
    case MicStreamStartErrNotForeground: return L("App ist nicht im Vordergrund.", "App is not in the foreground.");
    default:                             return L("Aufnahme nicht möglich.", "Cannot record.");
  }
}

static void prv_send_discard(void *context);

// Stop the stream only once the phone knows about the discard, otherwise it processes the recording
static void prv_discard_sent(bool delivered) {
  if (!delivered && s_discard_tries < DISCARD_TRIES) {
    app_timer_register(DISCARD_RETRY_MS, prv_send_discard, NULL);
    return;
  }
  if (!delivered) {
    APP_LOG(APP_LOG_LEVEL_WARNING, "Discard did not reach the phone");
  }
  s_discarding = false;
  mic_stream_to_phone_stop();
}

static void prv_send_discard(void *context) {
  s_discard_tries++;
  if (!comm_send_discard(prv_discard_sent)) {
    prv_discard_sent(false);
  }
}

static void prv_discard(void) {
  prv_cancel_timer();
  bool streaming = s_state == VoiceListening;
  s_state = VoiceIdle;
  s_phase = 0;
  view_show(SbViewIdle, NULL);
  if (streaming) {
    s_discarding = true;
    s_discard_tries = 0;
    prv_send_discard(NULL);
  } else {
    // Hardly any sound: the phone discards it as too short
    mic_stream_to_phone_stop();
  }
}

static void prv_send_dictated(void *context);

static void prv_dictated_sent(bool delivered) {
  if (delivered || s_state != VoiceRecognizing) {
    return;
  }
  if (s_dictated_tries < DICTATED_TRIES) {
    app_timer_register(DICTATED_RETRY_MS, prv_send_dictated, NULL);
  } else {
    prv_error(L("Senden an das Handy fehlgeschlagen.", "Sending to the phone failed."));
  }
}

static void prv_send_dictated(void *context) {
  if (s_state != VoiceRecognizing) {
    return;
  }
  s_dictated_tries++;
  if (!comm_send_dictated(s_dictated, prv_dictated_sent)) {
    prv_dictated_sent(false);
  }
}

static const char *prv_dictation_error(DictationSessionStatus status) {
  switch (status) {
    case DictationSessionStatusFailureSystemAborted:
      return L("Diktat: zu viele Fehler.", "Dictation: too many errors.");
    case DictationSessionStatusFailureNoSpeechDetected:
      return L("Nichts verstanden.", "Nothing understood.");
    case DictationSessionStatusFailureConnectivityError:
      return L("Diktat: keine Verbindung.", "Dictation: no connection.");
    case DictationSessionStatusFailureDisabled:
      return L("Diktat ist in der Pebble-App abgeschaltet.", "Dictation is turned off in the Pebble app.");
    case DictationSessionStatusFailureRecognizerError:
      return L("Diktat: Erkennung fehlgeschlagen.", "Dictation: recognition failed.");
    default:
      return L("Diktat: interner Fehler.", "Dictation: internal error.");
  }
}

static void prv_dictated(DictationSession *session, DictationSessionStatus status, char *text, void *context) {
  if (s_state != VoiceDictating) {
    return;
  }
  APP_LOG(APP_LOG_LEVEL_INFO, "Dictation: %d", (int)status);
  if (status == DictationSessionStatusFailureTranscriptionRejected
      || status == DictationSessionStatusFailureTranscriptionRejectedWithError) {
    s_state = VoiceIdle;
    view_show(SbViewIdle, NULL);
  } else if (status != DictationSessionStatusSuccess) {
    prv_error(prv_dictation_error(status));
  } else if (!text || !text[0]) {
    prv_error(L("Nichts verstanden.", "Nothing understood."));
  } else {
    snprintf(s_dictated, sizeof(s_dictated), "%s", text);
    prv_await_answer();
    s_dictated_tries = 0;
    prv_send_dictated(NULL);
  }
}

static void prv_start_dictation(void) {
  if (!s_session) {
    s_session = dictation_session_create(DICTATED_MAX, prv_dictated, NULL);
    if (!s_session) {
      prv_show_error(L("Diktat wird von der Pebble-App nicht unterstützt.", "The Pebble app does not support dictation."));
      return;
    }
    dictation_session_enable_confirmation(s_session, false);
    dictation_session_enable_error_dialogs(s_session, false);
  }
  s_state = VoiceDictating;
  DictationSessionStatus status = dictation_session_start(s_session);
  if (status != DictationSessionStatusSuccess) {
    APP_LOG(APP_LOG_LEVEL_WARNING, "dictation_session_start: %d", (int)status);
    prv_error(prv_dictation_error(status));
  }
}

// phase: 0 single step, 1 two-step target, 2 two-step content. The phone routes by it.
static void prv_record(int phase) {
  prv_cancel_timer();
  if (s_discarding) {
    return;
  }
  if (!connection_service_peek_pebble_app_connection()) {
    prv_show_error(L("Keine Verbindung zum Handy.", "No connection to the phone."));
    return;
  }
  s_phase = phase;
  comm_send_stage(phase);
  if (s_dictation) {
    prv_start_dictation();
    return;
  }
  MicStreamStartResult result = mic_stream_to_phone_start((MicStreamHandlers){
    .started = prv_stream_started,
    .stopped = prv_stream_stopped,
  }, NULL);
  if (result != MicStreamStartOk) {
    APP_LOG(APP_LOG_LEVEL_WARNING, "mic_stream_to_phone_start: %d", (int)result);
    prv_show_error(prv_start_error(result));
    return;
  }
  s_state = VoiceStarting;
  view_show(SbViewConnecting, NULL);
}

static void prv_start(void) {
  prv_record(s_two_step ? 1 : 0);
}

static void prv_hangup(void) {
  prv_cancel_timer();
  s_hanging_up = true;
  prv_wait_for_answer(comm_send_hangup(), SbViewHangingUp);
}

static void prv_stop_ring(void) {
  prv_cancel_timer();
  s_hanging_up = true;
  prv_wait_for_answer(comm_send_stop_ring(), SbViewStopping);
}

// Back during a call: back to the start screen, the call keeps running on the phone
static void prv_leave_call(void) {
  prv_cancel_timer();
  s_state = VoiceIdle;
  s_hanging_up = false;
  s_ringing = false;
  view_show(SbViewIdle, NULL);
}

void voice_select(void) {
  switch (s_state) {
    case VoiceIdle:
      prv_start();
      break;
    case VoiceStarting:
      prv_discard();
      break;
    case VoiceListening:
      prv_finish_recording();
      break;
    case VoiceDictating:
      break;  // Double tap arrives here despite the dictation view
    case VoiceRecognizing:
      break;
    case VoiceConfirm:
      prv_cancel_timer();
      s_sending = true;
      prv_wait_for_answer(comm_send_confirm(s_confirm_id), SbViewSending);
      break;
    case VoiceTargetConfirm:
      prv_record(2);  // target accepted: now record the content
      break;
    case VoiceCall:
      if (!s_ringing) {
        prv_hangup();  // Select: hang up, then back to the start screen
      }
      break;
  }
}

bool voice_back(void) {
  if (s_state == VoiceStarting || s_state == VoiceListening) {
    prv_discard();
    return true;
  }
  if (s_state == VoiceIdle && view_state() != SbViewIdle) {
    prv_cancel_timer();
    view_show(SbViewIdle, NULL);
    return true;
  }
  if (s_state == VoiceCall) {
    if (s_ringing) {
      prv_stop_ring();  // find phone: Back stops the ringing
    } else {
      prv_leave_call();  // Back: back to the start screen without hanging up
    }
    return true;
  }
  if (s_state == VoiceTargetConfirm) {
    prv_record(1);  // Back: speak the target again
    return true;
  }
  if (s_state != VoiceConfirm) {
    return false;
  }
  if (s_phase != 0) {
    prv_record(s_phase);  // two-step: Back repeats this step (content / target)
    return true;
  }
  prv_cancel_timer();
  s_state = VoiceIdle;
  view_show(SbViewCancelled, NULL);
  return true;
}

void voice_on_confirm_request(SbMessageKind kind, const char *head, const char *text, const char *confirm_id) {
  if (s_state != VoiceRecognizing) {
    return;
  }
  prv_cancel_timer();
  snprintf(s_confirm_id, sizeof(s_confirm_id), "%s", confirm_id);
  s_state = VoiceConfirm;
  view_show_confirm(kind, head, text);
  if (s_phase != 0) {
    view_set_repeat_hint(true);  // two-step: Back repeats the content
  }
  prv_pulse();
  sound_play(SbSoundSuccess);
  s_timer = app_timer_register(CONFIRM_TIMEOUT_MS, prv_confirm_timeout, NULL);
}

void voice_on_target(SbMessageKind kind, const char *head) {
  if (s_state != VoiceRecognizing) {
    return;
  }
  prv_cancel_timer();
  s_state = VoiceTargetConfirm;
  view_show_target(kind, head);
  prv_pulse();
  sound_play(SbSoundSuccess);
  s_timer = app_timer_register(CONFIRM_TIMEOUT_MS, prv_confirm_timeout, NULL);
}

void voice_on_result(const char *text, const char *reply, bool reply_failed, SbCallAction call) {
  if (s_state != VoiceRecognizing) {
    return;
  }
  prv_cancel_timer();
  s_state = VoiceIdle;
  prv_pulse();
  if (call == SbCallHangup || call == SbRingStopped || call == SbCallGone || s_hanging_up) {
    bool ring = call == SbRingStopped || s_ringing;
    // SbCallGone: the other side already hung up or ringing is over, not an error
    if (reply_failed && call != SbCallGone) {
      prv_show_error(reply ? reply : ring ? L("Stoppen fehlgeschlagen.", "Stopping failed.")
                                          : L("Auflegen fehlgeschlagen.", "Hanging up failed."));
    } else {
      view_show(ring ? SbViewRingStopped : SbViewCallEnded, NULL);
      sound_play(SbSoundSuccess);
    }
    s_timer = app_timer_register(HANGUP_SHOW_MS, prv_back_to_start, NULL);
  } else if (s_sending && call != SbCallStarted) {
    view_show_result(SbViewSent, text, reply, reply_failed);
    if (reply_failed) {
      sound_play(SbSoundError);
    } else {
      sound_play(SbSoundSent);
      s_timer = app_timer_register(SENT_SHOW_MS, prv_back_to_start, NULL);
    }
  } else if (reply_failed) {
    view_show_result(SbViewResult, text, reply, true);
    sound_play(SbSoundError);
  } else if (call == SbRingStarted) {
    s_state = VoiceCall;
    s_ringing = true;
    view_show(SbViewRinging, reply);
    s_timer = app_timer_register(RING_WINDOW_MS, prv_back_to_start, NULL);
  } else if (call != SbCallStarted) {
    view_show_result(SbViewResult, text, reply, false);
    sound_play(SbSoundSuccess);
  } else {
    s_state = VoiceCall;
    view_show(SbViewCall, reply);
  }
}

void voice_on_error(const char *message) {
  if (s_state == VoiceRecognizing) {
    prv_error(message);
  }
}

void voice_abort(void) {
  switch (s_state) {
    case VoiceStarting:
    case VoiceListening:
      prv_discard();
      return;
    case VoiceDictating:
      // Idle first so a late dictation callback shows nothing
      s_state = VoiceIdle;
      dictation_session_stop(s_session);
      break;
    default:
      // Responses from the phone to anything running are ignored from now on; a call continues on the phone
      s_state = VoiceIdle;
      break;
  }
  prv_cancel_timer();
  s_sending = false;
  s_hanging_up = false;
  s_ringing = false;
  s_phase = 0;
}

void voice_on_notice(const char *message) {
  if (s_state == VoiceIdle && view_state() == SbViewIdle) {
    view_show(SbViewNotice, message);
    prv_pulse();
  }
}

void voice_set_dictation(bool enabled) {
  if (enabled != s_dictation) {
    s_dictation = enabled;
    persist_write_bool(PERSIST_KEY_DICTATION, enabled);
  }
}

void voice_set_two_step(bool enabled) {
  if (enabled != s_two_step) {
    s_two_step = enabled;
    persist_write_bool(PERSIST_KEY_TWO_STEP, enabled);
  }
}

void voice_init(void) {
  s_state = VoiceIdle;
  s_dictation = persist_read_bool(PERSIST_KEY_DICTATION);
  s_two_step = persist_read_bool(PERSIST_KEY_TWO_STEP);
  view_show(SbViewIdle, NULL);
}

void voice_deinit(void) {
  prv_cancel_timer();
  if (s_session) {
    dictation_session_destroy(s_session);
    s_session = NULL;
  }
  mic_stream_to_phone_stop();
}
