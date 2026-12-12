// Draws the waybill item texture (design C-7): a 16x16 cream paper tag with written lines, a string through its hole and
// a red seal. No libraries needed (writes the PNG itself).
// Usage (in Source/TradeExpansion): node tools/icon/genwaybill.js src/main/resources/assets/ak_trade_expansion/textures/item/waybill.png
const fs = require('fs');
const zlib = require('zlib');

const W = 16;
const px = Array.from({ length: W }, () => Array(W).fill(null));
const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16), 255];
const C = {
  outline: hex('#4A3B22'), paper: hex('#F2E8CC'), paperLight: hex('#FFF8E2'), paperDark: hex('#D6C79E'),
  ink: hex('#3B4A6B'), inkLight: hex('#6A7A9A'),
  seal: hex('#B8322A'), sealLight: hex('#E05A48'), sealDark: hex('#7E1E18'),
  string: hex('#8A5A2E'), stringLight: hex('#B07A44'), hole: hex('#9C8A60'),
};
const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < W) px[y][x] = c; };
const rect = (x0, y0, x1, y1, c) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c); };

// paper tag (cut corners at the top)
rect(3, 3, 13, 14, C.paper);
rect(4, 2, 12, 2, C.paper);
rect(3, 3, 3, 14, C.paperLight); rect(4, 2, 12, 2, C.paperLight);
rect(4, 14, 13, 14, C.paperDark); rect(13, 4, 13, 14, C.paperDark);
// outline
for (let x = 4; x <= 12; x++) set(x, 1, C.outline);
set(3, 2, C.outline); set(13, 2, C.outline);
for (let y = 3; y <= 14; y++) { set(2, y, C.outline); set(14, y, C.outline); }
for (let x = 3; x <= 13; x++) set(x, 15, C.outline);
// hole and string
set(8, 3, C.hole);
set(8, 0, C.string); set(9, 0, C.stringLight); set(7, 1, C.string); set(9, 1, C.string); set(8, 2, C.string);
set(10, 0, C.string); set(11, 0, C.stringLight);
// written lines
rect(5, 6, 11, 6, C.ink); rect(5, 8, 10, 8, C.inkLight); rect(5, 10, 9, 10, C.inkLight);
// red seal (bottom right)
rect(9, 11, 12, 13, C.seal); rect(10, 10, 11, 10, C.seal); set(12, 11, C.sealDark);
set(9, 11, C.sealLight); set(10, 10, C.sealLight); set(12, 13, C.sealDark); set(11, 13, C.sealDark);
set(10, 12, C.sealLight); set(11, 12, C.sealDark);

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
