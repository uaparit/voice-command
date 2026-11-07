// Compare versions like "1.12.0"; missing parts count as 0.

function isOlder(version, minimum) {
  var a = String(version).split('.');
  var b = String(minimum).split('.');
  for (var i = 0; i < Math.max(a.length, b.length); i++) {
    var x = parseInt(a[i], 10) || 0;
    var y = parseInt(b[i], 10) || 0;
    if (x !== y) {
      return x < y;
    }
  }
  return false;
}

module.exports = { isOlder: isOlder };
