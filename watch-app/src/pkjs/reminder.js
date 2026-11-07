// Reminders for the watch from the response of /command/reminders
// (one line each: id, time in seconds, text; tab separated).

function parseAll(body, nowSeconds) {
  var result = [];
  String(body || '').split('\n').forEach(function (line) {
    var parts = line.split('\t');
    var id = parseInt(parts[0], 10);
    var at = parseInt(parts[1], 10);
    // Wakeups need a time in the future
    if (parts.length >= 3 && id > 0 && at > nowSeconds + 5) {
      result.push({ id: id, at: at, text: parts.slice(2).join(' ') });
    }
  });
  result.sort(function (a, b) { return a.at - b.at; });
  return result;
}

// At most max characters (not bytes); surrogate pairs stay whole
function clip(text, max) {
  var n = 0;
  for (var i = 0; i < text.length; i++, n++) {
    if (n === max) {
      return text.substring(0, i) + '...';
    }
    var c = text.charCodeAt(i);
    if (c >= 0xD800 && c <= 0xDBFF) {
      i++;
    }
  }
  return text;
}

function count(body, nowSeconds) {
  return parseAll(body, nowSeconds).length;
}

// The next max for the watch; Pebble requires 1 minute apart, the later one is dropped
function planWatch(body, nowSeconds, max) {
  var all = parseAll(body, nowSeconds);
  var list = [];
  var clash = false;
  all.slice(0, max).forEach(function (r) {
    if (list.length && r.at - list[list.length - 1].at < 60) {
      clash = true;
    } else {
      list.push(r);
    }
  });
  return { list: list, dropped: Math.max(0, all.length - max), clash: clash };
}

module.exports = { clip: clip, count: count, planWatch: planWatch };
