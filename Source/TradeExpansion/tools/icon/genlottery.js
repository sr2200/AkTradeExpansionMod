// Draws the lottery item textures (design X): the lottery ticket (a red-and-cream ticket with a perforated stub and
// printed digits) and the scratch card (a blue card with a silver scratch-off panel, half scratched to show a gold star).
// No libraries needed (writes the PNGs itself).
// Usage (in Source/TradeExpansion): node tools/icon/genlottery.js src/main/resources/assets/ak_trade_expansion/textures/item
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const W = 16;
const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16), 255];

function canvas() {
  const px = Array.from({ length: W }, () => Array(W).fill(null));
  const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < W) px[y][x] = c; };
  const rect = (x0, y0, x1, y1, c) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c); };
  return { px, set, rect };
}

function ticket() {
  const { px, set, rect } = canvas();
  const C = {
    outline: hex('#5A2018'), paper: hex('#F6EBCF'), paperLight: hex('#FFF9E6'), paperDark: hex('#D9C79A'),
    red: hex('#C0392B'), redLight: hex('#E0604E'), redDark: hex('#86241A'), ink: hex('#2E2A26'), gold: hex('#E8B530'),
  };
  // body (a wide ticket, slightly tilted by drawing it in two steps)
  rect(1, 4, 14, 12, C.paper);
  rect(1, 4, 14, 4, C.paperLight); rect(1, 12, 14, 12, C.paperDark);
  // red header band
  rect(1, 5, 14, 6, C.red); rect(1, 5, 14, 5, C.redLight);
  set(3, 5, C.gold); set(12, 5, C.gold);
  // stub on the left, perforated line
  rect(1, 7, 3, 11, C.paperLight);
  for (let y = 4; y <= 12; y += 2) set(4, y, C.paperDark);
  // digits "7 7 7"
  const digit7 = (x, y) => { rect(x, y, x + 1, y, C.ink); set(x + 1, y + 1, C.ink); set(x, y + 2, C.ink); set(x, y + 3, C.ink); };
  digit7(6, 8); digit7(9, 8); digit7(12, 8);
  // small seal on the stub
  set(2, 9, C.red); set(2, 10, C.redDark); set(1, 9, C.redLight);
  // outline
  for (let x = 1; x <= 14; x++) { set(x, 3, C.outline); set(x, 13, C.outline); }
  for (let y = 4; y <= 12; y++) { set(0, y, C.outline); set(15, y, C.outline); }
  return px;
}

function scratch() {
  const { px, set, rect } = canvas();
  const C = {
    outline: hex('#1E2E52'), card: hex('#3D67B8'), cardLight: hex('#6A90D8'), cardDark: hex('#2A4A8A'),
    silver: hex('#B8BCC4'), silverLight: hex('#DCDFE4'), silverDark: hex('#8C9099'),
    under: hex('#FFF4D0'), gold: hex('#F2C232'), goldDark: hex('#B88A12'), flake: hex('#9EA3AC'),
  };
  // card
  rect(2, 1, 13, 14, C.card);
  rect(2, 1, 13, 1, C.cardLight); rect(2, 1, 2, 14, C.cardLight);
  rect(3, 14, 13, 14, C.cardDark); rect(13, 2, 13, 14, C.cardDark);
  // title stripe
  rect(4, 3, 11, 3, C.gold);
  // scratch panel: silver, with the lower-left half scratched off showing a star on cream
  rect(4, 5, 11, 12, C.silver);
  rect(4, 5, 11, 5, C.silverLight); rect(11, 6, 11, 12, C.silverDark);
  rect(4, 8, 8, 12, C.under); rect(4, 7, 6, 7, C.under);
  // star
  set(6, 8, C.gold); rect(4, 9, 8, 9, C.gold); rect(5, 10, 7, 10, C.gold); set(5, 11, C.gold); set(7, 11, C.gold);
  set(6, 10, C.goldDark); set(4, 11, C.goldDark); set(8, 11, C.goldDark);
  // flakes of the scratched coating
  set(9, 12, C.flake); set(10, 13, C.flake); set(8, 7, C.flake);
  // outline
  for (let x = 2; x <= 13; x++) { set(x, 0, C.outline); set(x, 15, C.outline); }
  for (let y = 1; y <= 14; y++) { set(1, y, C.outline); set(14, y, C.outline); }
  return px;
}

function png(px) {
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
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]), chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

const dir = process.argv[2];
for (const [name, draw] of [['lottery_ticket', ticket], ['scratch_card', scratch]]) {
  const file = path.join(dir, name + '.png');
  fs.writeFileSync(file, png(draw()));
  console.log('wrote', file, W + 'x' + W);
}
