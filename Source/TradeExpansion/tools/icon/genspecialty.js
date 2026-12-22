// Draws the item textures of the regional specialties (design W-3), 16x16 each. No libraries needed (writes the PNGs
// itself).
// Usage (in Source/TradeExpansion): node tools/icon/genspecialty.js src/main/resources/assets/ak_trade_expansion/textures/item
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const W = 16;
const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16), 255];

function canvas() {
  const px = Array.from({ length: W }, () => Array(W).fill(null));
  const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < W) px[y][x] = c; };
  const rect = (x0, y0, x1, y1, c) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c); };
  const ellipse = (cx, cy, rx, ry, c) => {
    for (let y = 0; y < W; y++) for (let x = 0; x < W; x++) {
      const dx = (x + 0.5 - cx) / rx, dy = (y + 0.5 - cy) / ry;
      if (dx * dx + dy * dy <= 1) set(x, y, c);
    }
  };
  // Outlines every drawn pixel that touches an empty one with the given colour (on the empty side).
  const outline = c => {
    const copy = px.map(r => r.slice());
    for (let y = 0; y < W; y++) for (let x = 0; x < W; x++) {
      if (copy[y][x]) continue;
      const n = [[1, 0], [-1, 0], [0, 1], [0, -1]].some(([dx, dy]) => copy[y + dy] && copy[y + dy][x + dx]);
      if (n) set(x, y, c);
    }
  };
  return { px, set, rect, ellipse, outline };
}

const DRAW = {
  // A cloth pouch of red-orange spices, tied with a string, a little heap spilling in front.
  spice(c) {
    const C = { bag: hex('#C9A26B'), bagLight: hex('#E3C48E'), bagDark: hex('#94703F'), tie: hex('#6B3A1E'),
      spice: hex('#D2481E'), spiceLight: hex('#F07A2E'), spiceDark: hex('#8E2A10'), out: hex('#3E2A14') };
    c.ellipse(8, 10.5, 5, 4.5, C.bag);
    c.rect(6, 3, 10, 6, C.bag);
    c.rect(5, 2, 11, 3, C.spice); c.rect(6, 1, 10, 1, C.spiceLight); c.set(8, 2, C.spiceDark); c.set(10, 2, C.spiceDark);
    c.rect(6, 5, 10, 5, C.tie);
    c.rect(4, 8, 5, 12, C.bagLight); c.rect(11, 9, 12, 13, C.bagDark); c.rect(6, 14, 11, 14, C.bagDark);
    c.outline(C.out);
    c.set(2, 14, C.spice); c.set(3, 14, C.spiceLight); c.set(3, 13, C.spice); c.set(1, 14, C.spiceDark);
  },
  // A wedge of yellow cheese with holes: the cut face in front, the rind on the right.
  cheese(c) {
    const C = { face: hex('#FFD95A'), light: hex('#FFEB9A'), dark: hex('#D9A62E'), hole: hex('#B88420'), rind: hex('#E39A2A'), out: hex('#5E4012') };
    for (let y = 3; y <= 12; y++) {
      const left = Math.round(13 - (y - 3) * 11 / 9);
      c.rect(left, y, 13, y, C.face);
      c.set(left, y, C.light); if (left + 1 <= 12) c.set(left + 1, y, C.light);
    }
    c.rect(14, 4, 14, 13, C.rind); c.rect(3, 13, 14, 13, C.dark);
    c.set(9, 10, C.hole); c.set(10, 10, C.hole); c.set(6, 11, C.hole); c.set(11, 7, C.hole); c.set(12, 11, C.hole); c.set(12, 5, C.hole);
    c.set(10, 9, C.dark); c.set(11, 8, C.dark);
    c.outline(C.out);
  },
  // A folded bolt of cloth, dyed in bands of indigo and madder.
  dyed_cloth(c) {
    const C = { a: hex('#3E5BA8'), aLight: hex('#5E7BC8'), b: hex('#C04A3A'), bLight: hex('#E06A54'), c: hex('#E8B84A'), fold: hex('#2A3E78'), out: hex('#1E2338') };
    c.rect(2, 4, 13, 12, C.a);
    for (let y = 4; y <= 12; y++) { c.set(5, y, C.b); c.set(6, y, C.bLight); c.set(9, y, C.c); c.set(12, y, C.b); }
    c.rect(2, 4, 13, 4, C.aLight); c.rect(2, 12, 13, 12, C.fold);
    c.rect(2, 8, 13, 8, C.fold);
    c.rect(3, 13, 12, 13, C.a); c.set(6, 13, C.bLight); c.set(9, 13, C.c);
    c.outline(C.out);
  },
  // A rolled white-and-grey pelt.
  fur(c) {
    const C = { fur: hex('#ECECEC'), furLight: hex('#FFFFFF'), furDark: hex('#B8BCC4'), shade: hex('#8E949E'), tie: hex('#7A4E2A'), out: hex('#3A3E46') };
    c.ellipse(8, 8.5, 6.5, 5, C.fur);
    c.ellipse(7, 7, 4, 2.5, C.furLight);
    c.rect(3, 11, 13, 12, C.furDark); c.set(12, 10, C.furDark); c.set(13, 9, C.shade);
    c.rect(5, 4, 5, 13, C.tie); c.rect(11, 4, 11, 13, C.tie);
    c.set(2, 8, C.shade); c.set(14, 8, C.shade);
    c.outline(C.out);
    c.set(4, 6, C.furDark); c.set(9, 5, C.furDark); c.set(8, 10, C.shade);
  },
  // A glass jar of red berry jam with a cloth lid.
  berry_jam(c) {
    const C = { glass: hex('#CFE4EA'), jam: hex('#A0182E'), jamLight: hex('#D23448'), jamDark: hex('#6A0E1E'), lid: hex('#E8DCC0'), lidDark: hex('#B8A47A'), string: hex('#8A5A2E'), out: hex('#2E2024') };
    c.rect(4, 5, 11, 14, C.glass);
    c.rect(5, 7, 10, 13, C.jam); c.rect(5, 7, 6, 12, C.jamLight); c.rect(9, 9, 10, 13, C.jamDark);
    c.rect(3, 2, 12, 4, C.lid); c.rect(3, 4, 12, 4, C.lidDark); c.set(3, 5, C.lid); c.set(12, 5, C.lid);
    c.rect(4, 4, 11, 4, C.string);
    c.set(7, 10, C.jamLight); c.set(8, 8, C.jamDark);
    c.outline(C.out);
  },
  // A small heap of roasted coffee beans.
  coffee_beans(c) {
    const C = { bean: hex('#6B3E1E'), light: hex('#9A6234'), dark: hex('#3E200C'), crease: hex('#2A1406'), out: hex('#1E0E04') };
    const bean = (x, y) => {
      c.ellipse(x, y, 2.6, 2, C.bean);
      c.set(Math.floor(x) - 1, Math.floor(y) - 1, C.light);
      c.set(Math.floor(x) - 1, Math.floor(y), C.crease); c.set(Math.floor(x), Math.floor(y), C.crease); c.set(Math.floor(x) + 1, Math.floor(y) - 1, C.crease);
    };
    bean(5, 12); bean(10, 12.5); bean(7.5, 9); bean(12.5, 9); bean(4, 8); bean(9.5, 5.5);
    c.outline(C.out);
  },
  // A bundle of green herbs tied with twine.
  herbs(c) {
    const C = { leaf: hex('#4E9A3A'), leafLight: hex('#7CC45A'), leafDark: hex('#2E6A24'), stem: hex('#6E8A3A'), twine: hex('#C9A26B'), flower: hex('#B47AD8'), out: hex('#1C3016') };
    c.rect(7, 9, 8, 14, C.stem); c.set(6, 14, C.stem); c.set(9, 14, C.stem);
    c.ellipse(5, 5, 2.5, 3, C.leaf); c.ellipse(10.5, 4.5, 2.5, 3, C.leaf); c.ellipse(8, 3, 2, 2.5, C.leafLight);
    c.ellipse(4, 9, 2, 1.5, C.leafDark); c.ellipse(11.5, 8.5, 2, 1.5, C.leafDark);
    c.set(4, 4, C.leafLight); c.set(10, 3, C.leafLight); c.set(8, 1, C.flower); c.set(5, 2, C.flower); c.set(12, 2, C.flower);
    c.rect(6, 10, 9, 11, C.twine);
    c.outline(C.out);
  },
  // A lustrous white pearl on an open shell.
  pearl(c) {
    const C = { shell: hex('#D9B7A0'), shellLight: hex('#F2D8C4'), shellDark: hex('#A88070'), pearl: hex('#F4F2EE'), pearlLight: hex('#FFFFFF'),
      pearlShade: hex('#C8CCD8'), pearlPink: hex('#EAD8E0'), out: hex('#4A3438') };
    c.ellipse(8, 11.5, 6.5, 3.5, C.shell);
    for (let x = 2; x <= 14; x += 2) c.set(x, 12, C.shellDark);
    c.rect(3, 14, 13, 14, C.shellDark); c.rect(4, 9, 12, 9, C.shellLight);
    c.ellipse(8, 7, 3.6, 3.6, C.pearl);
    c.set(6, 5, C.pearlLight); c.set(7, 5, C.pearlLight); c.set(6, 6, C.pearlLight);
    c.set(10, 8, C.pearlShade); c.set(9, 9, C.pearlShade); c.set(10, 9, C.pearlShade); c.set(8, 9, C.pearlPink); c.set(10, 7, C.pearlPink);
    c.outline(C.out);
  },
  // v1.40 (Nether): two glowing red-orange peppers with green stems, a flame-coloured tip.
  blaze_pepper(c) {
    const C = { red: hex('#D8361C'), light: hex('#FF7A2E'), dark: hex('#8E1A0C'), tip: hex('#FFD040'), stem: hex('#4E8A2A'), stemDark: hex('#2E5A1A'), out: hex('#3A0C06') };
    // the back pepper, leaning right
    for (let i = 0; i <= 8; i++) c.rect(9 + Math.round(i * 0.35), 4 + i, 11 + Math.round(i * 0.35), 4 + i, C.dark);
    c.rect(10, 3, 11, 3, C.stemDark); c.set(11, 2, C.stemDark);
    // the front pepper, curving to the lower left
    for (let i = 0; i <= 9; i++) {
      const x = 5 - Math.round(i * 0.25) + (i > 6 ? -1 : 0);
      c.rect(x, 5 + i, x + 3 - (i > 7 ? 1 : 0), 5 + i, C.red);
      c.set(x + 1, 5 + i, C.light);
    }
    c.set(3, 14, C.tip); c.set(2, 14, C.tip);
    c.rect(5, 3, 8, 4, C.stem); c.set(7, 2, C.stem); c.set(8, 1, C.stemDark);
    c.outline(C.out);
  },
  // v1.40 (Nether): a crimson truffle, a knobbly red-brown lump with glowing spots, on a little warped leaf.
  crimson_truffle(c) {
    const C = { body: hex('#8E2430'), light: hex('#C24452'), dark: hex('#5A121C'), spot: hex('#FF9A5A'), leaf: hex('#1E9A8A'), leafDark: hex('#14645A'), out: hex('#2A060C') };
    c.ellipse(4, 13, 3, 1.5, C.leaf); c.ellipse(12, 13.5, 3, 1.2, C.leafDark);
    c.ellipse(8, 8.5, 5.5, 5, C.body);
    c.ellipse(6, 6.5, 2.5, 2, C.light);
    c.ellipse(10.5, 11, 3, 2, C.dark);
    c.set(4, 9, C.dark); c.set(12, 6, C.dark); c.set(8, 4, C.light);
    c.set(7, 9, C.spot); c.set(10, 7, C.spot); c.set(5, 11, C.spot); c.set(11, 9, C.spot);
    c.outline(C.out);
  },
  // v1.40 (End): a jar of candied chorus fruit, purple pieces in syrup, a cloth lid tied with string.
  chorus_candy(c) {
    const C = { glass: hex('#D8D0E8'), glassShade: hex('#A898C0'), syrup: hex('#E8C870'), fruit: hex('#9A5AB8'), fruitLight: hex('#C88AE0'),
      fruitDark: hex('#5E2E78'), lid: hex('#E8E0F0'), tie: hex('#7A4A9A'), out: hex('#2A1838') };
    c.rect(4, 5, 11, 14, C.glass);
    c.rect(4, 7, 11, 14, C.syrup);
    c.set(5, 8, C.fruit); c.set(6, 8, C.fruitLight); c.set(8, 9, C.fruit); c.set(9, 9, C.fruitDark); c.set(10, 8, C.fruit);
    c.set(5, 11, C.fruitDark); c.set(6, 11, C.fruit); c.set(8, 12, C.fruitLight); c.set(9, 12, C.fruit); c.set(10, 11, C.fruit);
    c.set(6, 13, C.fruit); c.set(9, 13, C.fruitDark);
    c.rect(4, 5, 4, 14, C.glassShade); c.rect(11, 5, 11, 14, C.glassShade);
    c.rect(3, 2, 12, 3, C.lid); c.rect(5, 1, 10, 1, C.lid); c.rect(4, 4, 11, 4, C.tie);
    c.outline(C.out);
  },
  // v1.40 (End): void glasswork, a small faceted vase of pale purple glass with a dark star inside.
  ender_glass(c) {
    const C = { glass: hex('#B8A0E0'), light: hex('#E8DCFF'), dark: hex('#6A4AA0'), core: hex('#1E1030'), star: hex('#7AE8D0'), out: hex('#1A0E2A') };
    c.ellipse(8, 10, 5, 4.5, C.glass);
    c.rect(6, 3, 9, 6, C.glass); c.rect(5, 2, 10, 2, C.light);
    c.ellipse(8, 10.5, 2.5, 2, C.core);
    c.set(8, 10, C.star); c.set(7, 10, C.star); c.set(8, 11, C.star); c.set(9, 9, C.star);
    c.rect(4, 8, 4, 11, C.light); c.set(5, 7, C.light); c.set(6, 4, C.light);
    c.rect(12, 9, 12, 12, C.dark); c.rect(6, 14, 10, 14, C.dark); c.set(9, 5, C.dark);
    c.outline(C.out);
  },
};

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
  ihdr.writeUInt32BE(W, 0); ihdr.writeUInt32BE(W, 4); ihdr[8] = 8; ihdr[9] = 6;
  return Buffer.concat([Buffer.from([0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A]), chunk('IHDR', ihdr),
    chunk('IDAT', zlib.deflateSync(raw, { level: 9 })), chunk('IEND', Buffer.alloc(0))]);
}

const dir = process.argv[2];
if (!dir) { console.error('usage: node genspecialty.js <texture dir>'); process.exit(1); }
for (const [name, draw] of Object.entries(DRAW)) {
  const c = canvas();
  draw(c);
  const file = path.join(dir, name + '.png');
  fs.writeFileSync(file, png(c.px));
  console.log('wrote', file);
}
