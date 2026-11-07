// Tests for PKJS: HMAC, Groq request, settings page, versions, reminders.
// Run: node tests/pkjs_test.js

var assert = require('assert');
var fs = require('fs');
var path = require('path');
var root = path.join(__dirname, '..');
var groq = require(path.join(root, 'src/pkjs/groq.js'));
var buildPage = require(path.join(root, 'src/pkjs/config_page.js'));

function text(bytes) {
  return Buffer.from(bytes).toString('latin1');
}

// HMAC like Node and like the service
var hmac = require(path.join(root, 'src/pkjs/hmac.js'));
var crypto2 = require('crypto');
assert.strictEqual(hmac.hmac('Jefe', 'what do ya want for nothing?'),
  '5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843');
['', 'a', 'Bin gleich da', 'äöüß € 😀', 'x'.repeat(55), 'x'.repeat(56), 'x'.repeat(64), 'y'.repeat(1000)].forEach(function (m) {
  ['k', 'schlüssel', 'z'.repeat(100)].forEach(function (k) {
    assert.strictEqual(hmac.hmac(k, m), crypto2.createHmac('sha256', k).update(m).digest('hex'));
  });
});
assert.strictEqual(hmac.proof('k', 'a', 'b'), hmac.hmac('k', 'server|a|b'));
assert.strictEqual(hmac.header('k', 'n', '/p', 'ä'), 'VoiceCommand n ' + hmac.hmac('k', 'client|n|/p|ä'));

// Groq
var pcm = new Uint8Array([1, 2, 3, 4, 5, 6]);
var r = groq.buildRequest(pcm, 16000, 'de');
var body = text(r.body);
var boundary = r.contentType.split('boundary=')[1];
assert(body.indexOf('name="model"\r\n\r\nwhisper-large-v3-turbo\r\n') > 0);
assert(body.indexOf('name="language"\r\n\r\nde\r\n') > 0);
assert(body.endsWith('\r\n--' + boundary + '--\r\n'));
var wav = body.indexOf('RIFF');
var buf = Buffer.from(r.body);
assert.strictEqual(buf.readUInt32LE(wav + 4), 36 + pcm.length);
assert.strictEqual(buf.readUInt32LE(wav + 24), 16000);
assert.strictEqual(buf.readUInt32LE(wav + 28), 32000);
assert.strictEqual(buf.readUInt16LE(wav + 34), 16);
assert.strictEqual(buf.readUInt32LE(wav + 40), pcm.length);
assert.deepStrictEqual(Array.from(buf.subarray(wav + 44, wav + 50)), [1, 2, 3, 4, 5, 6]);
assert(text(groq.buildRequest(pcm, 16000, 'auto').body).indexOf('name="language"') < 0);

// Settings page
var html = buildPage('9.9.9');
new Function(html.match(/<script>([\s\S]*)<\/script>/)[1]);
assert(html.indexOf('Version 9.9.9') > 0);
assert(!/https?:\/\/[a-z0-9-]+\.[a-z]/i.test(html), 'no built-in server address');
assert(html.indexOf('engine') < 0, 'no model choice');
assert(html.indexOf('Wispr Flow') > 0);
assert(html.indexOf('id="key"') > 0);
assert(html.indexOf('id="path"') < 0, 'no path');
assert(html.indexOf('serviceKey') > 0);
assert(html.indexOf('urlWarn') > 0);
assert(html.indexOf('id="touch"') > 0 && html.indexOf('touch:$("touch").checked') > 0);
// Reset only on the second tap
var els = {};
var fakeDoc = {
  getElementById: function (id) {
    return els[id] || (els[id] = { value: '', checked: false, classList: { toggle: function () {} },
      attrs: {}, setAttribute: function (k, v) { this.attrs[k] = v; }, getAttribute: function (k) { return this.attrs[k]; } });
  },
  querySelectorAll: function () { return []; }
};
var fakeLoc = { hash: '#' + encodeURIComponent('{}'), href: '' };
new Function('document', 'location', html.match(/<script>([\s\S]*)<\/script>/)[1])(fakeDoc, fakeLoc);
els.reset.onclick.call(els.reset);
assert.strictEqual(fakeLoc.href, '', 'first tap only asks');
els.useService.checked = true;
els.port.focus = function () {};
els.port.value = '40000';
els.save.onclick();
assert.strictEqual(fakeLoc.href, '', 'port out of range is not saved');
els.port.value = '1821';
els.key.focus = function () {};
els.key.value = 'abcdefghijkmnpqrstuvwxyz' + 'abcdefghijkmnpqrstuvwxyz';
els.save.onclick();
assert.strictEqual(fakeLoc.href, '', 'old key in front is not saved');
els.key.value = 'abcdefghijkmnpqrstuvwx23';
els.save.onclick();
assert(fakeLoc.href.indexOf('pebblejs://close#') === 0 && fakeLoc.href.indexOf('1821') > 0);
var saved = JSON.parse(decodeURIComponent(fakeLoc.href.substring('pebblejs://close#'.length)));
assert.strictEqual(els.confirmCalls.checked, true, 'confirm calls is the default');
assert.strictEqual(saved.confirmCalls, true);
assert.strictEqual(saved.reminderSound, 'alarm', 'alarm sound is the default');
assert.strictEqual(saved.reminderDevice, 'watch', 'reminders on the watch is the default');
assert.strictEqual(saved.reminderTone, true);
assert.strictEqual(saved.reminderVibe, true);
// Unchecking the last one checks the other
els.reminderTone.checked = false;
els.reminderTone.onchange.call(els.reminderTone);
assert.strictEqual(els.reminderVibe.checked, true);
els.reminderVibe.checked = false;
els.reminderVibe.onchange.call(els.reminderVibe);
assert.strictEqual(els.reminderTone.checked, true, 'check moves to tone');
fakeLoc.href = '';
els.reset.onclick.call(els.reset);
assert.strictEqual(fakeLoc.href, 'pebblejs://close#' + encodeURIComponent('{"reset":true}'));
// More than 8 reminders: "watch" jumps back to "phone" at once, "phone" is saved
function openPage(state) {
  var loc = { hash: '#' + encodeURIComponent(JSON.stringify(state)), href: '' };
  new Function('document', 'location', html.match(/<script>([\s\S]*)<\/script>/)[1])(fakeDoc, loc);
  return loc;
}
var key24 = 'abcdefghijkmnpqrstuvwx23';
var loc2 = openPage({ service: true, reminderCount: 11, serviceKey: key24 });
assert.strictEqual(els.reminderDevice.value, 'phone', 'back to phone when opened');
assert.strictEqual(els.countN.textContent, 11);
els.reminderDevice.value = 'watch';
els.reminderDevice.onchange.call(els.reminderDevice);
assert.strictEqual(els.reminderDevice.value, 'phone', 'choice jumps back');
els.save.onclick();
assert.strictEqual(JSON.parse(decodeURIComponent(loc2.href.split('#')[1])).reminderDevice, 'phone');
openPage({ service: true, reminderCount: 8, serviceKey: key24 });
assert.strictEqual(els.reminderDevice.value, 'watch', 'with 8 the watch stays');
var pkg = JSON.parse(fs.readFileSync(path.join(root, 'package.json')));
var index = fs.readFileSync(path.join(root, 'src/pkjs/index.js'), 'utf8');
assert(index.indexOf("APP_VERSION = '" + pkg.version + "'") > 0, 'APP_VERSION like package.json');
assert(!/https?:\/\/(?!127\.0\.0\.1)[a-z0-9-]+\.[a-z]/i.test(index), 'no built-in server address');
assert(index.indexOf('Touch: s.touch ? 1 : 0') > 0);
assert(index.indexOf('localStorage.removeItem(SETTINGS_KEY)') > 0, 'reset deletes');
assert(index.indexOf('Hints: s.hints ? 1 : 0') > 0 && html.indexOf('hints:$("hints").checked') > 0);
assert(pkg.pebble.messageKeys.indexOf('Touch') >= 0);
['German', 'Kind', 'Head'].forEach(function (k) { assert(pkg.pebble.messageKeys.indexOf(k) >= 0, k); });
assert(index.indexOf("German: s.lang === 'de' ? 1 : 0") > 0);
assert(index.indexOf("gone: 5") > 0 && index.indexOf("list: 4") > 0);

// Language: English by default, German on request
var de = buildPage('1', 'de');
new Function(de.match(/<script>([\s\S]*)<\/script>/)[1]);
assert(de.indexOf('lang="de"') > 0 && de.indexOf('Speichern') > 0 && de.indexOf('Wispr Flow') > 0);
assert(html.indexOf('lang="en"') > 0 && html.indexOf('>Save &amp; close<') > 0 && html.indexOf('Speichern') < 0);
assert(html.indexOf('id="language"') > 0 && html.indexOf('language:$("language").value') > 0);
// Without a speaker (gabbro): signal tones hidden, the field stays for saving
var round = buildPage('1', 'en', false);
assert(round.indexOf('<div class="off"><label class="check"><input id="tones"') > 0);
assert(html.indexOf('<div><label class="check"><input id="tones"') > 0);

// Version comparison for the "service outdated" notice
var version = require(path.join(root, 'src/pkjs/version.js'));
assert(version.isOlder('1.11.9', '1.12.0'));
assert(version.isOlder('1.9.0', '1.12.0'));
assert(version.isOlder('1.12', '1.12.1'));
assert(!version.isOlder('1.12.0', '1.12.0'));
assert(!version.isOlder('1.12', '1.12.0'));
assert(!version.isOlder('2.0.0', '1.12.0'));
assert(!version.isOlder('1.12.0-test', '1.12.0'));
assert(version.isOlder('', '1.12.0'));

// Reminders for the watch
var reminder = require(path.join(root, 'src/pkjs/reminder.js'));
body = '3\t2000\tMüll\n1\t1003\tzu bald\n2\t1500\tKuchen\tmit Tab\nkaputt\n4\t3000\tD';
var plan = reminder.planWatch(body, 1000, 2);
assert.deepStrictEqual(plan.list, [{ id: 2, at: 1500, text: 'Kuchen mit Tab' }, { id: 3, at: 2000, text: 'Müll' }]);
assert.strictEqual(plan.dropped, 1, 'the third no longer fits');
assert.strictEqual(plan.clash, false);
assert.strictEqual(reminder.count(body, 1000), 3, 'too soon does not count');
plan = reminder.planWatch('1\t2000\tA\n2\t2059\tB\n3\t2120\tC', 1000, 8);
assert.deepStrictEqual(plan.list.map(function (r) { return r.id; }), [1, 3], 'same minute is dropped');
assert.strictEqual(plan.clash, true);
assert.deepStrictEqual(reminder.planWatch('', 0, 8), { list: [], dropped: 0, clash: false });
assert.strictEqual(reminder.clip('äöü', 3), 'äöü');
assert.strictEqual(reminder.clip('abcd', 3), 'abc...');
assert.strictEqual(reminder.clip('a😀b', 2), 'a😀...', 'emoji counts as one character');
['Reminder', 'ReminderSync', 'ReminderId', 'ReminderAt', 'ReminderText', 'ReminderStop'].forEach(function (k) {
  assert(pkg.pebble.messageKeys.indexOf(k) >= 0, k);
});

console.log('All PKJS tests passed');
