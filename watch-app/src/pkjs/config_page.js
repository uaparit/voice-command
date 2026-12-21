// Settings page of the watch app as a data: URI with the tabs Service, Settings
// and Reset. The state arrives in the hash and goes back via pebblejs://close#.

module.exports = function buildConfigPage(version, lang, speaker) {
  var de = lang === 'de';
  var t = function (d, e) { return de ? d : e; };
  return '<!DOCTYPE html><html lang="' + (de ? 'de' : 'en') + '"><head><meta charset="utf-8">' +
    '<meta name="viewport" content="width=device-width,initial-scale=1">' +
    '<title>Voice Command</title><style>' +
    'body{font-family:sans-serif;background:#111;color:#eee;margin:0;padding:16px 16px 88px}' +
    'h1{font-size:22px;margin:0}' +
    'h2{font-size:18px;margin:0 0 4px;color:#fff}' +
    '.version{font-size:13px;color:#c8c8c8;margin:2px 0 4px}' +
    '.box{border:1px solid #555;border-radius:12px;padding:12px;margin-top:12px}' +
    'label{display:block;margin:14px 0 6px;font-weight:bold;color:#fff}' +
    'input,select{width:100%;box-sizing:border-box;padding:12px;font-size:16px;border-radius:8px;' +
    'border:1px solid #555;background:#222;color:#eee}' +
    '.hint{font-size:13px;color:#c8c8c8;margin-top:6px}' +
    '.row{display:flex;gap:8px}.row input{flex:1;min-width:0}' +
    // Switches instead of check boxes: on the right, green like the service app, gray when off
    'label.check{display:flex;align-items:center;gap:0;margin-top:10px}' +
    'label.check input{order:2;-webkit-appearance:none;appearance:none;flex:none;width:52px;height:30px;' +
    'margin:0 0 0 auto;padding:0;border:0;border-radius:15px;background:#555;position:relative;transition:background .2s}' +
    'label.check input::before{content:"";position:absolute;top:3px;left:3px;width:24px;height:24px;' +
    'border-radius:50%;background:#fff;transition:left .2s}' +
    'label.check input:checked{background:#43a047}' +
    'label.check input:checked::before{left:25px}' +
    '.info{display:inline-flex;align-items:center;justify-content:center;width:20px;height:20px;margin-left:8px;' +
    'border:2px solid #c8c8c8;border-radius:50%;color:#c8c8c8;font:bold 13px serif;vertical-align:middle;flex:none}' +
    '.info.open{border-color:#2a7de1;color:#2a7de1}' +
    'button{padding:12px 16px;font-size:16px;border-radius:8px;border:0;background:#444;color:#eee}' +
    '#bar{position:fixed;left:0;right:0;bottom:0;padding:12px 16px;background:#111;border-top:1px solid #555}' +
    '#save{width:100%;background:#2a7de1;color:#fff;font-weight:bold}' +
    '.warn{color:#ffb74d}' +
    '.off{display:none}' +
    '#tabs{display:flex;gap:4px;margin-top:8px;border-bottom:1px solid #555}' +
    '#tabs button{flex:1;background:none;padding:12px 4px;opacity:.55;border-radius:0}' +
    '#tabs button.on{opacity:1;font-weight:bold;border-bottom:3px solid #2a7de1}' +
    '</style></head><body>' +
    '<h1>Voice Command</h1>' +
    '<div class="version">Version ' + version + '</div>' +

    '<div id="tabs">' +
    '<button id="tab-service" type="button">' + t('Dienst', 'Service') + '</button>' +
    '<button id="tab-settings" type="button">' + t('Einstellungen', 'Settings') + '</button>' +
    '<button id="tab-reset" type="button">Reset</button></div>' +

    '<div id="page-service">' +
    '<div class="box"><h2>Voice Command Service</h2>' +
    '<label class="check"><input id="useService" type="checkbox"> ' +
    t('An Voice Command Service senden', 'Send to Voice Command Service') + '</label>' +
    '<div class="hint">' + t('An: Anrufe, SMS, Signal, Erinnerungen und Notizen werden über die Android-App ' +
    'Voice Command Service ausgeführt.<br>Aus: Die Uhr zeigt nur den erkannten Text.',
    'On: calls, SMS, Signal, reminders and notes are carried out by the Android app ' +
    'Voice Command Service.<br>Off: the watch only shows the recognized text.') + '</div>' +
    '<div id="panel-connection">' +
    '<label for="port">Port</label>' +
    '<input id="port" type="number" min="1024" max="32767">' +
    '<div id="portWarn" class="hint warn off">' + t('Port von 1024 bis 32767, wie in der Dienst-App.',
      'Port from 1024 to 32767, as in the service app.') + '</div>' +
    '<label for="key">' + t('Schlüssel', 'Key') + '</label>' +
    '<div class="row"><input id="key" type="password" autocomplete="off" autocapitalize="off" ' +
    'spellcheck="false"><button class="show" data-for="key" type="button">' + t('Zeigen', 'Show') + '</button></div>' +
    '<div id="keyWarn" class="hint warn off">' + t('Ein Schlüssel hat 24 Zeichen (Buchstaben und Ziffern). Steht ' +
      'noch ein alter davor? Feld leeren und neu einfügen.', 'A key has 24 characters (letters and digits). Is an ' +
      'old one still in front? Clear the field and paste again.') + '</div>' +
    '<div class="hint">' + t('Beide Werte aus der Dienst-App, Menü ⋮ → Dienst → Verbindung zur Uhr. ' +
    'Der Schlüssel lässt sich dort kopieren.', 'Both values are in the service app, menu ⋮ → Service → ' +
    'Connection to the watch. You can copy the key there.') + '</div>' +
    '</div></div>' +

    '<div class="box"><h2>' + t('Spracherkennung', 'Speech recognition') + '</h2>' +
    '<div class="hint">' + t('Wandelt deine Aufnahme in Text um.', 'Turns your recording into text.') + '</div>' +
    '<label for="stt">' + t('Anbieter', 'Provider') + '</label>' +
    '<select id="stt"><option value="pebble">' + t('Pebble-Diktat', 'Pebble dictation') + '</option>' +
    '<option value="groq">Groq</option>' +
    '<option value="server">' + t('Eigener Server', 'Own server') + '</option></select>' +

    '<div id="panel-pebble">' +
    '<div class="hint">' + t('Nutzt die Spracherkennung der Pebble-App, ohne Konto. Lokal oder Cloud stellst ' +
    'du dort ein. In der Cloud gehen deine Aufnahmen zum Erkennen an Wispr Flow. Vereinzelt wird eine falsche Sprache erkannt, ' +
    'fremde Schriften zeigt die Uhr als Rechtecke.',
    'Uses the speech recognition of the Pebble app, no account needed. Choose local or cloud there. ' +
    'In the cloud your recordings go to Wispr Flow for recognition. Now and then a wrong language is detected, ' +
    'the watch shows foreign scripts as boxes.') + '</div>' +
    '</div>' +

    '<div id="panel-groq">' +
    '<label for="groqKey">' + t('API-Schlüssel', 'API key') + '</label>' +
    '<div class="row"><input id="groqKey" type="password" autocomplete="off" autocapitalize="off" ' +
    'spellcheck="false"><button class="show" data-for="groqKey" type="button">' + t('Zeigen', 'Show') + '</button></div>' +
    '<div class="hint">' + t('Auf console.groq.com anlegen. Bleibt auf dem Handy. Deine Aufnahmen gehen ' +
    'zum Erkennen an Groq.', 'Create one at console.groq.com. Stays on the phone. Your recordings go ' +
    'to Groq for recognition.') + '</div>' +
    '<label for="groqLanguage">' + t('Gesprochene Sprache', 'Spoken language') + '</label>' +
    '<select id="groqLanguage"><option value="en">' + t('Englisch', 'English') + '</option>' +
    '<option value="de">' + t('Deutsch', 'German') + '</option>' +
    '<option value="auto">' + t('Automatisch (bei kurzen Befehlen unsicherer)',
      'Automatic (less reliable for short commands)') + '</option></select>' +
    '</div>' +

    '<div id="panel-server">' +
    '<label for="url">' + t('Server-Adresse', 'Server address') + '</label>' +
    '<input id="url" type="url" placeholder="https://…" autocomplete="off" autocapitalize="off" spellcheck="false">' +
    '<div class="hint">' + t('Dein pebble-stt-Server.', 'Your pebble-stt server.') + '</div>' +
    '<div id="urlWarn" class="hint warn off">' + t('Unverschlüsselt: Token und Aufnahmen sind im Netz lesbar. ' +
    'Besser https:// verwenden.', 'Unencrypted: token and recordings can be read on the network. ' +
    'Better use https://.') + '</div>' +
    '<label for="token">' + t('Zugangs-Token', 'Access token') + '</label>' +
    '<div class="row"><input id="token" type="password" autocomplete="off" autocapitalize="off" ' +
    'spellcheck="false"><button class="show" data-for="token" type="button">' + t('Zeigen', 'Show') + '</button></div>' +
    '<div class="hint">' + t('STT_TOKEN deines Servers. Bleibt auf dem Handy und geht nur an diesen Server.',
      'STT_TOKEN of your server. Stays on the phone and only goes to this server.') + '</div>' +
    '</div></div>' +

    '</div>' +

    '<div id="page-settings">' +
    '<div class="box"><h2>' + t('Sprache', 'Language') + '</h2>' +
    '<select id="language"><option value="auto">' + t('Wie das Handy', 'Like the phone') + '</option>' +
    '<option value="en">English</option><option value="de">Deutsch</option></select>' +
    '<div class="hint">' + t('Texte auf der Uhr und Antworten des Dienstes.',
      'Texts on the watch and answers from the service.') + '</div></div>' +

    '<div id="panel-commands" class="box"><h2>' + t('Befehle', 'Commands') + '</h2>' +
    '<label class="check"><input id="confirmCalls" type="checkbox"> ' +
    t('Anrufe bestätigen', 'Confirm calls') + '</label>' +
    '<div class="hint">' + t('An: Die Uhr fragt vor jedem Anruf, Select wählt. Aus: Ein eindeutiger Name wird ' +
    'sofort angerufen.', 'On: the watch asks before every call, Select dials. Off: a clear name is called ' +
    'right away.') + '</div>' +
    '<label class="check"><input id="twoStep" type="checkbox"> ' +
    t('Zweistufig (Ziel, dann Inhalt)', 'Two-step (target, then content)') + '</label>' +
    '<div class="hint">' + t('An: Erst das Ziel einsprechen und bestätigen (z. B. „Signal Lisa“ oder ' +
    '„Erinnerung morgen 9 Uhr“), dann den Inhalt. So wird der Empfänger vor der langen Nachricht geprüft. ' +
    'Jeder Schritt lässt sich mit Back wiederholen. Anrufe bleiben einstufig.',
    'On: first speak and confirm the target (e.g. “Signal Lisa” or “Reminder tomorrow 9”), then the content. ' +
    'This checks the recipient before the long message. Back repeats either step. Calls stay single-step.') + '</div>' +
    '</div>' +

    '<div id="panel-reminders" class="box"><h2>' + t('Erinnerungen', 'Reminders') + '</h2>' +
    '<label for="reminderDevice">' + t('Erinnerungen auf', 'Reminders on') + '</label>' +
    '<select id="reminderDevice"><option value="phone">' + t('Handy', 'Phone') + '</option>' +
    '<option value="watch">' + t('Uhr', 'Watch') + '</option></select>' +
    '<div id="countWarn" class="hint warn off">' + t('Es gibt <span id="countN"></span> Erinnerungen, auf der Uhr gehen ' +
    'höchstens 8. Erst in Voice Command Service unter Erinnerungen auf 8 reduzieren.', 'There are <span id="countN"></span> ' +
    'reminders, the watch takes at most 8. First reduce them to 8 in Voice Command Service under Reminders.') + '</div>' +
    '<div class="hint">' + t('Nur dieses Gerät meldet sich, das andere bleibt ganz still.',
      'Only this device alerts you, the other one stays completely silent.') + '</div>' +
    '<div id="panel-sound">' +
    '<label for="reminderSound">' + t('Erinnerungen klingeln mit', 'Reminders ring with') + '</label>' +
    '<select id="reminderSound"><option value="alarm">' + t('Weckerton', 'Alarm sound') + '</option>' +
    '<option value="ringtone">' + t('Klingelton', 'Ringtone') + '</option></select>' +
    '<div class="hint">' + t('Weckerton: volle Lautstärke, auch im Lautlos-Modus. Klingelton: Klingellautstärke, ' +
    'still im Lautlos-Modus.', 'Alarm sound: full volume, even in silent mode. Ringtone: ring volume, ' +
    'quiet in silent mode.') + '</div></div>' +
    '<div id="panel-watch">' +
    // Round 2 without a speaker: always vibration, no choice
    '<div' + (speaker === false ? ' class="off"' : '') + '>' +
    '<label class="check"><input id="reminderTone" type="checkbox"> ' + t('Ton', 'Sound') + '</label>' +
    '<label class="check"><input id="reminderVibe" type="checkbox"> ' + t('Vibration', 'Vibration') + '</label>' +
    '</div>' +
    '<div class="hint">' + t('Die Uhr klingelt 3× kurz, 3 s Pause, höchstens 60 s, auch im ' +
    'Ruhemodus; Back stoppt. Höchstens 8 Erinnerungen, je Minute eine. Ohne Verbindung zum Handy kommen neue und ' +
    'gelöschte erst beim nächsten Kontakt an.', 'The watch rings 3× short, 3 s pause, at most 60 s, even in ' +
    'quiet time; Back stops. At most 8 reminders, one per minute. Without a connection to the phone, new and ' +
    'deleted ones arrive with the next contact.') + '</div>' +
    '</div>' +
    '</div>' +

    '<div class="box"><h2>' + t('Auf der Uhr', 'On the watch') + '</h2>' +
    '<div' + (speaker === false ? ' class="off"' : '') + '>' +
    '<label class="check"><input id="tones" type="checkbox"> ' + t('Signaltöne', 'Sounds') + '</label>' +
    '<div class="hint">' + t('1 kurz: bereit, Aufnahme startet/stoppt<br>2 kurz: erkannt<br>' +
    '3 kurz: Nachricht verschickt<br>1 lang: Fehler<br>Bei Anrufen und im Ruhemodus still.',
    '1 short: ready, recording starts/stops<br>2 short: recognized<br>' +
    '3 short: message sent<br>1 long: error<br>Silent during calls and in quiet time.') + '</div></div>' +
    '<label class="check"><input id="touch" type="checkbox"> ' + t('Touch-Bedienung', 'Touch control') + '</label>' +
    '<div class="hint">' + t('Doppelt tippen wie Select, Vorschau mit dem Finger blättern.',
      'Double tap like Select, scroll the preview with your finger.') + '</div>' +
    '<label class="check"><input id="hints" type="checkbox"> ' + t('Tasten-Hinweise', 'Button hints') + '</label>' +
    '<div class="hint">' + t('Fußzeile, was Back und Select gerade tun, z. B. „Select: senden“.',
      'Footer saying what Back and Select do, e.g. “Select: send”.') + '</div>' +
    '<label class="check"><input id="askQuit" type="checkbox"> ' + t('Beim Schließen fragen', 'Ask before closing') + '</label>' +
    '<div class="hint">' + t('Back fragt „Beenden?“, bevor die App schließt. Aus: Back schließt sofort.',
      'Back asks “Quit?” before closing the app. Off: Back closes at once.') + '</div>' +
    '</div>' +

    '</div>' +

    '<div id="page-reset">' +
    '<div class="box"><h2>' + t('Zurücksetzen', 'Reset') + '</h2>' +
    '<button id="reset" type="button">' + t('Alle Einstellungen löschen', 'Delete all settings') + '</button>' +
    '<div class="hint">' + t('Löscht Schlüssel, Tokens und alle Werte in Dienst und Einstellungen. Deinstallieren der Uhr-App allein ' +
      'löscht sie nicht, die Pebble-App behält sie.',
      'Deletes keys, tokens and all values under Service and Settings. Uninstalling the watch app alone does not delete them, ' +
      'the Pebble app keeps them.') + '</div>' +
    '</div>' +

    '</div>' +

    '<div id="bar"><button id="save" type="button">' + t('Speichern &amp; schließen', 'Save &amp; close') + '</button></div>' +
    '<script>' +
    'var s={};try{s=JSON.parse(decodeURIComponent(location.hash.substring(1)))||{};}catch(e){}' +
    'var $=function(id){return document.getElementById(id);};' +
    '$("language").value=s.language||"auto";' +
    '$("stt").value=s.stt||"pebble";$("groqKey").value=s.groqKey||"";$("groqLanguage").value=s.groqLanguage||"' + lang + '";' +
    '$("url").value=s.url||"";$("token").value=s.token||"";' +
    '$("useService").checked=s.service===true;$("port").value=s.servicePort||1821;' +
    '$("key").value=s.serviceKey||"";$("tones").checked=s.tones!==false;$("touch").checked=s.touch!==false;$("hints").checked=s.hints!==false;' +
    '$("askQuit").checked=s.askQuit!==false;' +
    '$("confirmCalls").checked=s.confirmCalls!==false;$("twoStep").checked=s.twoStep===true;' +
    '$("reminderSound").value=s.reminderSound||"alarm";' +
    '$("reminderDevice").value=s.reminderDevice||"watch";' +
    '$("reminderTone").checked=s.reminderTone!==false;$("reminderVibe").checked=s.reminderVibe!==false;' +
    '$("countN").textContent=s.reminderCount;' +
    'function tooMany(){return $("useService").checked&&$("reminderDevice").value==="watch"&&s.reminderCount>8;}' +
    'function show(id,on){$(id).classList.toggle("off",!on);}' +
    'function update(){var d=$("stt").value;show("panel-pebble",d==="pebble");show("panel-groq",d==="groq");' +
    'show("panel-server",d==="server");show("panel-connection",$("useService").checked);show("panel-commands",$("useService").checked);' +
    'show("panel-reminders",$("useService").checked);var w=$("reminderDevice").value==="watch";' +
    'show("panel-sound",!w);show("panel-watch",w);' +
    'show("urlWarn",/^http:/i.test($("url").value.trim()));}' +
    'var pages=["service","settings","reset"];' +
    'function tab(n){for(var i=0;i<pages.length;i++){show("page-"+pages[i],pages[i]===n);' +
    '$("tab-"+pages[i]).classList.toggle("on",pages[i]===n);}}' +
    '$("tab-service").onclick=function(){tab("service");};$("tab-settings").onclick=function(){tab("settings");};' +
    '$("tab-reset").onclick=function(){tab("reset");};tab("service");' +
    // Too many for the watch: back to phone at once, the warning stays
    '$("reminderDevice").onchange=function(){var no=tooMany();if(no){this.value="phone";}show("countWarn",no);update();};' +
    // Unchecking the last one checks the other: one always stays on
    'function swap(other){return function(){if(!this.checked&&!$(other).checked){$(other).checked=true;}};}' +
    '$("reminderTone").onchange=swap("reminderVibe");$("reminderVibe").onchange=swap("reminderTone");' +
    '$("stt").onchange=update;$("useService").onchange=update;$("url").oninput=update;' +
    '$("reminderDevice").onchange.call($("reminderDevice"));' +
    // Hints behind an i at the closest heading above; warnings stay visible
    'function infoTarget(h){for(var e=h;e&&e.id!=="bar";e=e.parentElement){' +
    'for(var p=e.previousElementSibling;p;p=p.previousElementSibling){if(p.tagName==="LABEL"||p.tagName==="H2"){return p;}}}' +
    'return null;}' +
    'var hs=document.querySelectorAll(".hint");for(var i=0;i<hs.length;i++){(function(h){' +
    'if(h.classList.contains("warn")){return;}var t=infoTarget(h);if(!t){return;}h.classList.add("off");' +
    'if(!t.infoHints){t.infoHints=[];var i=document.createElement("span");i.className="info";i.textContent="i";' +
    'i.onclick=function(ev){ev.preventDefault();ev.stopPropagation();var open=i.classList.toggle("open");' +
    'for(var k=0;k<t.infoHints.length;k++){t.infoHints[k].classList.toggle("off",!open);}};t.appendChild(i);}' +
    't.infoHints.push(h);})(hs[i]);}' +
    'var b=document.querySelectorAll(".show");for(var i=0;i<b.length;i++){b[i].onclick=function(){' +
    'var t=$(this.getAttribute("data-for"));var hidden=t.type==="password";' +
    't.type=hidden?"text":"password";this.textContent=hidden?"' + t('Verbergen', 'Hide') + '":"' + t('Zeigen', 'Show') + '";};}' +
    // Tapping selects everything: pasting replaces the old key instead of extending it
    '$("key").onfocus=function(){var e=this;setTimeout(function(){e.select();},0);};' +
    'function keyOk(){var k=$("key").value.trim();return k===""||/^[a-z0-9]{24}$/.test(k);}' +
    '$("key").oninput=function(){show("keyWarn",!keyOk());};' +
    '$("save").onclick=function(){var p=parseInt($("port").value,10);' +
    'if($("useService").checked&&!(p>=1024&&p<=32767)){tab("service");show("portWarn",true);$("port").focus();return;}' +
    'if($("useService").checked&&!keyOk()){tab("service");show("keyWarn",true);$("key").focus();return;}' +
    'if(tooMany()){tab("settings");show("countWarn",true);$("countWarn").scrollIntoView();return;}' +
    'var r={language:$("language").value,stt:$("stt").value,groqKey:$("groqKey").value.trim(),' +
    'groqLanguage:$("groqLanguage").value,url:$("url").value.trim(),token:$("token").value.trim(),' +
    'service:$("useService").checked,servicePort:parseInt($("port").value,10)||1821,' +
    'serviceKey:$("key").value.trim(),tones:$("tones").checked,touch:$("touch").checked,hints:$("hints").checked,' +
    'askQuit:$("askQuit").checked,' +
    'confirmCalls:$("confirmCalls").checked,twoStep:$("twoStep").checked,reminderSound:$("reminderSound").value,' +
    'reminderDevice:$("reminderDevice").value,reminderTone:$("reminderTone").checked,' +
    'reminderVibe:$("reminderVibe").checked};' +
    'location.href="pebblejs://close#"+encodeURIComponent(JSON.stringify(r));};' +
    // Tap twice instead of confirm(): dialogs do not work in every webview
    '$("reset").onclick=function(){if(this.getAttribute("data-sure")){' +
    'location.href="pebblejs://close#"+encodeURIComponent(JSON.stringify({reset:true}));return;}' +
    'this.setAttribute("data-sure","1");this.textContent="' + t('Wirklich löschen? Nochmal tippen', 'Really delete? Tap again') + '";};' +
    '</script></body></html>';
};
