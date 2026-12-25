// Draws the item textures of the antiques (design AB-15, v1.45), 16x16 each, also the models and item definitions.
// No libraries needed (writes the PNGs itself).
// Usage (in Source/TradeExpansion): node tools/icon/genantiques.js src/main/resources/assets/ak_trade_expansion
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
  // The sand king's goblet: a worn gold cup on a stem, a blue stone set in its bowl.
  antique_goblet(c) {
    const C = { gold: hex('#D4A53A'), light: hex('#F2D77A'), dark: hex('#9A7120'), inside: hex('#5E4412'),
      gem: hex('#2E6FC9'), gemLight: hex('#7FB4F0'), wear: hex('#B88D3A'), out: hex('#3A2A0E') };
    // bowl: wide at the top, narrowing down
    for (let y = 2; y <= 7; y++) {
      const half = y <= 3 ? 5 : 5 - (y - 3);
      c.rect(8 - half, y, 7 + half, y, C.gold);
      c.set(8 - half, y, C.light); c.set(7 + half, y, C.dark);
    }
    c.rect(4, 2, 11, 2, C.inside); c.set(3, 2, C.light); c.set(12, 2, C.dark);
    c.set(7, 5, C.gem); c.set(8, 5, C.gem); c.set(7, 4, C.gemLight); c.set(8, 6, C.gem);
    c.set(5, 3, C.light); c.set(10, 4, C.wear);
    // stem and foot
    c.rect(7, 8, 8, 11, C.gold); c.set(7, 9, C.light); c.set(8, 10, C.dark);
    c.rect(6, 9, 9, 9, C.dark);
    c.rect(4, 12, 11, 13, C.gold); c.rect(4, 13, 11, 13, C.dark); c.set(4, 12, C.light); c.set(5, 12, C.light);
    c.outline(C.out);
  },
  // The sea folk's necklace: a string of pearls and blue-green shells around a big shell pendant.
  antique_necklace(c) {
    const C = { string: hex('#6B5B45'), pearl: hex('#F2EEE2'), pearlDark: hex('#BDB6A3'), shell: hex('#3FA79A'),
      shellLight: hex('#86D9C8'), shellDark: hex('#1F6E66'), gold: hex('#D4A53A'), out: hex('#1E2E2C') };
    // the loop of the string: a U from the upper corners down to the pendant
    const loop = [[3, 2], [3, 3], [3, 4], [4, 5], [4, 6], [5, 7], [6, 8], [12, 2], [12, 3], [12, 4], [11, 5], [11, 6], [10, 7], [9, 8]];
    for (const [x, y] of loop) c.set(x, y, C.string);
    for (const [x, y] of [[3, 3], [4, 6], [12, 3], [11, 6]]) c.set(x, y, C.pearl);
    for (const [x, y] of [[3, 5], [12, 5]]) { c.set(x, y, C.shell); }
    c.set(5, 8, C.pearlDark); c.set(10, 8, C.pearlDark);
    // gold clasp of the pendant and the shell (a fan with ribs)
    c.rect(7, 8, 8, 8, C.gold);
    for (let y = 9; y <= 13; y++) {
      const half = Math.min(3, y - 8);
      c.rect(8 - half, y, 7 + half, y, C.shell);
    }
    c.rect(5, 13, 10, 13, C.shellDark);
    for (const [x, y] of [[6, 11], [6, 12], [8, 10], [8, 11], [8, 12], [10, 12], [7, 9]]) c.set(x, y, C.shellLight);
    c.set(9, 11, C.shellDark); c.set(7, 12, C.shellDark);
    c.outline(C.out);
  },
  // The trail figurine: a small clay figure with round eyes and raised arms, chipped and reddish.
  antique_figurine(c) {
    const C = { clay: hex('#B5653C'), light: hex('#D98C5F'), dark: hex('#7E3F22'), eye: hex('#2A1A12'),
      paint: hex('#E8D7A6'), out: hex('#3A1E10') };
    c.rect(7, 1, 8, 1, C.clay); c.rect(6, 2, 9, 4, C.clay); c.rect(7, 5, 8, 5, C.clay); // head
    c.rect(7, 6, 8, 6, C.dark); // neck
    c.rect(5, 7, 10, 7, C.clay); // shoulders
    c.rect(6, 8, 9, 12, C.clay); // body
    c.rect(5, 13, 10, 13, C.clay); // wide base
    c.rect(4, 7, 4, 7, C.clay); c.rect(3, 3, 3, 7, C.clay); // left arm, raised
    c.rect(11, 7, 11, 7, C.clay); c.rect(12, 4, 12, 7, C.clay); // right arm, raised (its hand chipped)
    c.set(7, 3, C.eye); c.set(9, 3, C.eye); c.set(8, 4, C.dark); c.set(6, 3, C.light);
    c.set(7, 1, C.light); c.set(6, 2, C.light); c.set(6, 8, C.light); c.set(6, 9, C.light); c.set(3, 3, C.light);
    c.rect(9, 8, 9, 12, C.dark); c.rect(5, 13, 10, 13, C.dark); c.set(12, 7, C.dark);
    // painted bands across the body
    c.rect(6, 10, 8, 10, C.paint); c.set(7, 8, C.paint); c.set(8, 8, C.paint);
    c.outline(C.out);
  },
  // The deep city mask: a dark stone mask with glowing cyan eyes and sculk-like lines, like the ancient cities.
  antique_mask(c) {
    const C = { stone: hex('#3B4652'), light: hex('#5B6B7A'), dark: hex('#222A33'), glow: hex('#3FE0E6'),
      glowDark: hex('#1A8C9A'), line: hex('#0F5C66'), out: hex('#0B1116') };
    c.rect(3, 2, 12, 9, C.stone);
    for (let y = 10; y <= 13; y++) c.rect(3 + (y - 9), y, 12 - (y - 9), y, C.stone); // narrowing to the chin
    c.rect(3, 2, 12, 2, C.light); c.rect(3, 2, 3, 9, C.light);
    c.rect(12, 3, 12, 9, C.dark); c.rect(7, 13, 8, 13, C.dark);
    // eyes
    c.rect(5, 5, 6, 6, C.glow); c.rect(9, 5, 10, 6, C.glow); c.set(6, 6, C.glowDark); c.set(10, 6, C.glowDark);
    // nose and mouth
    c.rect(7, 7, 8, 9, C.dark); c.rect(6, 11, 9, 11, C.dark);
    // lines down the cheeks and the forehead
    for (const [x, y] of [[4, 8], [4, 9], [5, 10], [11, 8], [11, 9], [10, 10], [7, 3], [8, 3], [8, 4]]) c.set(x, y, C.line);
    c.outline(C.out);
  },
  // AB-21 (v1.65): two more of each people, in the colours of the first.
  // The sand king's scarab: a blue beetle amulet with gold wing edges.
  antique_scarab(c) {
    const C = { blue: hex('#2E6FC9'), light: hex('#7FB4F0'), dark: hex('#1B4585'), gold: hex('#D4A53A'), goldLight: hex('#F2D77A'), out: hex('#3A2A0E') };
    for (const [x, y] of [[2, 5], [3, 6], [2, 9], [3, 9], [2, 13], [3, 12], [13, 5], [12, 6], [13, 9], [12, 9], [13, 13], [12, 12]]) c.set(x, y, C.gold); // legs
    c.ellipse(8, 9.5, 4, 5, C.blue);
    c.rect(5, 3, 10, 5, C.gold); c.rect(6, 2, 9, 2, C.gold); c.rect(5, 3, 7, 3, C.goldLight); // head
    c.set(6, 4, C.dark); c.set(9, 4, C.dark);
    c.rect(5, 6, 10, 6, C.goldLight); c.rect(7, 7, 8, 13, C.gold); // collar and the line between the wings
    c.rect(5, 8, 5, 10, C.light); c.rect(10, 9, 10, 12, C.dark); c.set(6, 7, C.light);
    c.outline(C.out);
  },
  // The sand king's tablet: a sandstone slab with rows of carved signs, a corner broken off.
  antique_tablet(c) {
    const C = { stone: hex('#D9C08A'), light: hex('#F0DFB0'), dark: hex('#A88B55'), sign: hex('#6B4F24'), gem: hex('#2E6FC9'), out: hex('#3A2A0E') };
    c.rect(3, 2, 12, 13, C.stone);
    c.rect(3, 2, 12, 2, C.light); c.rect(3, 2, 3, 13, C.light); c.rect(12, 3, 12, 13, C.dark); c.rect(4, 13, 12, 13, C.dark);
    for (const [x, y] of [[12, 2], [11, 2], [12, 3], [10, 2], [12, 4], [11, 3]]) c.set(x, y, null); // the broken corner
    for (const [x, y] of [[5, 4], [5, 5], [7, 4], [8, 5], [5, 7], [6, 7], [8, 7], [10, 7], [10, 8], [5, 9], [7, 9], [7, 10], [9, 10], [10, 10], [5, 11], [6, 11]]) c.set(x, y, C.sign);
    c.set(9, 4, C.gem);
    c.outline(C.out);
  },
  // The sea folk's conch: a spiral shell horn with a gold mouthpiece.
  antique_conch(c) {
    const C = { shell: hex('#F2EEE2'), shade: hex('#CFC3A8'), pink: hex('#E39C8F'), pinkDark: hex('#B4655C'), teal: hex('#3FA79A'), gold: hex('#D4A53A'), out: hex('#1E2E2C') };
    c.rect(2, 2, 3, 3, C.gold); // mouthpiece at the tip
    c.rect(4, 3, 5, 5, C.shell); c.rect(3, 4, 3, 5, C.shell);
    c.rect(5, 4, 8, 8, C.shell); c.rect(4, 6, 4, 7, C.shell);
    c.ellipse(9.5, 9.5, 4.5, 4.5, C.shell);
    c.ellipse(10.5, 11, 2.5, 2.8, C.pink); c.ellipse(11, 11.5, 1.3, 1.8, C.pinkDark); // the opening
    for (const [x, y] of [[6, 3], [5, 5], [4, 6], [9, 5], [8, 6], [7, 7], [6, 8], [5, 9]]) c.set(x, y, C.teal); // spiral bands
    c.rect(6, 12, 7, 12, C.shade); c.set(5, 11, C.shade); c.set(8, 13, C.shade); c.set(12, 7, C.shade);
    c.outline(C.out);
  },
  // The sea folk's compass: a round shell case with a pearl ring and a gold needle.
  antique_compass(c) {
    const C = { shell: hex('#3FA79A'), light: hex('#86D9C8'), dark: hex('#1F6E66'), face: hex('#F2EEE2'), faceDark: hex('#BDB6A3'), gold: hex('#D4A53A'), red: hex('#B8433A'), out: hex('#1E2E2C') };
    c.rect(7, 1, 8, 2, C.gold);
    c.ellipse(8, 8.5, 6, 6, C.shell); c.ellipse(8, 8.5, 4, 4, C.face);
    for (const [x, y] of [[4, 4], [5, 3], [3, 5], [6, 3]]) c.set(x, y, C.light);
    for (const [x, y] of [[12, 11], [11, 12], [12, 12], [10, 13], [9, 13]]) c.set(x, y, C.dark);
    for (const [x, y] of [[7, 5], [8, 11], [4, 8], [11, 8]]) c.set(x, y, C.faceDark);
    for (const [x, y] of [[10, 6], [9, 7], [8, 8]]) c.set(x, y, C.red);
    for (const [x, y] of [[7, 9], [6, 10]]) c.set(x, y, C.gold);
    c.outline(C.out);
  },
  // The trail bell: a small clay hand bell with a painted band.
  antique_bell(c) {
    const C = { clay: hex('#B5653C'), light: hex('#D98C5F'), dark: hex('#7E3F22'), paint: hex('#E8D7A6'), copper: hex('#5FA08A'), out: hex('#3A1E10') };
    c.rect(7, 1, 8, 1, C.clay); c.set(6, 2, C.clay); c.set(9, 2, C.dark); c.rect(7, 3, 8, 3, C.clay); // loop handle
    c.rect(6, 4, 9, 5, C.clay); c.rect(5, 6, 10, 9, C.clay); c.rect(4, 10, 11, 11, C.clay);
    c.rect(5, 7, 10, 7, C.paint); c.set(6, 8, C.paint); c.set(8, 8, C.paint);
    c.rect(6, 4, 6, 6, C.light); c.rect(5, 8, 5, 9, C.light); c.set(4, 10, C.light);
    c.rect(9, 5, 9, 6, C.dark); c.rect(10, 8, 10, 9, C.dark); c.rect(4, 11, 11, 11, C.dark);
    c.rect(7, 12, 8, 13, C.copper); // clapper
    c.outline(C.out);
  },
  // The trail lamp: a flat clay oil lamp with a spout and a small flame.
  antique_lamp(c) {
    const C = { clay: hex('#B5653C'), light: hex('#D98C5F'), dark: hex('#7E3F22'), paint: hex('#E8D7A6'), oil: hex('#2A1A12'), flame: hex('#F7B733'), core: hex('#FFF0A8'), out: hex('#3A1E10') };
    c.ellipse(7, 10, 5, 3, C.clay);
    c.rect(11, 8, 13, 9, C.clay); c.set(13, 7, C.clay); // spout
    c.rect(5, 8, 8, 8, C.oil); c.rect(4, 8, 4, 8, C.light); c.rect(3, 9, 4, 9, C.light);
    c.rect(4, 10, 10, 10, C.paint); c.set(5, 10, C.clay); c.set(7, 10, C.clay); c.set(9, 10, C.clay);
    c.rect(5, 12, 9, 12, C.dark); c.rect(5, 13, 9, 13, C.dark);
    c.rect(1, 9, 1, 11, C.clay); c.set(2, 8, C.clay); c.set(2, 12, C.dark); // handle ring
    c.rect(12, 4, 13, 6, C.flame); c.set(13, 3, C.flame); c.set(12, 5, C.core); c.set(13, 6, C.core);
    c.outline(C.out);
  },
  // The deep city key: a dark metal key with a glowing cyan eye in its bow.
  antique_key(c) {
    const C = { metal: hex('#3A4A55'), light: hex('#6C808C'), dark: hex('#1F2A32'), glow: hex('#4FE3F0'), line: hex('#0F5C66'), out: hex('#0B1116') };
    c.ellipse(5, 5, 3.6, 3.6, C.metal); c.rect(4, 4, 5, 5, C.glow); c.set(6, 6, C.line); c.set(3, 3, C.light); c.set(4, 2, C.light); c.set(2, 4, C.light);
    for (let i = 7; i <= 13; i++) { c.set(i, i, C.metal); c.set(i + 1, i, C.light); c.set(i, i + 1, C.dark); }
    for (const [x, y] of [[9, 11], [8, 12], [11, 13], [10, 14], [9, 12]]) c.set(x, y, C.metal); // teeth
    c.outline(C.out);
  },
  // The deep city orb: a glowing ball held by dark stone claws.
  antique_orb(c) {
    const C = { stone: hex('#3A4A55'), light: hex('#6C808C'), dark: hex('#1F2A32'), glow: hex('#4FE3F0'), glowDark: hex('#1A8C9A'), deep: hex('#0F5C66'), core: hex('#D6FBFF'), out: hex('#0B1116') };
    c.ellipse(8, 6.5, 4.6, 4.6, C.glowDark); c.ellipse(7.5, 6, 3.2, 3.2, C.glow);
    c.rect(6, 4, 7, 5, C.core);
    for (const [x, y] of [[9, 9], [10, 8], [11, 7], [8, 10]]) c.set(x, y, C.deep);
    c.rect(3, 9, 3, 11, C.stone); c.rect(12, 9, 12, 11, C.stone); c.set(3, 9, C.light); c.set(12, 9, C.light); // claws
    c.rect(4, 11, 11, 12, C.stone); c.rect(5, 11, 7, 11, C.light); c.rect(5, 13, 10, 13, C.dark);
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
if (!dir) { console.error('usage: node genantiques.js <assets/ak_trade_expansion dir>'); process.exit(1); }
const json = v => JSON.stringify(v, null, 2) + '\n';
for (const [name, draw] of Object.entries(DRAW)) {
  const c = canvas();
  draw(c);
  fs.writeFileSync(path.join(dir, 'textures', 'item', name + '.png'), png(c.px));
  fs.writeFileSync(path.join(dir, 'models', 'item', name + '.json'),
    json({ parent: 'minecraft:item/generated', textures: { layer0: 'ak_trade_expansion:item/' + name } }));
  fs.writeFileSync(path.join(dir, 'items', name + '.json'),
    json({ model: { type: 'minecraft:model', model: 'ak_trade_expansion:item/' + name } }));
  console.log('wrote', name);
}
