// Request to Groq: Groq wants an audio file as a multipart form, the watch delivers
// raw PCM (16 bit, mono).

var URL = 'https://api.groq.com/openai/v1/audio/transcriptions';
var MODEL = 'whisper-large-v3-turbo';
var BOUNDARY = 'VoiceCommandAudioBoundary7f3a';
var WAV_HEADER_BYTES = 44;

function asciiBytes(text) {
  var bytes = new Uint8Array(text.length);
  for (var i = 0; i < text.length; i++) {
    bytes[i] = text.charCodeAt(i);
  }
  return bytes;
}

function wavHeader(pcmBytes, sampleRate) {
  var header = new Uint8Array(WAV_HEADER_BYTES);
  var view = new DataView(header.buffer);
  header.set(asciiBytes('RIFF'), 0);
  view.setUint32(4, 36 + pcmBytes, true);
  header.set(asciiBytes('WAVEfmt '), 8);
  view.setUint32(16, 16, true);
  view.setUint16(20, 1, true);               // PCM
  view.setUint16(22, 1, true);               // mono
  view.setUint32(24, sampleRate, true);
  view.setUint32(28, sampleRate * 2, true);
  view.setUint16(32, 2, true);
  view.setUint16(34, 16, true);
  header.set(asciiBytes('data'), 36);
  view.setUint32(40, pcmBytes, true);
  return header;
}

function field(name, value) {
  return '--' + BOUNDARY + '\r\nContent-Disposition: form-data; name="' + name + '"\r\n\r\n' + value + '\r\n';
}

function buildRequest(pcm, sampleRate, language) {
  var head = asciiBytes(
    field('model', MODEL) +
    field('response_format', 'json') +
    (language === 'auto' ? '' : field('language', language)) +
    '--' + BOUNDARY + '\r\nContent-Disposition: form-data; name="file"; filename="aufnahme.wav"\r\n' +
    'Content-Type: audio/wav\r\n\r\n');
  var tail = asciiBytes('\r\n--' + BOUNDARY + '--\r\n');
  var body = new Uint8Array(head.length + WAV_HEADER_BYTES + pcm.length + tail.length);
  body.set(head, 0);
  body.set(wavHeader(pcm.length, sampleRate), head.length);
  body.set(pcm, head.length + WAV_HEADER_BYTES);
  body.set(tail, head.length + WAV_HEADER_BYTES + pcm.length);
  return { contentType: 'multipart/form-data; boundary=' + BOUNDARY, body: body };
}

module.exports = { URL: URL, buildRequest: buildRequest };
