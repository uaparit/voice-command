// HMAC-SHA256 for logging in to the service; counterpart: RequestAuth.java.

var K = [
  0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
  0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
  0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
  0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
  0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
  0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
  0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
  0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2
];

function rotr(x, n) {
  return (x >>> n) | (x << (32 - n));
}

function sha256(bytes) {
  var h = [0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19];
  var padded = bytes.concat([0x80]);
  while (padded.length % 64 !== 56) {
    padded.push(0);
  }
  var high = Math.floor(bytes.length / 0x20000000);
  var low = (bytes.length * 8) >>> 0;
  padded.push(high >>> 24, (high >>> 16) & 255, (high >>> 8) & 255, high & 255,
    low >>> 24, (low >>> 16) & 255, (low >>> 8) & 255, low & 255);
  var w = [];
  for (var pos = 0; pos < padded.length; pos += 64) {
    var i;
    for (i = 0; i < 16; i++) {
      var p = pos + i * 4;
      w[i] = (padded[p] << 24) | (padded[p + 1] << 16) | (padded[p + 2] << 8) | padded[p + 3];
    }
    for (i = 16; i < 64; i++) {
      var s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >>> 3);
      var s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >>> 10);
      w[i] = (w[i - 16] + s0 + w[i - 7] + s1) | 0;
    }
    var v = h.slice();
    for (i = 0; i < 64; i++) {
      var e = v[4];
      var a = v[0];
      var t1 = (v[7] + (rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25)) + ((e & v[5]) ^ (~e & v[6])) + K[i] + w[i]) | 0;
      var t2 = ((rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22)) + ((a & v[1]) ^ (a & v[2]) ^ (v[1] & v[2]))) | 0;
      v = [(t1 + t2) | 0, a, v[1], v[2], (v[3] + t1) | 0, e, v[5], v[6]];
    }
    for (i = 0; i < 8; i++) {
      h[i] = (h[i] + v[i]) | 0;
    }
  }
  var out = [];
  for (var j = 0; j < 8; j++) {
    out.push(h[j] >>> 24, (h[j] >>> 16) & 255, (h[j] >>> 8) & 255, h[j] & 255);
  }
  return out;
}

function utf8(text) {
  var bytes = [];
  var encoded = unescape(encodeURIComponent(text));
  for (var i = 0; i < encoded.length; i++) {
    bytes.push(encoded.charCodeAt(i));
  }
  return bytes;
}

function hex(bytes) {
  var out = '';
  for (var i = 0; i < bytes.length; i++) {
    out += (bytes[i] < 16 ? '0' : '') + bytes[i].toString(16);
  }
  return out;
}

function hmac(key, message) {
  var k = utf8(key);
  if (k.length > 64) {
    k = sha256(k);
  }
  var inner = [];
  var outer = [];
  for (var i = 0; i < 64; i++) {
    var b = i < k.length ? k[i] : 0;
    inner.push(b ^ 0x36);
    outer.push(b ^ 0x5c);
  }
  return hex(sha256(outer.concat(sha256(inner.concat(utf8(message))))));
}

function proof(key, clientNonce, nonce) {
  return hmac(key, 'server|' + clientNonce + '|' + nonce);
}

function header(key, nonce, path, body) {
  return 'VoiceCommand ' + nonce + ' ' + hmac(key, 'client|' + nonce + '|' + path + '|' + body);
}

module.exports = { hmac: hmac, proof: proof, header: header };
