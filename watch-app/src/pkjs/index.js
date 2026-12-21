// PebbleKit JS of the watch app: gets the text for a recording (own server, Groq or
// Pebble dictation) and passes it signed to Voice Command Service.
// Also: settings to the watch, version check of the service, sync of the reminders
// for the watch and asking the service while the watch rings.

var buildConfigPage = require('./config_page');

function hasSpeaker() {
  var info = Pebble.getActiveWatchInfo ? Pebble.getActiveWatchInfo() : null;
  return !info || info.platform !== 'gabbro';
}
var groq = require('./groq');
var hmac = require('./hmac');
var version = require('./version');
var reminder = require('./reminder');

var APP_VERSION = '1.0.3';  // like package.json
var MIN_SERVICE_VERSION = '1.0.2';  // service 1.0.2 has flashlight + all endpoints
var MAX_WATCH_REMINDERS = 8;               // wakeups per app
var MAX_REMINDER_CHARS = 140;              // like MAX_REMINDER_CHARS in the service
var MAX_REMINDER_TEXT_BYTES = 248;         // watch: 252 bytes, with "..." at most 251
var REMINDER_POLL_INTERVAL_MS = 3000;
var CONFIG_WAIT_MS = 1500;
var REMINDER_POLL_MS = 65000;              // the watch rings at most 60 s
var SETTINGS_KEY = 'settings';
var DEFAULT_LANGUAGE = 'auto';
var DEFAULT_STT = 'pebble';
var DEFAULT_PORT = 1821;
var SAMPLE_RATE = 16000;
var MIN_BYTES = SAMPLE_RATE * 2 * 3 / 10;
var MAX_TEXT_BYTES = 250;
var MAX_PREVIEW_BYTES = 1000;              // like MAX_PREVIEW_BYTES in the service, watch buffer: 1024
var MAX_REPLY_BYTES = 120;                 // watch buffer: 128 bytes
var MAX_HEAD_BYTES = 37;                   // watch: %.40s, with "..." at most 40
var REQUEST_TIMEOUT_MS = 15000;
var SERVICE_PATH = '/command';
var HELLO_TIMEOUT_MS = 3000;
var STATUS_UNREACHABLE = 0;
var STATUS_NO_ANSWER = -1;
var STATUS_NOT_PROVEN = -2;
var SERVICE_TIMEOUT_MS = 20000;            // Signal needs up to about 20 s
// First response line of the service -> key Call (watch: SbCallAction)
var CALL_MARKERS = { call: 1, hangup: 2, find: 3, stopped: 4, gone: 5 };
// Kind of preview -> key Kind (watch: SbMessageKind)
var KINDS = { sms: 0, signal: 1, reminder: 2, note: 3, list: 4, call: 5 };
// Do not send the watch's start tone and vibration
var SKIP_START_BYTES = SAMPLE_RATE * 2 / 4;

// Valid briefly so a stray Discard does not swallow the next recording
var DISCARD_VALID_MS = 3000;

var chunks = [];
var totalBytes = 0;
var skipBytes = 0;
var discardUntil = 0;

function systemLanguage() {
  var nav = typeof navigator !== 'undefined' ? navigator : {};
  return /^de/i.test(String(nav.language || nav.userLanguage || '')) ? 'de' : 'en';
}

function cleanSettings(s) {
  var language = s.language === 'de' || s.language === 'en' ? s.language : DEFAULT_LANGUAGE;
  var lang = language === 'auto' ? systemLanguage() : language;
  return {
    language: language,
    lang: lang,
    stt: s.stt === 'groq' || s.stt === 'server' ? s.stt : DEFAULT_STT,
    groqKey: String(s.groqKey || '').trim(),
    groqLanguage: s.groqLanguage === 'de' || s.groqLanguage === 'en' || s.groqLanguage === 'auto' ? s.groqLanguage : lang,
    url: String(s.url || '').trim(),
    token: String(s.token || '').trim(),
    service: s.service === true,
    twoStep: s.twoStep === true,
    servicePort: parseInt(s.servicePort, 10) || DEFAULT_PORT,
    serviceKey: String(s.serviceKey || '').trim(),
    tones: s.tones !== false,
    touch: s.touch !== false,
    hints: s.hints !== false,
    askQuit: s.askQuit !== false,
    confirmCalls: s.confirmCalls !== false,
    reminderSound: s.reminderSound === 'ringtone' ? 'ringtone' : 'alarm',
    reminderDevice: s.reminderDevice === 'phone' ? 'phone' : 'watch',
    reminderTone: s.reminderTone !== false,
    // At least one of both
    reminderVibe: s.reminderVibe !== false || s.reminderTone === false
  };
}

function loadSettings() {
  var s = null;
  try {
    s = JSON.parse(localStorage.getItem(SETTINGS_KEY));
  } catch (e) {
    s = null;
  }
  return cleanSettings(s || {});
}

function t(de, en) {
  return loadSettings().lang === 'de' ? de : en;
}

// The first message means "ready" to the watch
function sendWatchSettings(sent) {
  var s = loadSettings();
  sendToWatch({ Tones: s.tones ? 1 : 0, Dictation: s.stt === 'pebble' ? 1 : 0, Touch: s.touch ? 1 : 0,
    Hints: s.hints ? 1 : 0, AskQuit: s.askQuit ? 1 : 0, German: s.lang === 'de' ? 1 : 0,
    TwoStep: s.twoStep ? 1 : 0,
    ReminderTone: s.reminderTone ? 1 : 0, ReminderVibe: s.reminderVibe ? 1 : 0 }, sent);
}

function utf8Truncate(text, maxBytes) {
  var bytes = 0;
  for (var i = 0; i < text.length; i++) {
    var c = text.charCodeAt(i);
    var n = c < 0x80 ? 1 : c < 0x800 ? 2 : (c >= 0xD800 && c <= 0xDBFF) ? 4 : 3;
    if (bytes + n > maxBytes) {
      return text.substring(0, i) + '...';
    }
    if (n === 4) {
      i++;
    }
    bytes += n;
  }
  return text;
}

// Only one message in flight; the next only after success or a second failure
var outbox = [];

function sendNext() {
  var item = outbox[0];
  Pebble.sendAppMessage(item.message, function () {
    outbox.shift();
    if (item.sent) item.sent();
    if (outbox.length) sendNext();
  }, function () {
    if (!item.retried) {
      item.retried = true;
      setTimeout(sendNext, 1000);
      return;
    }
    outbox.shift();
    if (outbox.length) sendNext();
  });
}

function sendToWatch(message, sent) {
  outbox.push({ message: message, retried: false, sent: sent });
  if (outbox.length === 1) {
    sendNext();
  }
}

function sendResult(text, reply, failed, call) {
  var message = { Result: utf8Truncate(text, MAX_TEXT_BYTES) };
  if (reply) {
    message.Reply = utf8Truncate(reply, MAX_REPLY_BYTES);
    message.ReplyFailed = failed ? 1 : 0;
  }
  if (call) {
    message.Call = call;
  }
  sendToWatch(message);
}

// Settings the service needs (RequestOptions.java)
function serviceOptions(s) {
  var sound = s.reminderDevice === 'watch' ? 'silent' : s.reminderSound === 'ringtone' ? 'ringtone' : 'alarm';
  return (s.confirmCalls ? 'confirm-calls,' : '') + 'reminder-' + sound;
}

function rawPost(path, auth, body, timeoutMs, done) {
  var xhr = new XMLHttpRequest();
  var finished = false;
  var finish = function (status, text) {
    if (!finished) {
      finished = true;
      clearTimeout(timer);
      done(status, text);
    }
  };
  var timer = setTimeout(function () {
    xhr.abort();
    finish(STATUS_NO_ANSWER, '');
  }, timeoutMs);
  xhr.onload = function () {
    finish(xhr.status, (xhr.responseText || '').trim());
  };
  xhr.onerror = function () {
    finish(STATUS_UNREACHABLE, '');
  };
  xhr.open('POST', 'http://127.0.0.1:' + loadSettings().servicePort + path, true);
  if (auth) {
    xhr.setRequestHeader('Authorization', auth);
  }
  xhr.setRequestHeader('Content-Type', 'text/plain; charset=utf-8');
  xhr.setRequestHeader('Accept-Language', loadSettings().lang);
  xhr.setRequestHeader('X-Options', serviceOptions(loadSettings()));
  xhr.send(body);
}

function randomNonce() {
  var bytes = new Uint8Array(16);
  if (typeof crypto !== 'undefined' && crypto.getRandomValues) {
    crypto.getRandomValues(bytes);
  } else {
    for (var i = 0; i < bytes.length; i++) {
      bytes[i] = Math.floor(Math.random() * 256);
    }
  }
  var out = '';
  for (var j = 0; j < bytes.length; j++) {
    out += (bytes[j] < 16 ? '0' : '') + bytes[j].toString(16);
  }
  return out;
}

// First the service proves the key, then the text goes out signed (RequestAuth.java)
function postToService(suffix, body, done) {
  var key = loadSettings().serviceKey;
  var clientNonce = randomNonce();
  var path = SERVICE_PATH + suffix;
  // The first 3 characters tell the service which key is set here (troubleshooting)
  var hello = clientNonce + '\n' + (key || '').substring(0, 3);
  rawPost(SERVICE_PATH + '/hello', null, hello, HELLO_TIMEOUT_MS, function (status, text) {
    var parts = text.split('\n');
    if (status !== 200) {
      console.log('Service: ' + status);
      done(status, '');
    } else if (!key || parts.length !== 2 || parts[1] !== hmac.proof(key, clientNonce, parts[0])) {
      console.log('Service: wrong proof');
      done(STATUS_NOT_PROVEN, '');
    } else {
      rawPost(path, hmac.header(key, parts[0], path, body), body, SERVICE_TIMEOUT_MS, function (st, reply) {
        console.log('Service: ' + st);
        done(st, reply);
      });
    }
  });
}

function sendServiceReply(text, status, body) {
  var nl = body.indexOf('\n');
  var marker = nl > 0 ? body.substring(0, nl) : '';
  var call = CALL_MARKERS.hasOwnProperty(marker) ? CALL_MARKERS[marker] : 0;
  if (call) {
    body = body.substring(nl + 1);
  }
  if (status === 200) {
    sendResult(text, body || 'OK', false, call);
  } else if (status === STATUS_NOT_PROVEN || status === 401) {
    sendResult(text, t('Schlüssel falsch oder fremder Dienst.', 'Wrong key or foreign service.'), true);
  } else if (status === STATUS_UNREACHABLE) {
    sendResult(text, t('Voice Command Service nicht erreichbar.', 'Voice Command Service not reachable.'), true);
  } else if (status === STATUS_NO_ANSWER) {
    sendResult(text, t('Keine Antwort vom Dienst.', 'No answer from the service.'), true);
  } else if (status === 404) {
    sendResult(text, t('Falsche Antwort vom Dienst.', 'Wrong answer from the service.'), true);
  } else {
    sendResult(text, body || t('Fehler ', 'Error ') + status + '.', true, call);
  }
}

var pendingPreview = '';
var pendingKind = '';
// Two-step: the current recording's stage (0 single, 1 target, 2 content) and the open target
var stage = 0;
var pendingTargetId = '';

function forwardToService(text) {
  postToService('', text, function (status, body) {
    var lines = body.split('\n');
    if (status === 202 && lines.length >= 4) {
      // id, kind, head (recipient, time, list), then the text
      sendPreview(lines[0], lines);
    } else if (status === 202) {
      sendResult(text, t('Falsche Antwort vom Dienst.', 'Wrong answer from the service.'), true);
    } else {
      sendServiceReply(text, status, body);
    }
  });
}

function confirmOnService(confirmId) {
  postToService('/confirm', confirmId, function (status, body) {
    sendServiceReply(pendingPreview, status, body);
    if (status === 200 && pendingKind === 'reminder') {
      syncReminders();
    }
  });
}

function sendPreview(confirmId, lines) {
  pendingPreview = lines.slice(3).join('\n');
  pendingKind = lines[1];
  sendToWatch({
    Result: utf8Truncate(pendingPreview, MAX_PREVIEW_BYTES),
    ConfirmId: confirmId,
    Kind: KINDS.hasOwnProperty(lines[1]) ? KINDS[lines[1]] : 0,
    Head: utf8Truncate(lines[2], MAX_HEAD_BYTES)
  });
}

// Step 1: only the target (kind + recipient / time / list); the watch shows the head big.
function targetToService(text) {
  postToService('/target', text, function (status, body) {
    var lines = body.split('\n');
    if (status === 202 && lines.length === 3) {
      pendingTargetId = lines[0];
      pendingKind = lines[1];
      sendToWatch({
        TargetId: lines[0],
        Kind: KINDS.hasOwnProperty(lines[1]) ? KINDS[lines[1]] : 0,
        Head: utf8Truncate(lines[2], MAX_HEAD_BYTES)
      });
    } else if (status === 202 && lines.length >= 4) {
      // Everything was said at once: straight to the normal preview
      sendPreview(lines[0], lines);
    } else if (status === 404) {
      sendError(t('Zweistufig braucht einen neueren Voice Command Service.',
        'Two-step needs a newer Voice Command Service.'));
    } else {
      sendServiceReply(text, status, body);
    }
  });
}

// Step 2: the content for the open target -> the normal preview
function bodyToService(text) {
  if (!pendingTargetId) {
    sendError(t('Kein Ziel. Bitte zuerst das Ziel sprechen.', 'No target. Please speak the target first.'));
    return;
  }
  postToService('/body', pendingTargetId + '\n' + text, function (status, body) {
    var lines = body.split('\n');
    if (status === 202 && lines.length >= 4) {
      sendPreview(lines[0], lines);
    } else if (status === 202) {
      sendResult(text, t('Falsche Antwort vom Dienst.', 'Wrong answer from the service.'), true);
    } else if (status === 404) {
      sendError(t('Zweistufig braucht einen neueren Voice Command Service.',
        'Two-step needs a newer Voice Command Service.'));
    } else {
      sendServiceReply(text, status, body);
    }
  });
}

function sendError(text) {
  sendToWatch({ Error: utf8Truncate(text, MAX_TEXT_BYTES) });
}

function joinChunks() {
  var all = new Uint8Array(totalBytes);
  var pos = 0;
  for (var i = 0; i < chunks.length; i++) {
    all.set(chunks[i], pos);
    pos += chunks[i].length;
  }
  return all;
}

function errorFor(status, authError) {
  if (status === 0) return t('Server nicht erreichbar.', 'Server not reachable.');
  if (status === 401) return authError;
  if (status === 413) return t('Aufnahme zu lang.', 'Recording too long.');
  if (status === 429) return t('Zu viele Anfragen, kurz warten.', 'Too many requests, wait a moment.');
  return t('Serverfehler (', 'Server error (') + status + ').';
}

function handleText(text) {
  var mode = stage;
  stage = 0;
  if (!loadSettings().service) {
    sendResult(text);
  } else if (mode === 1) {
    targetToService(text);
  } else if (mode === 2) {
    bodyToService(text);
  } else {
    forwardToService(text);
  }
}

function postAudio(url, apiKey, contentType, buffer, authError) {
  var xhr = new XMLHttpRequest();
  var done = false;
  var timer = setTimeout(function () {
    if (!done) {
      done = true;
      xhr.abort();
      sendError(t('Server antwortet nicht.', 'Server does not answer.'));
    }
  }, REQUEST_TIMEOUT_MS);
  xhr.onload = function () {
    if (done) return;
    done = true;
    clearTimeout(timer);
    if (xhr.status !== 200) {
      sendError(errorFor(xhr.status, authError));
      return;
    }
    var text = '';
    try {
      text = (JSON.parse(xhr.responseText).text || '').trim();
    } catch (e) {
      sendError(t('Antwort des Servers unlesbar.', 'Unreadable answer from the server.'));
      return;
    }
    if (!text) {
      sendError(t('Nichts verstanden.', 'Nothing understood.'));
    } else {
      handleText(text);
    }
  };
  xhr.onerror = function () {
    if (done) return;
    done = true;
    clearTimeout(timer);
    sendError(errorFor(0, authError));
  };
  xhr.open('POST', url, true);
  xhr.setRequestHeader('Authorization', 'Bearer ' + apiKey);
  xhr.setRequestHeader('Content-Type', contentType);
  xhr.send(buffer);
}

function transcribe(audio) {
  var s = loadSettings();
  if (s.stt === 'groq') {
    if (!s.groqKey) {
      sendError(t('Bitte in den Einstellungen den API-Schlüssel eintragen.', 'Please enter the API key in the settings.'));
      return;
    }
    var request = groq.buildRequest(audio, SAMPLE_RATE, s.groqLanguage);
    postAudio(groq.URL, s.groqKey, request.contentType, request.body.buffer,
      t('API-Schlüssel falsch. Bitte in den Einstellungen prüfen.', 'Wrong API key. Please check the settings.'));
  } else if (s.stt === 'server') {
    if (!s.url) {
      sendError(t('Bitte in den Einstellungen die Server-Adresse eintragen.', 'Please enter the server address in the settings.'));
    } else if (!s.token) {
      sendError(t('Bitte in den Einstellungen den Token eintragen.', 'Please enter the token in the settings.'));
    } else {
      postAudio(s.url.replace(/\/+$/, '') + '/v1/transcribe', s.token,
        'application/octet-stream', audio.buffer, t('Token falsch. Bitte in den Einstellungen prüfen.', 'Wrong token. Please check the settings.'));
    }
  } else {
    // The watch does not know the new setting yet
    sendError(t('Einstellung geändert. Bitte nochmal versuchen.', 'Settings changed. Please try again.'));
  }
}

// 404: the service does not know the query yet; other errors show up with the next command
function checkServiceVersion() {
  if (!loadSettings().service) {
    return;
  }
  postToService('/version', '', function (status, body) {
    if (status === 404 || (status === 200 && version.isOlder(body, MIN_SERVICE_VERSION))) {
      var name = 'Voice Command Service' + (status === 200 ? ' ' + body.substring(0, 20) : '');
      sendToWatch({ Notice: t(name + ' ist veraltet. Bis zum Update auf ' + MIN_SERVICE_VERSION
        + ' kann es zu Fehlern kommen.', name + ' is outdated. Until you update to ' + MIN_SERVICE_VERSION
        + ', errors may occur.') });
    }
  });
}

// The next reminders as wakeups on the watch (reminder.c); none if the phone rings
function syncReminders() {
  var s = loadSettings();
  if (!s.service || s.reminderDevice !== 'watch') {
    sendToWatch({ ReminderSync: 1 });
    return;
  }
  postToService('/reminders', '', function (status, body) {
    if (status !== 200) {
      return;
    }
    var plan = reminder.planWatch(body, Date.now() / 1000, MAX_WATCH_REMINDERS);
    sendToWatch({ ReminderSync: 1 });
    plan.list.forEach(function (r) {
      sendToWatch({ ReminderId: r.id, ReminderAt: r.at, ReminderText: utf8Truncate(reminder.clip(r.text, MAX_REMINDER_CHARS),
        MAX_REMINDER_TEXT_BYTES) });
    });
    // Notice only: what the watch does not take rings nowhere
    if (plan.dropped) {
      sendToWatch({ Notice: t('Nur die nächsten 8 Erinnerungen klingeln auf der Uhr. Bitte im Voice Command ' +
        'Service auf 8 löschen.', 'Only the next 8 reminders ring on the watch. Please delete down to 8 in ' +
        'Voice Command Service.') });
    } else if (plan.clash) {
      sendToWatch({ Notice: t('Zwei Erinnerungen zur selben Minute: Auf der Uhr klingelt nur eine.',
        'Two reminders in the same minute: only one rings on the watch.') });
    }
  });
}

// While the watch rings, PKJS asks the service whether it was stopped or deleted on the phone
var reminderPoll = null;

function stopReminderPoll() {
  if (reminderPoll) {
    clearInterval(reminderPoll.timer);
    reminderPoll = null;
  }
}

function pollReminder(id) {
  stopReminderPoll();
  var poll = { until: Date.now() + REMINDER_POLL_MS };
  var check = function () {
    if (Date.now() > poll.until) {
      stopReminderPoll();
      return;
    }
    postToService('/reminder', String(id), function (status, body) {
      if (reminderPoll === poll && status === 200 && body === 'off') {
        stopReminderPoll();
        sendToWatch({ ReminderStop: id });
      }
    });
  };
  poll.timer = setInterval(check, REMINDER_POLL_INTERVAL_MS);
  reminderPoll = poll;
  check();
}

function stopReminderOnService(id) {
  stopReminderPoll();
  postToService('/reminder-stop', String(id), function (status) {
    console.log('Reminder stopped: ' + status);
  });
}

function stopRingOnService() {
  postToService('/stop', '', function (status, body) {
    sendServiceReply(t('Handy suchen', 'Find phone'), status, body);
  });
}

function hangupOnService() {
  postToService('/hangup', '', function (status, body) {
    sendServiceReply(t('Anruf beenden', 'End call'), status, body);
  });
}

Pebble.addEventListener('appmessage', function (e) {
  var p = e.payload || {};
  if (typeof p.Stage === 'number') {
    stage = p.Stage;
  }
  if (p.Confirm) {
    confirmOnService(String(p.Confirm));
  } else if (p.Hangup) {
    hangupOnService();
  } else if (p.StopRing) {
    stopRingOnService();
  } else if (p.Discard) {
    discardUntil = Date.now() + DISCARD_VALID_MS;
  } else if (typeof p.Reminder === 'number' && p.Reminder > 0) {
    pollReminder(p.Reminder);
  } else if (typeof p.Reminder === 'number' && p.Reminder < 0) {
    stopReminderOnService(-p.Reminder);
  } else if (p.Dictated) {
    handleText(String(p.Dictated));
  }
});

Pebble.addEventListener('ready', function () {
  console.log('Voice Command ready');
  sendWatchSettings(function () {
    checkServiceVersion();
    syncReminders();
  });
});

Pebble.addEventListener('audiostreamstart', function () {
  chunks = [];
  totalBytes = 0;
  skipBytes = SKIP_START_BYTES;
});

Pebble.addEventListener('audiostream', function (e) {
  var chunk = new Uint8Array(e.data);
  if (skipBytes > 0) {
    var skip = Math.min(skipBytes, chunk.length);
    skipBytes -= skip;
    chunk = chunk.subarray(skip);
    if (!chunk.length) return;
  }
  chunks.push(chunk);
  totalBytes += chunk.length;
});

Pebble.addEventListener('audiostreamstop', function () {
  var audio = joinChunks();
  chunks = [];
  totalBytes = 0;
  if (Date.now() < discardUntil) {
    discardUntil = 0;
    console.log('Recording discarded');
    return;
  }
  console.log('Recording: ' + (audio.length / (SAMPLE_RATE * 2)).toFixed(1) + ' s');
  if (audio.length < MIN_BYTES) {
    sendError(t('Zu kurz. Länger sprechen.', 'Too short. Speak longer.'));
    return;
  }
  transcribe(audio);
});

function openConfig(reminderCount) {
  var s = loadSettings();
  s.reminderCount = reminderCount;
  var state = encodeURIComponent(JSON.stringify(s));
  Pebble.openURL('data:text/html;charset=utf-8,' + encodeURIComponent(buildConfigPage(APP_VERSION, s.lang, hasSpeaker())) + '#' + state);
}

// The page needs the number of reminders for "on the watch"; waits at most CONFIG_WAIT_MS
Pebble.addEventListener('showConfiguration', function () {
  if (!loadSettings().service) {
    openConfig(-1);
    return;
  }
  var opened = false;
  var open = function (count) {
    if (!opened) {
      opened = true;
      openConfig(count);
    }
  };
  setTimeout(function () { open(-1); }, CONFIG_WAIT_MS);
  postToService('/reminders', '', function (status, body) {
    open(status === 200 ? reminder.count(body, Date.now() / 1000) : -1);
  });
});

Pebble.addEventListener('webviewclosed', function (e) {
  if (!e.response) {
    return;
  }
  try {
    var r = JSON.parse(decodeURIComponent(e.response)) || {};
    if (r.reset === true) {
      localStorage.removeItem(SETTINGS_KEY);
    } else {
      localStorage.setItem(SETTINGS_KEY, JSON.stringify(cleanSettings(r)));
    }
    // The queries also bring the new options to the service
    sendWatchSettings(function () {
      checkServiceVersion();
      syncReminders();
    });
  } catch (err) {
    console.log('Settings unreadable');
  }
});
