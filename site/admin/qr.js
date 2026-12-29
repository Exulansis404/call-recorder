/**
 * A small QR code generator, byte mode, error-correction level M. It returns the square of modules
 * for a short text such as a sign-in link, and nothing else. No network, no other dependency.
 */

// Error correction for level M, versions 1 to 10: codewords per block, then the blocks as
// [count, data codewords]. The sum of the data codewords is the room for the message.
const EC = {
  1: { ec: 10, blocks: [[1, 16]] },
  2: { ec: 16, blocks: [[1, 28]] },
  3: { ec: 26, blocks: [[1, 44]] },
  4: { ec: 18, blocks: [[2, 32]] },
  5: { ec: 24, blocks: [[2, 43]] },
  6: { ec: 16, blocks: [[4, 27]] },
  7: { ec: 18, blocks: [[4, 31]] },
  8: { ec: 22, blocks: [[2, 38], [2, 39]] },
  9: { ec: 22, blocks: [[3, 36], [2, 37]] },
  10: { ec: 26, blocks: [[4, 43], [1, 44]] },
};

// Where the alignment patterns sit, by version. Every pairing of these is a centre, except the
// three that would land on a finder pattern.
const ALIGN = {
  1: [], 2: [6, 18], 3: [6, 22], 4: [6, 26], 5: [6, 30],
  6: [6, 34], 7: [6, 22, 38], 8: [6, 24, 42], 9: [6, 26, 46], 10: [6, 28, 50],
};

// The 18 bits of version information, for versions 7 and up.
const VERSION_BITS = { 7: 0x07c94, 8: 0x085bc, 9: 0x09a99, 10: 0x0a4d3 };

const log = new Uint8Array(256);
const exp = new Uint8Array(256);
for (let i = 0, x = 1; i < 255; i++) {
  exp[i] = x;
  log[x] = i;
  x <<= 1;
  if (x & 0x100) x ^= 0x11d;
}
const mul = (a, b) => (a === 0 || b === 0 ? 0 : exp[(log[a] + log[b]) % 255]);

/** The generator polynomial for [count] error-correction codewords, highest power first. */
function generatorPoly(count) {
  let poly = [1];
  for (let i = 0; i < count; i++) {
    const next = new Array(poly.length + 1).fill(0);
    for (let j = 0; j < poly.length; j++) {
      next[j] ^= poly[j]; // × x
      next[j + 1] ^= mul(poly[j], exp[i]); // × α^i
    }
    poly = next;
  }
  return poly;
}

/** The error-correction codewords for one block of data. */
function remainder(data, count) {
  const poly = generatorPoly(count);
  const result = [...data, ...new Array(count).fill(0)];
  for (let i = 0; i < data.length; i++) {
    const factor = result[i];
    if (factor !== 0) for (let j = 1; j < poly.length; j++) result[i + j] ^= mul(poly[j], factor);
  }
  return result.slice(data.length);
}

/** Turns the text into the stream of codewords that the whole symbol is built from. */
function codewords(bytes, version) {
  const { ec, blocks } = EC[version];
  const dataCount = blocks.reduce((sum, [n, size]) => sum + n * size, 0);
  const countBits = version < 10 ? 8 : 16;

  const bits = [];
  const push = (value, length) => {
    for (let i = length - 1; i >= 0; i--) bits.push((value >> i) & 1);
  };
  push(0b0100, 4); // Byte mode.
  push(bytes.length, countBits);
  for (const byte of bytes) push(byte, 8);
  push(0, Math.min(4, dataCount * 8 - bits.length)); // Terminator.
  while (bits.length % 8) bits.push(0);

  const data = [];
  for (let i = 0; i < bits.length; i += 8) data.push(parseInt(bits.slice(i, i + 8).join(""), 2));
  for (let pad = 0xec; data.length < dataCount; pad ^= 0xec ^ 0x11) data.push(pad);

  // Split into blocks, work out each block's error correction, then read them column by column.
  const dataBlocks = [];
  const ecBlocks = [];
  let at = 0;
  for (const [n, size] of blocks) {
    for (let i = 0; i < n; i++) {
      const block = data.slice(at, at + size);
      at += size;
      dataBlocks.push(block);
      ecBlocks.push(remainder(block, ec));
    }
  }
  const stream = [];
  const longest = Math.max(...dataBlocks.map((block) => block.length));
  for (let i = 0; i < longest; i++) for (const block of dataBlocks) if (i < block.length) stream.push(block[i]);
  for (let i = 0; i < ec; i++) for (const block of ecBlocks) stream.push(block[i]);
  return stream;
}

const size = (version) => version * 4 + 17;

/** The modules that are fixed for every symbol: finders, timing, alignment and the reserved areas. */
function template(version) {
  const n = size(version);
  const grid = Array.from({ length: n }, () => new Array(n).fill(null));
  const fixed = Array.from({ length: n }, () => new Array(n).fill(false));
  const set = (r, c, value) => {
    grid[r][c] = value;
    fixed[r][c] = true;
  };

  const finder = (top, left) => {
    for (let r = -1; r <= 7; r++) {
      for (let c = -1; c <= 7; c++) {
        if (top + r < 0 || top + r >= n || left + c < 0 || left + c >= n) continue;
        // Everything outside the 7×7 square is the white separator.
        const inside = r >= 0 && r <= 6 && c >= 0 && c <= 6;
        const edge = inside && (r === 0 || r === 6 || c === 0 || c === 6);
        const middle = inside && r >= 2 && r <= 4 && c >= 2 && c <= 4;
        set(top + r, left + c, edge || middle);
      }
    }
  };
  finder(0, 0);
  finder(0, n - 7);
  finder(n - 7, 0);

  for (let i = 8; i < n - 8; i++) {
    set(6, i, i % 2 === 0);
    set(i, 6, i % 2 === 0);
  }

  const centres = ALIGN[version];
  for (const r of centres) {
    for (const c of centres) {
      if ((r === 6 && c === 6) || (r === 6 && c === n - 7) || (r === n - 7 && c === 6)) continue;
      for (let dr = -2; dr <= 2; dr++) {
        for (let dc = -2; dc <= 2; dc++) {
          set(r + dr, c + dc, Math.max(Math.abs(dr), Math.abs(dc)) !== 1);
        }
      }
    }
  }

  set(n - 8, 8, true); // The one module that is always dark.

  // Reserve the format areas so the data skips them; the real bits are written later.
  for (let i = 0; i < 9; i++) {
    if (!fixed[8][i]) set(8, i, false);
    if (!fixed[i][8]) set(i, 8, false);
  }
  for (let i = 0; i < 8; i++) {
    if (!fixed[8][n - 1 - i]) set(8, n - 1 - i, false);
    if (!fixed[n - 1 - i][8]) set(n - 1 - i, 8, false);
  }
  if (version >= 7) {
    for (let i = 0; i < 18; i++) {
      set(Math.floor(i / 3), n - 11 + (i % 3), false);
      set(n - 11 + (i % 3), Math.floor(i / 3), false);
    }
  }
  return { grid, fixed };
}

/** Lays the codeword bits along the zig-zag path, skipping everything already fixed. */
function placeData(grid, fixed, stream) {
  const n = grid.length;
  const bits = [];
  for (const byte of stream) for (let i = 7; i >= 0; i--) bits.push((byte >> i) & 1);
  let at = 0;
  let upward = true;
  for (let right = n - 1; right > 0; right -= 2) {
    if (right === 6) right = 5; // The timing column is stepped over.
    for (let step = 0; step < n; step++) {
      const row = upward ? n - 1 - step : step;
      for (const col of [right, right - 1]) {
        if (fixed[row][col]) continue;
        grid[row][col] = at < bits.length ? bits[at++] === 1 : false;
      }
    }
    upward = !upward;
  }
}

const maskRule = (mask, r, c) => [
  (r + c) % 2,
  r % 2,
  c % 3,
  (r + c) % 3,
  (Math.floor(r / 2) + Math.floor(c / 3)) % 2,
  ((r * c) % 2) + ((r * c) % 3),
  (((r * c) % 2) + ((r * c) % 3)) % 2,
  (((r + c) % 2) + ((r * c) % 3)) % 2,
][mask] === 0;

/** The 15 bits of format information for level M and the chosen mask. */
function formatBits(mask) {
  let value = mask; // Level M is 0b00, so the five data bits are the mask alone.
  let bch = value << 10;
  for (let i = 14; i >= 10; i--) if ((bch >> i) & 1) bch ^= 0x537 << (i - 10);
  return ((value << 10) | bch) ^ 0x5412;
}

function writeInfo(grid, mask, version) {
  const n = grid.length;
  const format = formatBits(mask);
  // The fifteen format modules, most significant bit first, in each of their two copies.
  const near = [[8, 0], [8, 1], [8, 2], [8, 3], [8, 4], [8, 5], [8, 7], [8, 8], [7, 8], [5, 8], [4, 8], [3, 8], [2, 8], [1, 8], [0, 8]];
  const far = [];
  for (let r = n - 1; r >= n - 7; r--) far.push([r, 8]);
  for (let c = n - 8; c <= n - 1; c++) far.push([8, c]);
  for (let i = 0; i < 15; i++) {
    const bit = ((format >> (14 - i)) & 1) === 1;
    grid[near[i][0]][near[i][1]] = bit;
    grid[far[i][0]][far[i][1]] = bit;
  }
  if (version >= 7) {
    const info = VERSION_BITS[version];
    for (let i = 0; i < 18; i++) {
      const bit = ((info >> i) & 1) === 1;
      grid[Math.floor(i / 3)][n - 11 + (i % 3)] = bit;
      grid[n - 11 + (i % 3)][Math.floor(i / 3)] = bit;
    }
  }
}

/** How ugly a finished symbol is; the lowest score wins, so scanners read it more easily. */
function penalty(grid) {
  const n = grid.length;
  let score = 0;
  const line = (get) => {
    for (let a = 0; a < n; a++) {
      let run = 1;
      for (let b = 1; b < n; b++) {
        if (get(a, b) === get(a, b - 1)) run++;
        else {
          if (run >= 5) score += run - 2;
          run = 1;
        }
      }
      if (run >= 5) score += run - 2;
    }
  };
  line((a, b) => grid[a][b]);
  line((a, b) => grid[b][a]);
  for (let r = 0; r < n - 1; r++) {
    for (let c = 0; c < n - 1; c++) {
      const v = grid[r][c];
      if (v === grid[r][c + 1] && v === grid[r + 1][c] && v === grid[r + 1][c + 1]) score += 3;
    }
  }
  const pattern = [true, false, true, true, true, false, true];
  const run = (r, c, dr, dc) => pattern.every((p, i) => grid[r + dr * i]?.[c + dc * i] === p);
  const quiet = (r, c, dr, dc) => [0, 0, 0, 0].every((_, i) => grid[r + dr * (7 + i)]?.[c + dc * (7 + i)] === false);
  for (let r = 0; r < n; r++) {
    for (let c = 0; c < n; c++) {
      if (run(r, c, 0, 1) && (quiet(r, c, 0, 1) || quiet(r, c - 11, 0, 1))) score += 40;
      if (run(r, c, 1, 0) && (quiet(r, c, 1, 0) || quiet(r - 11, c, 1, 0))) score += 40;
    }
  }
  let dark = 0;
  for (const row of grid) for (const v of row) if (v) dark++;
  score += Math.floor(Math.abs((dark * 100) / (n * n) - 50) / 5) * 10;
  return score;
}

/** The smallest version whose level-M room holds the message. */
function versionFor(length) {
  for (let v = 1; v <= 10; v++) {
    const { ec, blocks } = EC[v];
    const data = blocks.reduce((sum, [n, s]) => sum + n * s, 0) - (v < 10 ? 1 : 2);
    if (ec && length <= data) return v;
  }
  throw new Error("The sign-in link is too long for a QR code.");
}

/** The square of modules for [text]; `true` is a dark module. */
export function qrMatrix(text) {
  const bytes = new TextEncoder().encode(text);
  const version = versionFor(bytes.length + 1);
  const stream = codewords(bytes, version);

  let best = null;
  for (let mask = 0; mask < 8; mask++) {
    const { grid, fixed } = template(version);
    placeData(grid, fixed, stream);
    for (let r = 0; r < grid.length; r++) {
      for (let c = 0; c < grid.length; c++) {
        if (!fixed[r][c] && maskRule(mask, r, c)) grid[r][c] = !grid[r][c];
      }
    }
    writeInfo(grid, mask, version);
    const score = penalty(grid);
    if (!best || score < best.score) best = { grid, score };
  }
  return best.grid.map((row) => row.map(Boolean));
}
