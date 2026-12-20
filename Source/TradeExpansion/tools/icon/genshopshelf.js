// Draws the shop shelf's block textures (design AA-1): a warm oak counter top, a counter front with a green cloth
// panel and a gold coin emblem, dark spruce sides, a green and cream striped awning for the back board, and a small
// atlas of goods (sack, coin stack, price tag, bolt of cloth, crate). No libraries needed (writes the PNGs itself).
// Usage (in Source/TradeExpansion): node tools/icon/genshopshelf.js src/main/resources/assets/ak_trade_expansion/textures/block
const fs = require('fs');
const path = require('path');
const zlib = require('zlib');

const W = 16;
const hex = h => [parseInt(h.slice(1, 3), 16), parseInt(h.slice(3, 5), 16), parseInt(h.slice(5, 7), 16), 255];
const C = {
  oak: hex('#B8945F'), oakLight: hex('#C9A66F'), oakDark: hex('#9C7A48'), oakSeam: hex('#7E6038'),
  spruce: hex('#6E4E2E'), spruceLight: hex('#7F5B36'), spruceDark: hex('#553A20'), spruceSeam: hex('#3F2A16'),
  frame: hex('#3B2714'), frameLight: hex('#4E341B'),
  green: hex('#2F8A4C'), greenLight: hex('#3FA65E'), greenDark: hex('#226B39'), greenDeep: hex('#185029'),
  cream: hex('#E8DDB5'), creamDark: hex('#CFC195'),
  gold: hex('#F2C744'), goldLight: hex('#FFE27A'), goldDark: hex('#C9971E'), goldDeep: hex('#8F6512'),
  paper: hex('#F3EEDC'), paperDark: hex('#D8D0B4'), ink: hex('#B5352C'),
  burlap: hex('#B49A6A'), burlapLight: hex('#C7AE7D'), burlapDark: hex('#957C50'), rope: hex('#6B5634'),
};

// Small deterministic noise so the wood has some grain without looking random from build to build.
let seed = 12345;
const rnd = () => ((seed = (seed * 1103515245 + 12345) & 0x7fffffff) / 0x7fffffff);

function image() {
  const px = Array.from({ length: W }, () => Array(W).fill(null));
  const set = (x, y, c) => { if (x >= 0 && y >= 0 && x < W && y < W) px[y][x] = c; };
  const rect = (x0, y0, x1, y1, c) => { for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) set(x, y, c); };
  return { px, set, rect };
}

/** Boards with seams every {@code step} pixels, along x (horizontal) or y (vertical), with a little grain. */
function boards(img, x0, y0, x1, y1, horizontal, step, base, light, dark, seam) {
  for (let y = y0; y <= y1; y++) {
    for (let x = x0; x <= x1; x++) {
      const along = horizontal ? y - y0 : x - x0;
      const across = horizontal ? x : y;
      let c = base;
      if (along % step === step - 1) c = seam;
      else if (along % step === 0) c = light;
      else {
        const r = rnd();
        if (r < 0.12) c = dark;
        else if (r < 0.2) c = light;
        else if ((across + along * 3) % 7 === 0) c = dark;
      }
      img.set(x, y, c);
    }
  }
}

function write(img, file) {
  const raw = Buffer.alloc(W * (W * 4 + 1));
  for (let y = 0; y < W; y++) {
    raw[y * (W * 4 + 1)] = 0;
    for (let x = 0; x < W; x++) {
      const c = img.px[y][x] || [0, 0, 0, 255];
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
  fs.writeFileSync(file, png);
  console.log('wrote', file);
}

const out = process.argv[2];
if (!out) throw new Error('usage: node genshopshelf.js <textures/block folder>');

// ---- counter top: oak boards running left to right, a dark rim at the front (row 0 = north = the customer side)
{
  const img = image();
  boards(img, 0, 0, 15, 15, true, 4, C.oak, C.oakLight, C.oakDark, C.oakSeam);
  img.rect(0, 0, 15, 0, C.spruceDark);
  img.rect(0, 1, 15, 1, C.spruceLight);
  img.rect(0, 15, 15, 15, C.spruceDark);
  write(img, path.join(out, 'shop_shelf_top.png'));
}

// ---- counter front (the model uses rows 7-15): vertical spruce planks, a top rail, a green cloth panel with a coin
{
  const img = image();
  boards(img, 0, 0, 15, 15, false, 4, C.spruce, C.spruceLight, C.spruceDark, C.spruceSeam);
  img.rect(0, 7, 15, 7, C.frame); img.rect(0, 8, 15, 8, C.frameLight); // top rail under the counter top
  img.rect(0, 15, 15, 15, C.frame); // base
  img.rect(0, 7, 0, 15, C.frame); img.rect(15, 7, 15, 15, C.frame); // posts
  // cloth panel hanging from the rail, with a zigzag hem
  img.rect(3, 9, 12, 13, C.green);
  img.rect(3, 9, 12, 9, C.greenDark);
  for (let x = 3; x <= 12; x++) img.set(x, 14, x % 2 === 0 ? C.green : null);
  for (let x = 3; x <= 12; x++) if (img.px[14][x] === null) boards(img, x, 14, x, 14, false, 4, C.spruce, C.spruceLight, C.spruceDark, C.spruceSeam);
  img.rect(3, 10, 3, 13, C.greenLight); img.rect(12, 10, 12, 13, C.greenDeep);
  // gold coin emblem in the middle
  img.rect(7, 10, 8, 13, C.gold); img.rect(6, 11, 9, 12, C.gold);
  img.set(7, 10, C.goldLight); img.set(6, 11, C.goldLight);
  img.set(9, 12, C.goldDark); img.set(8, 13, C.goldDark);
  img.set(7, 11, C.goldDeep); img.set(8, 12, C.goldDeep); // a square hole like old coins
  img.set(8, 11, C.goldDeep); img.set(7, 12, C.goldDeep);
  // the upper rows (not used by the counter): a plain plank face for the item's particles
  write(img, path.join(out, 'shop_shelf_front.png'));
}

// ---- sides, back and bottom: dark spruce boards with a frame
{
  const img = image();
  boards(img, 0, 0, 15, 15, true, 4, C.spruce, C.spruceLight, C.spruceDark, C.spruceSeam);
  img.rect(0, 0, 0, 15, C.frame); img.rect(15, 0, 15, 15, C.frame);
  img.rect(0, 15, 15, 15, C.frame);
  img.rect(0, 7, 15, 7, C.frame); // the counter's top edge on the sides (rows 7-15 are the counter)
  write(img, path.join(out, 'shop_shelf_side.png'));
}

// ---- back board facing the counter (rows 0-6): a green and cream striped awning with a scalloped hem
{
  const img = image();
  boards(img, 0, 0, 15, 15, true, 4, C.spruce, C.spruceLight, C.spruceDark, C.spruceSeam);
  for (let x = 0; x < 16; x++) {
    const green = Math.floor(x / 2) % 2 === 0;
    for (let y = 0; y <= 4; y++) img.set(x, y, green ? (y === 0 ? C.greenDark : C.green) : (y === 0 ? C.creamDark : C.cream));
    // scallops: each 2 px stripe hangs one row lower in its middle
    if (x % 2 === 0) img.set(x, 5, green ? C.greenDark : C.creamDark);
  }
  img.rect(0, 0, 15, 0, C.frame);
  write(img, path.join(out, 'shop_shelf_back.png'));
}

// ---- goods atlas: sack (0-7, 0-7), coin stack (8-15, 0-7), price tag (0-7, 8-11), cloth (0-7, 12-15), crate (8-15, 8-15)
{
  const img = image();
  // sack: burlap weave with a rope tie near the top
  for (let y = 0; y <= 7; y++) for (let x = 0; x <= 7; x++) img.set(x, y, (x + y) % 2 === 0 ? C.burlap : ((x * 3 + y) % 5 === 0 ? C.burlapDark : C.burlapLight));
  img.rect(0, 1, 7, 1, C.rope);
  // coin stack: rows of gold coins with dark edges between them
  for (let y = 0; y <= 7; y++) {
    const c = y % 2 === 0 ? C.goldLight : (y % 4 === 1 ? C.gold : C.goldDark);
    img.rect(8, y, 15, y, c);
  }
  for (let y = 1; y <= 7; y += 2) for (let x = 9; x <= 15; x += 3) img.set(x, y, C.goldDeep);
  // price tag: paper with a red price line and a punched hole
  img.rect(0, 8, 7, 11, C.paper);
  img.rect(0, 11, 7, 11, C.paperDark);
  img.rect(2, 9, 5, 9, C.ink); img.set(1, 10, C.ink); img.set(3, 10, C.ink); img.set(5, 10, C.ink);
  img.set(7, 8, C.paperDark);
  // cloth bolt: green fabric with lighter folds
  for (let y = 12; y <= 15; y++) for (let x = 0; x <= 7; x++) img.set(x, y, x % 3 === 0 ? C.greenLight : (y === 15 ? C.greenDark : C.green));
  // crate: oak boards with a dark frame
  boards(img, 8, 8, 15, 15, true, 3, C.oak, C.oakLight, C.oakDark, C.oakSeam);
  img.rect(8, 8, 15, 8, C.spruceDark); img.rect(8, 15, 15, 15, C.spruceDark);
  img.rect(8, 8, 8, 15, C.spruceDark); img.rect(15, 8, 15, 15, C.spruceDark);
  write(img, path.join(out, 'shop_shelf_goods.png'));
}
