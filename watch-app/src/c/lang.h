// Language of the watch texts; L(de, en) picks the text.

#pragma once
#include <pebble.h>

#define L(de, en) (lang_de() ? (de) : (en))

void lang_init(void);

bool lang_de(void);

void lang_set_de(bool de);
