// Animation after sending: an envelope flies away and comes back small with a check mark;
// for reminders, notes and lists just a check mark.

#include "sent.h"

#define FLY_MS 1500
#define PAUSE_MS 1000
#define CHECK_MS 1000
#define ENVELOPE_W 50
#define ENVELOPE_H 34
#define SMALL_PERCENT 75
#define ENVELOPE_CHECK_PERCENT 60
#define SHEET_W 50
#define SHEET_H 50
#define SHEET_HEAD_H 14
#define PAD_W 42
#define PAD_H 50
#define PAD_FOLD 10
#define CHECK_STROKE 7
#define PERMILLE 1000

typedef enum {
  SbSentFly,
  SbSentPause,
  SbSentCheck,
} SbSentPhase;

static Animation *s_anim;
static AppTimer *s_timer;
static Layer *s_layer;
static SbSentPhase s_phase;
static int32_t s_t;

static void prv_run(uint32_t duration, AnimationCurve curve);

static void prv_update(Animation *animation, const AnimationProgress progress) {
  s_t = progress * PERMILLE / ANIMATION_NORMALIZED_MAX;
  layer_mark_dirty(s_layer);
}

static void prv_pause_done(void *context) {
  s_timer = NULL;
  s_phase = SbSentCheck;
  prv_run(CHECK_MS, AnimationCurveEaseOut);
}

static void prv_stopped(Animation *animation, bool finished, void *context) {
  s_anim = NULL;  // the system destroys the animation itself
  if (finished && s_phase == SbSentFly) {
    s_phase = SbSentPause;
    s_timer = app_timer_register(PAUSE_MS, prv_pause_done, NULL);
  }
}

static const AnimationImplementation IMPLEMENTATION = {.update = prv_update};

static void prv_run(uint32_t duration, AnimationCurve curve) {
  s_t = 0;
  s_anim = animation_create();
  if (!s_anim) {
    s_t = PERMILLE;
    return;
  }
  animation_set_duration(s_anim, duration);
  animation_set_curve(s_anim, curve);
  animation_set_implementation(s_anim, &IMPLEMENTATION);
  animation_set_handlers(s_anim, (AnimationHandlers){.stopped = prv_stopped}, NULL);
  animation_schedule(s_anim);
}

static bool prv_sends(SbMessageKind kind) {
  return kind == SbMessageSms || kind == SbMessageSignal;
}

void sent_start(Layer *layer, SbMessageKind kind) {
  sent_stop();
  s_layer = layer;
  if (!prv_sends(kind)) {
    s_phase = SbSentCheck;
    prv_run(CHECK_MS, AnimationCurveEaseOut);
  } else {
    s_phase = SbSentFly;
    prv_run(FLY_MS, AnimationCurveEaseIn);
  }
}

void sent_stop(void) {
  if (s_anim) {
    animation_unschedule(s_anim);
  }
  if (s_timer) {
    app_timer_cancel(s_timer);
    s_timer = NULL;
  }
}

static int16_t prv_lerp(int16_t a, int16_t b, int32_t t) {
  return a + (int32_t)(b - a) * t / PERMILLE;
}

static void prv_envelope(GContext *ctx, GPoint center, int percent) {
  int16_t w = ENVELOPE_W * percent / 100;
  int16_t h = ENVELOPE_H * percent / 100;
  GRect r = GRect(center.x - w / 2, center.y - h / 2, w, h);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, r, 2, GCornersAll);
  graphics_context_set_stroke_color(ctx, GColorBlack);
  graphics_context_set_stroke_width(ctx, 3);
  GPoint tip = GPoint(center.x, r.origin.y + h * 3 / 5);
  graphics_draw_line(ctx, GPoint(r.origin.x + 3, r.origin.y + 3), tip);
  graphics_draw_line(ctx, tip, GPoint(r.origin.x + w - 4, r.origin.y + 3));
  graphics_context_set_stroke_width(ctx, 1);
}

static void prv_sheet(GContext *ctx, GPoint center) {
  GRect r = GRect(center.x - SHEET_W / 2, center.y - SHEET_H / 2, SHEET_W, SHEET_H);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, r, 4, GCornersAll);
  graphics_context_set_fill_color(ctx, GColorRed);
  graphics_fill_rect(ctx, GRect(r.origin.x, r.origin.y, SHEET_W, SHEET_HEAD_H), 4, GCornersTop);
  graphics_context_set_fill_color(ctx, GColorDarkGray);
  for (int i = 1; i <= 2; i++) {
    graphics_fill_rect(ctx, GRect(r.origin.x + SHEET_W * i / 3 - 2, r.origin.y - 4, 4, 9), 1, GCornersAll);
  }
}

static void prv_notepad(GContext *ctx, GPoint center) {
  GRect r = GRect(center.x - PAD_W / 2, center.y - PAD_H / 2, PAD_W, PAD_H);
  graphics_context_set_fill_color(ctx, GColorWhite);
  graphics_fill_rect(ctx, r, 3, GCornersAll);
  GPathInfo fold = {3, (GPoint[]){
    {r.origin.x + PAD_W - PAD_FOLD, r.origin.y},
    {r.origin.x + PAD_W, r.origin.y + PAD_FOLD},
    {r.origin.x + PAD_W, r.origin.y},
  }};
  GPath *path = gpath_create(&fold);
  if (path) {
    graphics_context_set_fill_color(ctx, GColorBlack);
    gpath_draw_filled(ctx, path);
    gpath_destroy(path);
  }
  graphics_context_set_stroke_color(ctx, GColorLightGray);
  graphics_context_set_stroke_width(ctx, 1);
  for (int16_t y = r.origin.y + 14; y < r.origin.y + PAD_H - 6; y += 8) {
    graphics_draw_line(ctx, GPoint(r.origin.x + 6, y), GPoint(r.origin.x + PAD_W - 7, y));
  }
}

static void prv_check(GContext *ctx, GPoint center, int percent, int32_t t) {
  const int32_t split = PERMILLE / 3;
  GPoint a = GPoint(center.x - 14 * percent / 100, center.y + 2 * percent / 100);
  GPoint b = GPoint(center.x - 5 * percent / 100, center.y + 11 * percent / 100);
  GPoint c = GPoint(center.x + 15 * percent / 100, center.y - 11 * percent / 100);
  graphics_context_set_stroke_color(ctx, GColorIslamicGreen);
  graphics_context_set_stroke_width(ctx, percent < 100 ? CHECK_STROKE - 2 : CHECK_STROKE);
  int32_t t1 = t < split ? t * PERMILLE / split : PERMILLE;
  graphics_draw_line(ctx, a, GPoint(prv_lerp(a.x, b.x, t1), prv_lerp(a.y, b.y, t1)));
  if (t > split) {
    int32_t t2 = (t - split) * PERMILLE / (PERMILLE - split);
    graphics_draw_line(ctx, b, GPoint(prv_lerp(b.x, c.x, t2), prv_lerp(b.y, c.y, t2)));
  }
  graphics_context_set_stroke_width(ctx, 1);
}

void sent_draw(GContext *ctx, GRect box, int16_t screen_w, SbMessageKind kind) {
  GPoint center = grect_center_point(&box);
  if (kind == SbMessageReminder) {
    prv_sheet(ctx, center);
    prv_check(ctx, GPoint(center.x, center.y + SHEET_HEAD_H / 2), 100, s_t);
    return;
  }
  if (!prv_sends(kind)) {
    prv_notepad(ctx, center);
    prv_check(ctx, GPoint(center.x + 4, center.y + 4), 100, s_t);
    return;
  }
  switch (s_phase) {
    case SbSentFly:  // EaseIn: starts slowly, then faster and faster out to the right
      prv_envelope(ctx, GPoint(prv_lerp(center.x, screen_w + ENVELOPE_W / 2, s_t), center.y), 100);
      break;
    case SbSentPause:
      break;
    case SbSentCheck:
      prv_envelope(ctx, center, SMALL_PERCENT);
      prv_check(ctx, GPoint(center.x + ENVELOPE_W * SMALL_PERCENT / 200, center.y + ENVELOPE_H * SMALL_PERCENT / 200),
                ENVELOPE_CHECK_PERCENT, s_t);
      break;
  }
}
