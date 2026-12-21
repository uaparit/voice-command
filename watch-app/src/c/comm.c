// AppMessage between watch and PKJS: receives settings, results, previews,
// notices and reminders and sends confirm, hang up, stop, discard,
// dictation and reminder queries.

#include "comm.h"
#include "doubletap.h"
#include "lang.h"
#include "reminder.h"
#include "sound.h"
#include "view.h"
#include "voice.h"

// Preview: Result (1024) + ConfirmId (32) + Head (48) + Kind (4): 1 + 4 * 7 + 1108 = 1137
#define INBOX_SIZE 1140
#define OUTBOX_SIZE 264  // Dictated: 1 + 7 + 256

static bool s_phone_ready;
static SbCommSentHandler s_after_send;

static void prv_after_send(bool delivered) {
  SbCommSentHandler handler = s_after_send;
  s_after_send = NULL;
  if (handler) {
    handler(delivered);
  }
}

static void prv_inbox_received(DictionaryIterator *iter, void *context) {
  Tuple *t = dict_find(iter, MESSAGE_KEY_Tones);
  if (t) {
    sound_set_enabled(t->value->int32 != 0);
    Tuple *dictation = dict_find(iter, MESSAGE_KEY_Dictation);
    if (dictation) {
      voice_set_dictation(dictation->value->int32 != 0);
    }
    Tuple *touch = dict_find(iter, MESSAGE_KEY_Touch);
    if (touch) {
      doubletap_set_enabled(touch->value->int32 != 0);
      view_refresh();
    }
    Tuple *german = dict_find(iter, MESSAGE_KEY_German);
    if (german) {
      lang_set_de(german->value->int32 != 0);
      view_refresh();
    }
    Tuple *tone = dict_find(iter, MESSAGE_KEY_ReminderTone);
    Tuple *vibe = dict_find(iter, MESSAGE_KEY_ReminderVibe);
    if (tone && vibe) {
      reminder_set_signals(tone->value->int32 != 0, vibe->value->int32 != 0);
    }
    Tuple *hints = dict_find(iter, MESSAGE_KEY_Hints);
    if (hints) {
      view_set_hints(hints->value->int32 != 0);
    }
    Tuple *ask_quit = dict_find(iter, MESSAGE_KEY_AskQuit);
    if (ask_quit) {
      view_set_ask_quit(ask_quit->value->int32 != 0);
    }
    Tuple *two_step = dict_find(iter, MESSAGE_KEY_TwoStep);
    if (two_step) {
      voice_set_two_step(two_step->value->int32 != 0);
    }
    if (!s_phone_ready) {
      s_phone_ready = true;
      sound_play(SbSoundShort);
    }
    return;
  }
  Tuple *target = dict_find(iter, MESSAGE_KEY_TargetId);
  if (target) {
    Tuple *kind = dict_find(iter, MESSAGE_KEY_Kind);
    Tuple *head = dict_find(iter, MESSAGE_KEY_Head);
    voice_on_target(kind ? (SbMessageKind)kind->value->int32 : SbMessageSms,
                    head && head->type == TUPLE_CSTRING ? head->value->cstring : "");
    return;
  }
  t = dict_find(iter, MESSAGE_KEY_Result);
  Tuple *confirm = dict_find(iter, MESSAGE_KEY_ConfirmId);
  if (t && t->type == TUPLE_CSTRING && confirm && confirm->type == TUPLE_CSTRING) {
    Tuple *kind = dict_find(iter, MESSAGE_KEY_Kind);
    Tuple *head = dict_find(iter, MESSAGE_KEY_Head);
    voice_on_confirm_request(kind ? (SbMessageKind)kind->value->int32 : SbMessageSms,
                             head && head->type == TUPLE_CSTRING ? head->value->cstring : "",
                             t->value->cstring, confirm->value->cstring);
    return;
  }
  if (t && t->type == TUPLE_CSTRING) {
    Tuple *reply = dict_find(iter, MESSAGE_KEY_Reply);
    Tuple *failed = dict_find(iter, MESSAGE_KEY_ReplyFailed);
    Tuple *call = dict_find(iter, MESSAGE_KEY_Call);
    voice_on_result(t->value->cstring,
                    reply && reply->type == TUPLE_CSTRING ? reply->value->cstring : NULL,
                    failed && failed->value->int32 != 0,
                    call ? (SbCallAction)call->value->int32 : SbCallNone);
    return;
  }
  t = dict_find(iter, MESSAGE_KEY_Error);
  if (t && t->type == TUPLE_CSTRING) {
    voice_on_error(t->value->cstring);
    return;
  }
  if (dict_find(iter, MESSAGE_KEY_ReminderSync)) {
    reminder_sync_begin();
    return;
  }
  t = dict_find(iter, MESSAGE_KEY_ReminderId);
  if (t) {
    Tuple *at = dict_find(iter, MESSAGE_KEY_ReminderAt);
    Tuple *text = dict_find(iter, MESSAGE_KEY_ReminderText);
    if (at && text && text->type == TUPLE_CSTRING) {
      reminder_sync_add(t->value->int32, (time_t)at->value->int32, text->value->cstring);
    }
    return;
  }
  t = dict_find(iter, MESSAGE_KEY_ReminderStop);
  if (t) {
    reminder_stopped_on_phone(t->value->int32);
    return;
  }
  t = dict_find(iter, MESSAGE_KEY_Notice);
  if (t && t->type == TUPLE_CSTRING) {
    voice_on_notice(t->value->cstring);
  }
}

static void prv_inbox_dropped(AppMessageResult reason, void *context) {
  APP_LOG(APP_LOG_LEVEL_WARNING, "Message dropped: %d", (int)reason);
}

static void prv_outbox_sent(DictionaryIterator *iter, void *context) {
  prv_after_send(true);
}

static void prv_outbox_failed(DictionaryIterator *iter, AppMessageResult reason, void *context) {
  APP_LOG(APP_LOG_LEVEL_WARNING, "Send failed: %d", (int)reason);
  prv_after_send(false);
}

bool comm_send_stage(int stage) {
  DictionaryIterator *iter;
  if (app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_int32(iter, MESSAGE_KEY_Stage, stage);
  return app_message_outbox_send() == APP_MSG_OK;
}

bool comm_send_confirm(const char *confirm_id) {
  DictionaryIterator *iter;
  if (app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_cstring(iter, MESSAGE_KEY_Confirm, confirm_id);
  return app_message_outbox_send() == APP_MSG_OK;
}

bool comm_send_hangup(void) {
  DictionaryIterator *iter;
  if (app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_uint8(iter, MESSAGE_KEY_Hangup, 1);
  return app_message_outbox_send() == APP_MSG_OK;
}

bool comm_send_stop_ring(void) {
  DictionaryIterator *iter;
  if (app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_uint8(iter, MESSAGE_KEY_StopRing, 1);
  return app_message_outbox_send() == APP_MSG_OK;
}

bool comm_send_discard(SbCommSentHandler done) {
  DictionaryIterator *iter;
  if (app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_uint8(iter, MESSAGE_KEY_Discard, 1);
  if (app_message_outbox_send() != APP_MSG_OK) {
    return false;
  }
  s_after_send = done;
  return true;
}

bool comm_send_dictated(const char *text, SbCommSentHandler done) {
  DictionaryIterator *iter;
  if (app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_cstring(iter, MESSAGE_KEY_Dictated, text);
  if (app_message_outbox_send() != APP_MSG_OK) {
    return false;
  }
  s_after_send = done;
  return true;
}

bool comm_send_reminder(int32_t value, SbCommSentHandler done) {
  DictionaryIterator *iter;
  if (s_after_send || app_message_outbox_begin(&iter) != APP_MSG_OK) {
    return false;
  }
  dict_write_int32(iter, MESSAGE_KEY_Reminder, value);
  if (app_message_outbox_send() != APP_MSG_OK) {
    return false;
  }
  s_after_send = done;
  return true;
}

bool comm_phone_ready(void) {
  return s_phone_ready;
}

void comm_init(void) {
  app_message_register_inbox_received(prv_inbox_received);
  app_message_register_inbox_dropped(prv_inbox_dropped);
  app_message_register_outbox_sent(prv_outbox_sent);
  app_message_register_outbox_failed(prv_outbox_failed);
  app_message_open(INBOX_SIZE, OUTBOX_SIZE);
}

void comm_deinit(void) {
  app_message_deregister_callbacks();
}
