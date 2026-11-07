// Language of the watch texts, set by the phone or following the system language.
// Persist budget: one bool.

#include "lang.h"

#define PERSIST_KEY_GERMAN 5

static bool s_de;

void lang_init(void) {
  s_de = persist_exists(PERSIST_KEY_GERMAN) ? persist_read_bool(PERSIST_KEY_GERMAN)
                                            : strncmp(i18n_get_system_locale(), "de", 2) == 0;
}

bool lang_de(void) {
  return s_de;
}

void lang_set_de(bool de) {
  if (de != s_de || !persist_exists(PERSIST_KEY_GERMAN)) {
    s_de = de;
    persist_write_bool(PERSIST_KEY_GERMAN, de);
  }
}
