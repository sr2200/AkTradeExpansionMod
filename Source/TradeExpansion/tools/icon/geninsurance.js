// Draws the expedition insurance item texture (design AB-25, v1.75): the parchment of the expedition permit with a green shield
// and a red wax seal. No libraries needed (writes the PNG itself).
// Usage (in Source/TradeExpansion): node tools/icon/geninsurance.js src/main/resources/assets/ak_trade_expansion/textures/item/expedition_insurance.png
const fs = require('fs');
const zlib = require('zlib');

const W = 16;
const px = Array.from({ length: W }, () => Array(W).fill(null));
const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16), 255];
const C = {
  outline: hex('#5A4426'), paper: hex('#EBDDB4'), paperLight: hex('#F8EFD2'), paperDark: hex('#CDB985'), ink: hex('#8A7448'),
  seal: hex('#B3272D'), sealLight: hex('#E0626A'), sealDark: hex('#701820'),
  shield: hex('#3E9A55'), shieldLight: hex('#7CCB8C'), shieldDark: hex('#1F5A30'), cross: hex('#F4F4F0'),
};
const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < W) px[y][x] = c; };
const rect = (x0, y0, x1, y1, c) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c); };

// parchment with rolled ends
rect(2, 1, 13, 14, C.outline);
rect(3, 2, 12, 13, C.paper);
rect(3, 2, 12, 2, C.paperLight); rect(3, 13, 12, 13, C.paperDark); rect(12, 3, 12, 12, C.paperDark);
rect(1, 1, 1, 2, C.outline); rect(14, 1, 14, 2, C.outline); rect(1, 13, 1, 14, C.outline); rect(14, 13, 14, 14, C.outline);
// shield with a cross
rect(4, 3, 10, 6, C.shieldDark); rect(5, 7, 9, 7, C.shieldDark); rect(6, 8, 8, 8, C.shieldDark);
rect(5, 4, 9, 6, C.shield); rect(6, 7, 8, 7, C.shield); rect(5, 4, 6, 4, C.shieldLight); set(5, 5, C.shieldLight);
rect(7, 4, 7, 7, C.cross); rect(6, 5, 8, 5, C.cross);
// writing
rect(4, 10, 8, 10, C.ink); rect(4, 12, 7, 12, C.ink);
// wax seal
rect(9, 9, 12, 12, C.seal); set(9, 9, C.paper); set(12, 9, C.paperDark); set(9, 12, C.paper); set(12, 12, C.paperDark);
set(10, 9, C.sealLight); set(9, 10, C.sealLight); set(10, 10, C.sealLight); set(12, 11, C.sealDark); set(11, 12, C.sealDark); set(11, 11, C.sealDark);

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
