// Draws the ancient coin item texture (design AB-9, v1.37): two worn, slightly uneven old gold coins with a stamped
// profile and green patina at the rim. No libraries needed (writes the PNG itself).
// Usage (in Source/TradeExpansion): node tools/icon/genancientcoin.js src/main/resources/assets/ak_trade_expansion/textures/item/ancient_coin.png
const fs = require('fs');
const zlib = require('zlib');

const W = 16;
const px = Array.from({ length: W }, () => Array(W).fill(null));
const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16), 255];
const C = {
  outline: hex('#3A2A0E'), gold: hex('#C9952B'), light: hex('#F0CF6A'), dark: hex('#8E6416'),
  stamp: hex('#7A5512'), patina: hex('#5E8A62'), patinaLight: hex('#7FA97F'),
};
const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < W) px[y][x] = c; };

// A slightly squashed disc: rows of [x0, x1] from the centre (cx, cy) with radius r.
function disc(cx, cy, r) {
  for (let y = -r; y <= r; y++) {
    for (let x = -r; x <= r; x++) {
      const d = Math.sqrt(x * x * 1.0 + y * y * 1.08);
      if (d > r + 0.35) continue;
      const edge = d > r - 0.75;
      let c = edge ? C.outline : C.gold;
      if (!edge && x + y < -r / 2) c = C.light;
      if (!edge && x + y > r * 0.9) c = C.dark;
      set(cx + x, cy + y, c);
    }
  }
}

// back coin (upper right)
disc(10, 5, 4);
set(9, 3, C.stamp); set(10, 3, C.stamp); set(11, 4, C.stamp); set(11, 6, C.stamp); set(9, 7, C.stamp);
set(13, 4, C.patina); set(13, 5, C.patina); set(12, 8, C.patina);
// front coin (lower left)
disc(6, 10, 5);
// stamped profile: a head facing right
for (const [x, y] of [[5, 7], [6, 7], [4, 8], [7, 8], [4, 9], [8, 9], [5, 10], [8, 10], [5, 11], [7, 11], [5, 12], [6, 12]]) set(x, y, C.stamp);
set(6, 9, C.dark); set(7, 9, C.light);
// worn dots around the rim
for (const [x, y] of [[3, 10], [9, 10], [6, 6], [6, 14]]) set(x, y, C.dark);
// green patina in the lower part
set(3, 12, C.patina); set(4, 13, C.patina); set(5, 14, C.patinaLight); set(8, 13, C.patina); set(9, 12, C.patinaLight); set(2, 11, C.patina);

const raw = Buffer.alloc(W * (W * 4 + 1));
for (let y = 0; y < W; y++) {
  raw[y * (W * 4 + 1)] = 0;
  for (let x = 0; x < W; x++) {
    const c = px[y][x] || [0, 0, 0, 0];
    for (let k = 0; k < 4; k++) raw[y * (W * 4 + 1) + 1 + x * 4 + k] = c[k];
  }
}
const crcTable = Array.from({ length: 256 }, (_, n) => { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320 ^ (c >>> 1) : c >>> 1; return c >>> 0; });
const crc = buf => { let c = 0xFFFFFFFF; for (const b of buf) c = crcTable[(c ^ b) & 0xFF] ^ (c >>> 8); return (c ^ 0xFFFFFFFF) >>> 0; };
const chunk = (type, data) => {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  const td = Buffer.concat([Buffer.from(type), data]);
  const c = Buffer.alloc(4); c.writeUInt32BE(crc(td));
  return Buffer.concat([len, td, c]);
};
const ihdr = Buffer.alloc(13);
ihdr.writeUInt32BE(W, 0); ihdr.writeUInt32BE(W, 4); ihdr[8] = 8; ihdr[9] = 6; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
const png = Buffer.concat([Buffer.from([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]), chunk('IHDR', ihdr),
  chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
fs.writeFileSync(process.argv[2], png);
console.log('wrote', process.argv[2], W + 'x' + W);
