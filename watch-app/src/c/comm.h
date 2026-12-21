// Messages to PKJS (comm.c).

#pragma once
#include <pebble.h>

void comm_init(void);

// comm_send_*: false if sending could not start
bool comm_send_confirm(const char *confirm_id);

bool comm_send_hangup(void);

bool comm_send_stop_ring(void);

// Tells PKJS the stage of the next recording: 0 single, 1 two-step target, 2 content
bool comm_send_stage(int stage);

typedef void (*SbCommSentHandler)(bool delivered);

bool comm_send_discard(SbCommSentHandler done);

bool comm_send_dictated(const char *text, SbCommSentHandler done);

// Reminder: query the id (positive) or stop it (negative)
bool comm_send_reminder(int32_t value, SbCommSentHandler done);

bool comm_phone_ready(void);
void comm_deinit(void);
