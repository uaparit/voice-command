// Display: colored title, text with a fitting font size, preview and reminder
// scrollable with a fixed head (recipient, time, list), footer with response or
// key hint. On round screens (Round 2) the lines follow the circle.
// Persist budget: one bool (key hints).

#include "view.h"
#include "doubletap.h"
#include "lang.h"
#include "sent.h"

#define PERSIST_KEY_HINTS 3
#define PERSIST_KEY_ASK_QUIT 8

#define SB_TEXT_LEN 1024  // Preview; the service rejects longer ones
#define SB_REPLY_LEN 128
#define SB_MARGIN 8
#define SB_TITLE_H PBL_IF_ROUND_ELSE(52, 40)
#define SB_TITLE_DROP PBL_IF_ROUND_ELSE(10, 0)  // round: title lower, where the circle is wider
#define SB_TITLE_W_ROUND 150
#define SB_REPLY_H 56
#define SB_HINT_FONT FONT_KEY_GOTHIC_18_BOLD
#define SB_REPLY_FONT FONT_KEY_GOTHIC_24_BOLD
#define SB_REPLY_PAD PBL_IF_ROUND_ELSE(18, 4)
#define SB_ROUND_SIDE 30
#define SB_ROUND_PREVIEW_BOTTOM 216  // below that the circle gets too narrow for fixed text
#define SB_FLOW_INSET 6
#define SB_HEAD_H 30
#define SB_HEAD_GAP 4

static Layer *s_layer;
static SbViewState s_state;
static char s_text[SB_TEXT_LEN];
static char s_reply[SB_REPLY_LEN];
static char s_head[48];
static bool s_reply_failed;
static SbMessageKind s_message_kind;
static bool s_quit_asking;
static bool s_hints = true;
static bool s_ask_quit = true;
static bool s_repeat_hint;  // confirm reached in two-step: Back repeats, not discards
static int16_t s_scroll;
static int16_t s_scroll_max;

static const char *const TEXT_FONTS[] = {
  FONT_KEY_GOTHIC_28_BOLD,
  FONT_KEY_GOTHIC_24_BOLD,
  FONT_KEY_GOTHIC_18_BOLD,
};

// Two-step target: shown big, so start larger than normal body text
static const char *const TARGET_FONTS[] = {
  FONT_KEY_BITHAM_42_BOLD,
  FONT_KEY_GOTHIC_28_BOLD,
  FONT_KEY_GOTHIC_24_BOLD,
};

typedef struct {
  const char *font;
  int16_t y;
} SbTitleFont;

#define PREVIEW_FONTS 2  // 28 and 24 pt

static const SbTitleFont TITLE_FONTS[] = {
  {FONT_KEY_GOTHIC_28_BOLD, 2},
  {FONT_KEY_GOTHIC_24_BOLD, 5},
  {FONT_KEY_GOTHIC_18_BOLD, 9},
};

static int prv_title_font(const char *title, int16_t width) {
  for (unsigned i = 0; i < ARRAY_LENGTH(TITLE_FONTS); i++) {
    GSize size = graphics_text_layout_get_content_size(
        title, fonts_get_system_font(TITLE_FONTS[i].font), GRect(0, 0, 1000, SB_TITLE_H),
        GTextOverflowModeWordWrap, GTextAlignmentCenter);
    if (size.w <= width) {
      return (int)i;
    }
  }
  return -1;
}

static const char *prv_title(void) {
  if (s_quit_asking) {
    return L("Beenden?", "Quit?");
  }
  switch (s_state) {
    case SbViewConnecting:  return L("Verbinde ...", "Connecting ...");
    case SbViewListening:   return L("Nehme auf", "Recording");
    case SbViewRecognizing: return L("Erkenne ...", "Recognizing ...");
    case SbViewResult:      return s_reply_failed ? L("Fehler", "Error") : L("Verstanden", "Got it");
    case SbViewError:       return L("Fehler", "Error");
    case SbViewNotice:      return L("Hinweis", "Notice");
    case SbViewTarget:
    case SbViewConfirm:
    case SbViewSending:
    case SbViewSent:
      switch (s_message_kind) {
        case SbMessageReminder: return L("Erinnerung", "Reminder");
        case SbMessageSignal:   return "Signal";
        case SbMessageNote:     return L("Notiz", "Note");
        case SbMessageList:     return L("Liste", "List");
        case SbMessageCall:     return L("Anrufen?", "Call?");
        default:                return "SMS";
      }
    case SbViewCancelled:   return L("Verworfen", "Discarded");
    case SbViewCall:        return L("Klingelt", "Calling");
    case SbViewHangingUp:   return L("Lege auf ...", "Hanging up ...");
    case SbViewCallEnded:   return L("Aufgelegt", "Hung up");
    case SbViewRinging:     return L("Suche Handy", "Find phone");
    case SbViewStopping:    return L("Stoppe ...", "Stopping ...");
    case SbViewRingStopped: return L("Gestoppt", "Stopped");
    case SbViewReminder:
    case SbViewReminderDone: return L("Erinnerung", "Reminder");
    default:                return "Voice Command";
  }
}

// One color per message kind, used for title + two-step target
static GColor prv_kind_color(SbMessageKind kind) {
  switch (kind) {
    case SbMessageSignal:   return GColorBlueMoon;
    case SbMessageReminder: return GColorCyan;
    case SbMessageNote:
    case SbMessageList:     return GColorVividViolet;
    case SbMessageCall:     return GColorVividCerulean;
    default:                return GColorYellow;  // SMS
  }
}

// Reserved: red = error, orange = notice, green = success
static GColor prv_title_color(void) {
  if (s_quit_asking) {
    return GColorLightGray;
  }
  switch (s_state) {
    case SbViewListening:    return GColorMagenta;
    case SbViewResult:
    case SbViewSent:         return s_reply_failed ? GColorRed : GColorGreen;
    case SbViewError:        return GColorRed;
    case SbViewNotice:       return GColorOrange;
    case SbViewCall:
    case SbViewRinging:      return GColorGreen;
    case SbViewCallEnded:
    case SbViewRingStopped:  return GColorLightGray;
    case SbViewReminder:     return GColorCyan;
    case SbViewReminderDone: return GColorLightGray;
    case SbViewCancelled:    return GColorLightGray;
    case SbViewTarget:
    case SbViewConfirm:
    case SbViewSending:      return prv_kind_color(s_message_kind);
    default:                 return GColorPictonBlue;
  }
}

// Dark title bars need white text
static bool prv_dark_title(GColor c) {
  return gcolor_equal(c, GColorBlueMoon) || gcolor_equal(c, GColorVividViolet)
      || gcolor_equal(c, GColorMagenta) || gcolor_equal(c, GColorRed);
}

static const char *prv_body(void) {
  bool tap = doubletap_enabled();
  if (s_quit_asking) {
    return L("Voice Command schließen?", "Close Voice Command?");
  }
  switch (s_state) {
    case SbViewIdle:
    case SbViewCancelled:
      return tap ? L("Select oder doppelt tippen, dann sprechen.", "Press Select or double tap, then speak.")
                 : L("Select, dann sprechen.", "Press Select, then speak.");
    case SbViewConnecting:  return L("Gleich geht's los.", "Starting ...");
    case SbViewListening:
      return tap ? L("Jetzt sprechen!\nDanach Select oder doppelt tippen.", "Speak now!\nThen Select or double tap.")
                 : L("Jetzt sprechen!\nDanach Select.", "Speak now!\nThen Select.");
    case SbViewRecognizing: return "";
    case SbViewSending:     return "";
    case SbViewHangingUp:   return "";
    case SbViewCallEnded:   return L("Anruf beendet", "Call ended");
    case SbViewStopping:    return "";
    case SbViewRingStopped: return L("Handy klingelt nicht mehr", "Phone stopped ringing");
    default:                return s_text;
  }
}

#if defined(PBL_ROUND)
static int16_t prv_isqrt(int32_t n) {
  int32_t x = 0;
  while ((x + 1) * (x + 1) <= n) {
    x++;
  }
  return (int16_t)x;
}

static int16_t prv_edge(GRect bounds, int16_t y) {
  int16_t r = bounds.size.w / 2;
  int16_t dy = y - bounds.size.h / 2;
  return dy >= r || dy <= -r ? r : r - prv_isqrt((int32_t)r * r - (int32_t)dy * dy);
}
#endif

// Round: lines follow the circle (only for text that does not scroll)
static GTextAttributes *s_flow;

static GSize prv_text_size(const char *text, GFont font, GRect box, GTextOverflowMode mode, GTextAlignment align,
                           bool flow) {
  return flow && s_flow ? graphics_text_layout_get_content_size_with_attributes(text, font, box, mode, align, s_flow)
                        : graphics_text_layout_get_content_size(text, font, box, mode, align);
}

static GFont prv_fit_font(const char *text, GRect box, const char *const *fonts, unsigned count,
                          GTextAlignment align, bool flow) {
  for (unsigned i = 0; i < count; i++) {
    GFont font = fonts_get_system_font(fonts[i]);
    GSize size = prv_text_size(text, font, GRect(box.origin.x, box.origin.y, box.size.w, 2000),
                               GTextOverflowModeWordWrap, align, flow);
    if (size.h <= box.size.h) {
      return font;
    }
  }
  return fonts_get_system_font(fonts[count - 1]);
}

// Call confirm: name big + number, laid out like the two-step target (no head bar)
static bool prv_call_confirm(void) {
  return !s_quit_asking && s_state == SbViewConfirm && s_message_kind == SbMessageCall;
}

// Preview and reminder stay large and scroll, everything else adjusts the font
static bool prv_preview(void) {
  return !s_quit_asking && !prv_call_confirm()
         && (s_state == SbViewConfirm || s_state == SbViewReminder || s_state == SbViewReminderDone);
}

static void prv_draw_call(GContext *ctx, GRect bounds, int16_t bottom) {
  int16_t side = PBL_IF_ROUND_ELSE(SB_ROUND_SIDE, SB_MARGIN);
  int16_t top = SB_TITLE_H + SB_MARGIN;
  int16_t numh = s_text[0] ? SB_HEAD_H : 0;  // number on its own line at the bottom
  GRect box = GRect(side, top, bounds.size.w - 2 * side, bottom - top - numh);
  GFont font = prv_fit_font(s_head, box, TARGET_FONTS, ARRAY_LENGTH(TARGET_FONTS), GTextAlignmentCenter, true);
  GSize size = prv_text_size(s_head, font, GRect(box.origin.x, box.origin.y, box.size.w, 4000),
                             GTextOverflowModeWordWrap, GTextAlignmentCenter, true);
  if (size.h < box.size.h) {
    box.origin.y += (box.size.h - size.h) / 2;
    box.size.h = s_flow ? bottom - numh - box.origin.y : size.h + 4;
  }
  graphics_context_set_text_color(ctx, GColorWhite);
  graphics_draw_text(ctx, s_head, font, box, GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, s_flow);
  if (numh) {
    graphics_draw_text(ctx, s_text, fonts_get_system_font(FONT_KEY_GOTHIC_24_BOLD),
                       GRect(side, bottom - numh, bounds.size.w - 2 * side, numh),
                       GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  }
}

static void prv_draw_body(GContext *ctx, GRect bounds, int16_t bottom) {
  if (prv_call_confirm()) {
    prv_draw_call(ctx, bounds, bottom);
    return;
  }
  const char *body = prv_body();
  bool preview = prv_preview();
  int16_t side = preview ? PBL_IF_ROUND_ELSE(SB_ROUND_SIDE, SB_MARGIN) : SB_MARGIN;
  int16_t top = SB_TITLE_H + (!preview ? SB_MARGIN : s_head[0] ? SB_HEAD_H + SB_HEAD_GAP : SB_HEAD_GAP);
  GTextAlignment align = preview ? GTextAlignmentLeft : GTextAlignmentCenter;
  GRect box = GRect(side, top, bounds.size.w - 2 * side, bottom - top);
  bool flow = !preview;
  const char *const *fonts = s_state == SbViewTarget ? TARGET_FONTS : TEXT_FONTS;
  unsigned font_count = s_state == SbViewTarget ? ARRAY_LENGTH(TARGET_FONTS)
                        : preview ? PREVIEW_FONTS : ARRAY_LENGTH(TEXT_FONTS);
  GFont font = prv_fit_font(body, box, fonts, font_count, align, flow);
  GSize size = prv_text_size(body, font, GRect(box.origin.x, box.origin.y, box.size.w, 4000),
                             GTextOverflowModeWordWrap, align, flow);
  graphics_context_set_text_color(ctx, GColorWhite);
  s_scroll_max = 0;
  if (preview) {
    if (size.h > box.size.h) {
      s_scroll_max = size.h - box.size.h + SB_MARGIN;
    }
    if (s_scroll > s_scroll_max) {
      s_scroll = s_scroll_max;
    }
    graphics_draw_text(ctx, body, font, GRect(box.origin.x, box.origin.y - s_scroll, box.size.w, size.h + SB_MARGIN),
                       GTextOverflowModeWordWrap, align, NULL);
    if (s_scroll_max == 0) {
      return;
    }
    int16_t thumb = box.size.h * box.size.h / (box.size.h + s_scroll_max);
    int16_t y = box.origin.y + (box.size.h - thumb) * s_scroll / s_scroll_max;
    graphics_context_set_fill_color(ctx, GColorLightGray);
    graphics_fill_rect(ctx, GRect(box.origin.x + box.size.w + 2, y, 3, thumb), 0, GCornerNone);
    return;
  }
  if (size.h < box.size.h) {
    box.origin.y += (box.size.h - size.h) / 2;
    // Round: line width depends on the height, so leave room down to the edge
    box.size.h = s_flow ? bottom - box.origin.y : size.h + 4;
  }
  graphics_draw_text(ctx, body, font, box, GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, s_flow);
}

static void prv_draw_head(GContext *ctx, GRect bounds) {
  int16_t side = PBL_IF_ROUND_ELSE(SB_ROUND_SIDE, SB_MARGIN);
  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, GRect(0, SB_TITLE_H, bounds.size.w, SB_HEAD_H + SB_HEAD_GAP), 0, GCornerNone);
  graphics_context_set_text_color(ctx, GColorWhite);
  graphics_draw_text(ctx, s_head, fonts_get_system_font(FONT_KEY_GOTHIC_24_BOLD),
                     GRect(side, SB_TITLE_H, bounds.size.w - 2 * side, SB_HEAD_H),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  graphics_context_set_stroke_color(ctx, GColorWhite);
  int16_t y = SB_TITLE_H + SB_HEAD_H;
  graphics_draw_line(ctx, GPoint(side, y), GPoint(bounds.size.w - side - 1, y));
}

static int16_t prv_footer_side(GRect bounds) {
  return PBL_IF_ROUND_ELSE(prv_edge(bounds, bounds.size.h - SB_REPLY_H) + SB_MARGIN, SB_MARGIN);
}

static int16_t prv_footer_height(const char *text, GFont font, int16_t width) {
  GSize size = graphics_text_layout_get_content_size(text, font,
                                                     GRect(0, 0, width, SB_REPLY_H),
                                                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter);
  return size.h + SB_REPLY_PAD;
}

static void prv_draw_footer(GContext *ctx, GRect bounds, int16_t top, const char *text, GFont font,
                            GColor background) {
  int16_t side = prv_footer_side(bounds);
  graphics_context_set_fill_color(ctx, background);
  graphics_fill_rect(ctx, GRect(0, top, bounds.size.w, bounds.size.h - top), 0, GCornerNone);
  graphics_context_set_text_color(ctx, prv_dark_title(background) ? GColorWhite : GColorBlack);
  graphics_draw_text(ctx, text, font, GRect(side, top - 2, bounds.size.w - 2 * side, bounds.size.h - top),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
}

// What Back and Select currently do; NULL where they do nothing special
static const char *prv_key_hint(void) {
  if (s_quit_asking) {
    return L("Select: beenden\nBack: zurück", "Select: quit\nBack: return");
  }
  switch (s_state) {
    case SbViewTarget:
      return L("Select: Inhalt\nBack: nochmal", "Select: content\nBack: again");
    case SbViewConfirm:
      if (s_repeat_hint) {
        return s_message_kind == SbMessageSms || s_message_kind == SbMessageSignal
            ? L("Select: senden\nBack: nochmal", "Select: send\nBack: again")
            : L("Select: speichern\nBack: nochmal", "Select: save\nBack: again");
      }
      switch (s_message_kind) {
        case SbMessageSms:
        case SbMessageSignal: return L("Select: senden\nBack: verwerfen", "Select: send\nBack: discard");
        case SbMessageCall:   return L("Select: anrufen\nBack: verwerfen", "Select: call\nBack: discard");
        default:              return L("Select: speichern\nBack: verwerfen", "Select: save\nBack: discard");
      }
    case SbViewCall:        return L("Select: auflegen\nBack: verlassen", "Select: hang up\nBack: leave");
    case SbViewRinging:     return L("Back: stoppen", "Back: stop");
    case SbViewReminder:    return L("Back: stoppen", "Back: stop");
    default:                return NULL;
  }
}

static void prv_update_proc(Layer *layer, GContext *ctx) {
  GRect bounds = layer_get_unobstructed_bounds(layer);

  // Rejected command: the reason as title if it fits
  int16_t title_w = PBL_IF_ROUND_ELSE(SB_TITLE_W_ROUND, bounds.size.w - 2 * SB_MARGIN);
  int title_font = -1;
  bool reply_as_title = false;
  if (!s_quit_asking && s_state == SbViewResult && s_reply_failed && s_reply[0]) {
    title_font = prv_title_font(s_reply, title_w);
    reply_as_title = title_font >= 0;
  }
  const char *title = reply_as_title ? s_reply : prv_title();
  if (!reply_as_title) {
    title_font = prv_title_font(title, title_w);
  }
  const SbTitleFont *tf = &TITLE_FONTS[title_font < 0 ? 0 : title_font];

  int16_t bottom = bounds.size.h - SB_MARGIN;
  const char *footer = s_hints ? prv_key_hint() : NULL;
  GFont footer_font = fonts_get_system_font(SB_HINT_FONT);
  GColor footer_color = GColorWhite;
  if (!footer && (s_state == SbViewResult || s_state == SbViewSent) && s_reply[0] && !reply_as_title) {
    footer = s_reply;
    footer_font = fonts_get_system_font(SB_REPLY_FONT);
    footer_color = s_reply_failed ? GColorRed : GColorWhite;
  }
  int16_t footer_top = bounds.size.h;
  if (footer) {
    footer_top -= prv_footer_height(footer, footer_font, bounds.size.w - 2 * prv_footer_side(bounds));
    bottom = footer_top - SB_MARGIN / 2;
  }

  bool flying = !s_quit_asking && s_state == SbViewSent && !s_reply_failed;
#if defined(PBL_ROUND)
  if (prv_preview() && bottom > SB_ROUND_PREVIEW_BOTTOM) {
    bottom = SB_ROUND_PREVIEW_BOTTOM;
  }
#endif

  // Text first: when scrolling, banner and footer cover it
  if (!flying) {
    prv_draw_body(ctx, bounds, bottom);
  }
  if (prv_preview() && s_head[0]) {
    prv_draw_head(ctx, bounds);
  }

  graphics_context_set_fill_color(ctx, GColorBlack);
  graphics_fill_rect(ctx, GRect(0, bottom, bounds.size.w, bounds.size.h - bottom), 0, GCornerNone);
  if (footer) {
    prv_draw_footer(ctx, bounds, footer_top, footer, footer_font, footer_color);
  }

  GColor title_color = prv_title_color();
  graphics_context_set_fill_color(ctx, title_color);
  graphics_fill_rect(ctx, GRect(0, 0, bounds.size.w, SB_TITLE_H), 0, GCornerNone);
  graphics_context_set_text_color(ctx, prv_dark_title(title_color) ? GColorWhite : GColorBlack);
  graphics_draw_text(ctx, title, fonts_get_system_font(tf->font),
                     GRect((bounds.size.w - title_w) / 2, tf->y + SB_TITLE_DROP, title_w, SB_TITLE_H - tf->y - SB_TITLE_DROP),
                     GTextOverflowModeTrailingEllipsis, GTextAlignmentCenter, NULL);
  if (flying) {
    sent_draw(ctx, GRect(0, SB_TITLE_H, bounds.size.w, footer_top - SB_TITLE_H), bounds.size.w, s_message_kind);
  }
}

static void prv_obstruction_changed(AnimationProgress progress, void *context) {
  layer_mark_dirty(s_layer);
}

void view_init(Window *window) {
  Layer *root = window_get_root_layer(window);
  s_layer = layer_create(layer_get_bounds(root));
  layer_set_update_proc(s_layer, prv_update_proc);
  layer_add_child(root, s_layer);
#if defined(PBL_ROUND)
  s_flow = graphics_text_attributes_create();
  if (s_flow) {
    graphics_text_attributes_enable_screen_text_flow(s_flow, SB_FLOW_INSET);
  }
#endif
  s_hints = !persist_exists(PERSIST_KEY_HINTS) || persist_read_bool(PERSIST_KEY_HINTS);
  s_ask_quit = !persist_exists(PERSIST_KEY_ASK_QUIT) || persist_read_bool(PERSIST_KEY_ASK_QUIT);
  unobstructed_area_service_subscribe((UnobstructedAreaHandlers){
    .change = prv_obstruction_changed,
  }, NULL);
}

void view_deinit(void) {
  unobstructed_area_service_unsubscribe();
  sent_stop();
  if (s_flow) {
    graphics_text_attributes_destroy(s_flow);
    s_flow = NULL;
  }
  layer_destroy(s_layer);
  s_layer = NULL;
}

void view_show(SbViewState state, const char *text) {
  sent_stop();
  s_state = state;
  s_scroll = 0;
  s_repeat_hint = false;
  snprintf(s_text, sizeof(s_text), "%s", text ? text : "");
  s_head[0] = '\0';
  s_reply[0] = '\0';
  layer_mark_dirty(s_layer);
}

void view_show_confirm(SbMessageKind kind, const char *head, const char *text) {
  s_message_kind = kind;
  view_show(SbViewConfirm, text);
  switch (kind) {
    case SbMessageList:
      snprintf(s_head, sizeof(s_head), "%s", L("Neue Liste", "New list"));
      break;
    case SbMessageReminder:
      snprintf(s_head, sizeof(s_head), "%.40s", head);
      break;
    case SbMessageNote:
      snprintf(s_head, sizeof(s_head), "In: %.40s", head);
      break;
    case SbMessageCall:
      snprintf(s_head, sizeof(s_head), "%.40s", head);  // name, shown big; number in s_text
      break;
    default:
      snprintf(s_head, sizeof(s_head), "%s %.40s", L("An:", "To:"), head);
      break;
  }
}

void view_show_target(SbMessageKind kind, const char *head) {
  s_message_kind = kind;
  view_show(SbViewTarget, head);
}

void view_set_repeat_hint(bool repeat) {
  s_repeat_hint = repeat;
  view_refresh();
}

void view_show_result(SbViewState state, const char *text, const char *reply, bool reply_failed) {
  view_show(state, text);
  snprintf(s_reply, sizeof(s_reply), "%s", reply ? reply : "");
  s_reply_failed = reply_failed;
  if (state == SbViewSent && !reply_failed) {
    sent_start(s_layer, s_message_kind);
  }
}

void view_set_hints(bool hints) {
  if (hints != s_hints) {
    s_hints = hints;
    persist_write_bool(PERSIST_KEY_HINTS, hints);
  }
  view_refresh();
}

void view_set_quit_asking(bool asking) {
  s_quit_asking = asking;
  layer_mark_dirty(s_layer);
}

void view_set_ask_quit(bool ask) {
  if (ask != s_ask_quit || !persist_exists(PERSIST_KEY_ASK_QUIT)) {
    s_ask_quit = ask;
    persist_write_bool(PERSIST_KEY_ASK_QUIT, ask);
  }
}

bool view_ask_quit(void) {
  return s_ask_quit;
}

void view_scroll(int16_t delta) {
  if (!prv_preview() || s_scroll_max == 0) {
    return;
  }
  int16_t scroll = s_scroll + delta;
  s_scroll = scroll < 0 ? 0 : scroll > s_scroll_max ? s_scroll_max : scroll;
  layer_mark_dirty(s_layer);
}

void view_refresh(void) {
  if (s_layer) {
    layer_mark_dirty(s_layer);
  }
}

SbViewState view_state(void) {
  return s_state;
}

bool view_quit_asking(void) {
  return s_quit_asking;
}
