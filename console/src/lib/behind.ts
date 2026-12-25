// The two pictures behind Community, drawn in the panel as the app draws them (Behind.kt and Globe.kt), so an admin sees a
// change before it is published. Sizes are in the app's own units. A number changed there has to change here too.
import { BACK_ICONS } from "./backIcons";
import { LAND } from "./land";
import type { Backgrounds } from "./types";

const STEP = 1 / 60;
const rnd = Math.random;
const { PI, abs, asin, atan2, ceil, cos, floor, hypot, max, min, sin, sqrt } = Math;
/** Where words stand: left, top, right, bottom. */
export type Box = [number, number, number, number];
type Ctx = CanvasRenderingContext2D;
type Ring = { x: number; y: number; r: number; most: number; o: number };
const turnIn = (a: number) => atan2(sin(a), cos(a));
const ripple = (all: Ring[], least: number) => { for (const r of all) { r.r += (r.most - r.r) * 0.14; r.o *= 0.9; } return all.filter((r) => r.o >= least); };

export interface Living {
  step(): void;
  tap(x: number, y: number, fast: boolean): void;
  draw(c: Ctx, ink: string, dark: boolean, words: Box[], still: boolean): void;
}

/** The colour it is drawn in: the page's own, or one chosen for it. */
export const inkOf = (b: Backgrounds, of: "you" | "globe", page: string) => (b[`${of}_tint`] === "colour" ? b[`${of}_hex`] : page);

// ---------------------------------------------------------------- icons on water

const TRAIL = 115, WAKE = 84, PUSH = 1.7 * 2.1, SPRING = 0.045, BEHIND_WORDS = 0.35;
type Item = { key: string; s: number; rot: number; half: number; homeX: number; homeY: number; x: number; y: number; vx: number; vy: number; q: number };

/** One icon as a line drawing on a field of 24 by 24. */
function shapes(svg: string): Path2D {
  const all = new Path2D();
  for (const m of svg.matchAll(/<(\w+) ([^>]*?)\/>/g)) {
    const a = Object.fromEntries([...m[2]!.matchAll(/([\w-]+)="([^"]*)"/g)].map((x) => [x[1]!, x[2]!]));
    const n = (k: string) => Number(a[k] ?? 0), p = new Path2D(m[1] === "path" ? a.d : undefined);
    if (m[1] === "circle") p.arc(n("cx"), n("cy"), n("r"), 0, 7);
    else if (m[1] === "ellipse") p.ellipse(n("cx"), n("cy"), n("rx"), n("ry"), 0, 0, 7);
    else if (m[1] === "rect") p.roundRect(n("x"), n("y"), n("width"), n("height"), n("rx"));
    all.addPath(p);
  }
  return all;
}
let drawn: Map<string, Path2D> | null = null;
const pathOf = (key: string) => (drawn ??= new Map(BACK_ICONS.map(([k, , svg]) => [k, shapes(svg)]))).get(key)!;

export class Water implements Living {
  items: Item[] = [];
  private rings: Ring[] = [];
  private x = 0; private y = 0; private a = 0; private av = 0; private to = { x: 0, y: 0 };
  private called = false; private fast = false; private steps = 0;
  private trail: { x: number; y: number }[] = [];
  constructor(private b: Backgrounds, private wide: number, private high: number) {
    const all = BACK_ICONS.map((x) => x[0]).filter((k) => b.you_icons.split(",").includes(k));
    let bag: string[] = [];
    for (let i = 0; i < b.you_count && all.length; i++) {
      if (!bag.length) bag = all.map((k) => [rnd(), k] as const).sort((p, q) => p[0] - q[0]).map((p) => p[1]); // every icon once before any comes again
      const s = b.you_size * (0.65 + rnd() * 0.7), rot = (rnd() - 0.5) * 0.6, half = s * (abs(cos(rot)) + abs(sin(rot))) / 2 + 4, key = bag.pop()!;
      for (let n = 0; n < 140; n++) {
        const x = 16 + rnd() * (wide - 32), y = 18 + rnd() * (high - 36);
        if (x - half < 6 || x + half > wide - 6 || y - half < 6 || y + half > high - 6 || this.items.some((o) => abs(o.homeX - x) < o.half + half && abs(o.homeY - y) < o.half + half)) continue;
        this.items.push({ key, s, rot, half, homeX: x, homeY: y, x, y, vx: 0, vy: 0, q: -1 });
        break;
      }
    }
    this.mark(); this.x = this.to.x; this.y = this.to.y; this.mark();
    this.a = atan2(this.to.y - this.y, this.to.x - this.x);
    this.trail = Array.from({ length: TRAIL }, () => ({ x: this.x, y: this.y }));
  }
  /** A new speed or strength, without laying the icons out again. */
  take(b: Backgrounds) { this.b = b; }
  private mark() { this.to = { x: 18 + rnd() * (this.wide - 36), y: 22 + rnd() * (this.high - 44) }; }

  private roam() {
    const { wide, high } = this, speed = this.b.you_speed / 100, edge = (d: number) => (max(0, d) / 28) ** 1.6 * 3.8;
    const dx = this.to.x - this.x, dy = this.to.y - this.y, d = max(0.001, hypot(dx, dy));
    if (d < 18) { this.called = this.fast = false; this.mark(); }
    const ax = dx / d + edge(28 - this.x) - edge(this.x - (wide - 28)), ay = dy / d + edge(28 - this.y) - edge(this.y - (high - 28)), most = (this.fast ? 7.2 : 4.2) * max(1, speed);
    this.av += (max(-most, min(most, turnIn(atan2(ay, ax) - this.a) * 3.4)) - this.av) * 0.18; this.a = turnIn(this.a + this.av * STEP);
    if (this.called && ++this.steps > 240) { this.a = atan2(dy, dx); this.av = 0; }
    const v = (this.fast ? 270 : 120) * 1.3 * speed * STEP;
    this.x = max(3, min(wide - 3, this.x + cos(this.a) * v)); this.y = max(3, min(high - 3, this.y + sin(this.a) * v));
    const p = this.trail.pop()!; p.x = this.x; p.y = this.y; this.trail.unshift(p);
  }

  step() {
    if (!this.items.length) return;
    if (this.b.you_beam) this.roam();
    const { items, wide, high } = this, push = this.b.you_beam ? PUSH * this.b.you_push / 100 : 0;
    let tall = 0;
    for (const o of items) {
      let sy = o.homeY - o.y; if (sy > high / 2) sy -= high; if (sy < -high / 2) sy += high;
      o.vx += (o.homeX - o.x) * SPRING; o.vy += sy * SPRING;
      const ox = o.x - this.x, oy = o.y - this.y, l = hypot(ox, oy);
      if (l < WAKE && l > 0.1) { const f = (1 - l / WAKE) ** 2 * push; o.vx += ox / l * f; o.vy += oy / l * f; }
      o.vx *= 0.84; o.vy *= 0.84; o.x += o.vx; o.y += o.vy;
      if (o.y < -o.half) o.y += high + o.half * 2; else if (o.y > high + o.half) o.y -= high + o.half * 2;
      if (o.x < -o.half) o.x += wide + o.half * 2; else if (o.x > wide + o.half) o.x -= wide + o.half * 2;
      tall = max(tall, o.half);
    }
    items.sort((p, q) => p.y - q.y);
    for (let pass = 0; pass < 2; pass++) for (let i = 0; i < items.length; i++) for (let j = i + 1; j < items.length; j++) {
      const p = items[i]!, q = items[j]!; if (q.y - p.y > p.half + tall + 8) break;
      const lx = p.half + q.half - abs(q.x - p.x), ly = p.half + q.half - abs(q.y - p.y); if (lx <= 0 || ly <= 0) continue;
      if (lx < ly) { const s = lx / 2 * (q.x >= p.x ? 1 : -1); p.x -= s; q.x += s; } else { const s = ly / 2 * (q.y >= p.y ? 1 : -1); p.y -= s; q.y += s; }
    }
    this.rings = ripple(this.rings, 0.04);
  }

  tap(x: number, y: number, fast: boolean) {
    this.to = { x: max(18, min(this.wide - 18, x)), y: max(22, min(this.high - 22, y)) }; this.called = true; this.fast = fast; this.steps = 0;
    this.rings.push({ ...this.to, r: 4, most: fast ? 38 : 26, o: 0.9 });
  }

  draw(c: Ctx, ink: string, _dark: boolean, words: Box[], still: boolean) {
    const over = (x: number, y: number, h: number) => words.some(([l, t, r, b]) => x + h > l - 4 && x - h < r + 4 && y + h > t - 2 && y - h < b + 2);
    c.strokeStyle = ink; c.lineCap = c.lineJoin = "round";
    for (const o of this.items) {
      const q = over(o.x, o.y, o.half - 3) ? BEHIND_WORDS : 1; o.q = still || o.q < 0 ? q : o.q + (q - o.q) * 0.16;
      c.save(); c.globalAlpha = this.b.you_ink / 100 * o.q; c.translate(o.x, o.y); c.rotate(o.rot); c.scale(o.s / 24, o.s / 24); c.translate(-12, -12); c.lineWidth = 1.8; c.stroke(pathOf(o.key)); c.restore();
    }
    if (still) return;
    c.lineCap = "butt"; c.lineWidth = 1.1;
    for (const r of this.rings) { c.globalAlpha = r.o * 0.3; c.beginPath(); c.arc(r.x, r.y, r.r, 0, 7); c.stroke(); }
    if (this.b.you_beam) for (let i = 1, q = 1; i < TRAIL; i++) {
      const p = this.trail[i - 1]!, n = this.trail[i]!, l = 1 - i / TRAIL; if (i % 4 === 1) q = over(p.x, p.y, 1) ? BEHIND_WORDS : 1;
      c.globalAlpha = l * l * 0.72 * q; c.lineWidth = 0.6 + l * 1.9; c.beginPath(); c.moveTo(p.x, p.y); c.lineTo(n.x, n.y); c.stroke();
    }
    c.globalAlpha = 1;
  }
}

// ---------------------------------------------------------------- the globe

const LONG = 88, ORBIT = 12, LOW = 0.2, CELL = 6, CT = cos(0.22), ST = sin(0.22);
type Star = { a: number; q: number; u: number; k: number; v: number; p: number; w: number; o: number; kind: 0 | 1 | 2; s: number; x: number; y: number };
type Beam = { th: number; ph: number; v: number; p: number; off: number; to: [number, number] | null; fast: boolean; trail: { x: number; y: number; z: number }[] };
let map: Uint8Array | null = null;
function isLand(lat: number, lon: number) {
  map ??= Uint8Array.from(atob(LAND), (c) => c.charCodeAt(0));
  const i = min(119, floor((90 - lat) / 1.5)) * 240 + min(239, floor((lon + 180) / 1.5));
  return (map[i >> 3]! & (128 >> (i & 7))) !== 0;
}

export class Globe implements Living {
  private cx: number; private cy: number; private gr: number;
  private land: [number, number, number][] = [];
  private halo: Star[] = []; private far: Star[] = []; private beams: Beam[]; private rings: Ring[] = [];
  private time = 0; private rot = -1.36; private sR = 0; private cR = 1;
  private shade: Float32Array; private sw: number; private sh: number; private shadeOf: Box[] | null = null;
  /** [above]: from the top of the phone to this picture, so it finds the middle of the screen. */
  constructor(private b: Backgrounds, private wide: number, private high: number, above: number) {
    this.cx = wide / 2; this.cy = (high + above) / 2 - above; this.gr = min(wide, high) * b.globe_size / 100;
    this.sw = ceil(wide / CELL) + 1; this.sh = ceil(high / CELL) + 1; this.shade = new Float32Array(this.sw * this.sh);
    const turn = PI * (3 - sqrt(5));
    for (let i = 0; i < b.globe_dots; i++) {
      const y = 1 - i / (b.globe_dots - 1) * 2, q = sqrt(max(0, 1 - y * y)), lon = (turn * i + PI) % (2 * PI) - PI;
      if (isLand(asin(y) * 180 / PI, lon * 180 / PI)) this.land.push([sin(lon) * q, -y, cos(lon) * q]);
    }
    for (let i = 0; i < b.globe_stars; i++) {
      const u = rnd() * 2 - 1;
      this.halo.push({ a: rnd() * 2 * PI, q: sqrt(1 - u * u), u, k: 1.04 + rnd() ** 1.7 * 0.95, v: 0.05 + rnd() * 0.06, p: rnd() * 2 * PI, w: 0.7 + rnd() * 1.6, o: 0.35 + rnd() * 0.65, kind: i % 11 === 0 ? 2 : i % 4 === 0 ? 1 : 0, s: 0.9 + rnd() * 0.9, x: 0, y: 0 });
    }
    for (let i = 0; i < floor(b.globe_stars / 4); i++) this.far.push({ a: 0, q: 0, u: 0, k: 0, v: 0, p: rnd() * 2 * PI, w: 0.4 + rnd(), o: 0.2 + rnd() * 0.35, kind: 0, s: 0.8 + rnd() * 0.7, x: rnd() * wide, y: rnd() * high });
    this.beams = Array.from({ length: b.globe_beams }, (_, i) => ({ th: i * 2.1 + rnd() * 2 * PI, ph: 0, v: (0.45 + rnd() * 0.35) * (i % 2 ? -1 : 1), p: rnd() * 2 * PI, off: 0, to: null, fast: false, trail: [] }));
    for (let i = 0; i < LONG; i++) this.step();
  }
  /** A new speed or strength, on the same globe. */
  take(b: Backgrounds) { this.b = b; }

  step() {
    const spin = this.b.globe_spin / 100, speed = 1.2 * this.b.globe_speed / 100;
    this.time += STEP; this.rot = turnIn(this.rot + 0.18 * spin * STEP); this.sR = sin(this.rot); this.cR = cos(this.rot);
    for (const s of this.halo) s.a += s.v * spin * STEP;
    this.beams.forEach((b, i) => {
      b.p += STEP * 0.65 * speed; const want = sin(b.p + i * 1.4) * 1.15;
      if (b.to) {
        const t = turnIn(b.to[0] - b.th), f = b.to[1] - b.ph, k = (b.fast ? 5.4 : 2.6) * STEP;
        b.th += t * k; b.ph += f * k; b.off = b.ph - want; if (abs(t) < 0.04 && abs(f) < 0.04) { b.to = null; b.fast = false; }
      } else { b.th += b.v * speed * STEP; b.off *= 0.985; b.ph = want + b.off; }
      const c = cos(b.ph), x = sin(b.th) * c, y = -sin(b.ph), z = cos(b.th) * c, r = this.gr + ORBIT, zz = z * this.cR - x * this.sR;
      b.trail.push({ x: this.cx + (x * this.cR + z * this.sR) * r, y: this.cy + (y * CT + zz * ST) * r, z: zz * CT - y * ST }); if (b.trail.length > LONG) b.trail.shift();
    });
    this.rings = ripple(this.rings, 0.03);
  }

  tap(x: number, y: number, fast: boolean) {
    this.rings.push({ x, y, r: 4, most: fast ? 34 : 24, o: 0.75 });
    if (!this.beams.length) return;
    const r = this.gr + ORBIT; let nx = (x - this.cx) / r, ny = (y - this.cy) / r; const l = hypot(nx, ny); if (l > 1) { nx /= l; ny /= l; }
    const nz = sqrt(max(0, 1 - nx * nx - ny * ny)), yy = ny * CT - nz * ST, z = ny * ST + nz * CT;
    const far = (b: Beam) => hypot(b.trail.at(-1)!.x - x, b.trail.at(-1)!.y - y), b = this.beams.reduce((p, q) => (far(q) < far(p) ? q : p));
    b.to = [atan2(nx * this.cR - z * this.sR, nx * this.sR + z * this.cR), max(-1.35, min(1.35, asin(max(-1, min(1, -yy)))))]; b.fast = fast;
  }

  private shadeOver(words: Box[]) {
    this.shade.fill(1); const soft = 14;
    for (const [l, t, r, b] of words) for (let i = max(0, floor((t - soft) / CELL)); i <= min(this.sh - 1, floor((b + soft) / CELL)); i++) for (let j = max(0, floor((l - soft) / CELL)); j <= min(this.sw - 1, floor((r + soft) / CELL)); j++) {
      const x = (j + 0.5) * CELL, y = (i + 0.5) * CELL, d = hypot(max(l - x, 0, x - r), max(t - y, 0, y - b)), k = i * this.sw + j;
      this.shade[k] = min(this.shade[k]!, LOW + (1 - LOW) * max(0, min(1, (d - 3) / (soft - 3))));
    }
  }
  private dim(x: number, y: number) { return x < 0 || y < 0 || x >= this.wide || y >= this.high ? 0 : this.shade[floor(y / CELL) * this.sw + floor(x / CELL)]!; }

  private star(c: Ctx, s: Star, x: number, y: number, a: number) {
    if (a < 0.02) return;
    c.save(); c.translate(x, y);
    if (!s.kind) { c.globalAlpha = a; c.fillRect(-s.s / 2, -s.s / 2, s.s, s.s); c.restore(); return; }
    const z = 0.75 + s.s * 0.25, cross = s.kind === 2; c.scale(z, z);
    // The soft light round it, as three discs.
    for (const [r, o] of cross ? [[6, 0.05], [4, 0.08], [2.2, 0.12]] : [[4.6, 0.06], [3, 0.1], [1.8, 0.14]]) { c.globalAlpha = a * o!; c.beginPath(); c.arc(0, 0, r!, 0, 7); c.fill(); }
    c.globalAlpha = a; c.beginPath();
    if (!cross) c.arc(0, 0, 1.15, 0, 7);
    else for (let i = 0; i < 8; i++) { const m = i * PI / 4, l = i % 2 ? 1.05 : 6.6; c.lineTo(sin(m) * l, -cos(m) * l); }
    c.fill(); c.restore();
  }

  private trails(c: Ctx, front: boolean) {
    const k = this.b.globe_ink / 100;
    for (const { trail: t } of this.beams) {
      const n = t.length - 1;
      for (let i = 1; i <= n; i++) {
        const p = t[i - 1]!, q = t[i]!, f = i / n;
        if (p.z + q.z >= 0 !== front || (!front && hypot(q.x - this.cx, q.y - this.cy) < this.gr)) continue;
        c.globalAlpha = k * (front ? 0.08 + f * 0.62 : 0.03 + f * 0.2) * this.dim(q.x, q.y); c.lineWidth = front ? 0.6 + f * 1.15 : 0.5 + f * 0.65;
        c.beginPath(); c.moveTo(p.x, p.y); c.lineTo(q.x, q.y); c.stroke();
      }
      const h = t[n]; if (front && h && h.z >= 0) { c.globalAlpha = k * 0.85 * this.dim(h.x, h.y); c.beginPath(); c.arc(h.x, h.y, 1.8, 0, 7); c.fill(); }
    }
  }

  draw(c: Ctx, ink: string, dark: boolean, words: Box[]) {
    if (words !== this.shadeOf) { this.shadeOver(words); this.shadeOf = words; }
    const { cx, cy, gr } = this, k = this.b.globe_ink / 100, faint = (a: number) => ink + Math.round(max(0, min(1, a)) * 255).toString(16).padStart(2, "0");
    const lit = dark ? 0.9 : 0.8, glow = c.createRadialGradient(cx, cy, gr * 0.9, cx, cy, gr * 1.95);
    for (const [p, a] of [[0, 0.2], [0.09, 0.2], [0.16, 0.13], [0.3, 0.075], [0.5, 0.034], [0.75, 0.01], [1, 0]] as const) glow.addColorStop(p, faint(a * k * (dark ? 0.87 : 0.42)));
    c.globalAlpha = 1; c.fillStyle = glow; c.beginPath(); c.arc(cx, cy, gr * 1.95, 0, 2 * PI); c.moveTo(cx + gr, cy); c.arc(cx, cy, gr, 0, 2 * PI); c.fill("evenodd");
    const ball = c.createRadialGradient(cx + gr * 0.18, cy - gr * 0.18, 0, cx + gr * 0.18, cy - gr * 0.18, gr * 1.26);
    (dark ? ["#2e2e2e", "#1f1f1f", "#151515"] : ["#ffffff", "#f4f4f5", "#e6e6e9"]).forEach((x, i) => ball.addColorStop([0.08, 0.62, 1][i]!, x));
    c.globalAlpha = k; c.fillStyle = ball; c.beginPath(); c.arc(cx, cy, gr, 0, 7); c.fill();
    c.fillStyle = c.strokeStyle = ink; c.lineCap = "butt";
    for (const s of this.far) if (hypot(s.x - cx, s.y - cy) > gr + 3) this.star(c, s, s.x, s.y, k * s.o * (0.65 + 0.35 * sin(this.time * s.w + s.p)) * this.dim(s.x, s.y) * lit);
    for (const s of this.halo) {
      const r = gr * s.k, z = cos(s.a) * s.q, x = cx + sin(s.a) * s.q * r, y = cy + (s.u * CT + z * ST) * r, d = hypot(x - cx, y - cy) - gr;
      if (d > 1) this.star(c, s, x, y, k * s.o * (0.62 + 0.38 * sin(this.time * s.w + s.p)) * min(1, (d - 1) / 8) * this.dim(x, y) * lit);
    }
    this.trails(c, false);
    c.lineWidth = 1.25;
    for (let i = 0; i < 72; i++) { const a = i * PI / 36, m = a + PI / 72; c.globalAlpha = k * 0.16 * this.dim(cx + cos(m) * gr, cy + sin(m) * gr); c.beginPath(); c.arc(cx, cy, gr - 0.5, a, a + PI / 36); c.stroke(); }
    this.land.forEach(([ox, oy, oz], i) => {
      const zz = oz * this.cR - ox * this.sR, z = zz * CT - oy * ST; if (z < -0.05) return;
      const x = cx + (ox * this.cR + oz * this.sR) * gr, y = cy + (oy * CT + zz * ST) * gr, n = 1.15 + i % 3 * 0.17;
      c.globalAlpha = k * max(0.04, (z + 0.05) * (dark ? 0.62 : 0.58)) * this.dim(x, y); c.fillRect(x - n / 2, y - n / 2, n, n);
    });
    this.trails(c, true);
    c.lineWidth = 1; for (const r of this.rings) { c.globalAlpha = k * r.o; c.beginPath(); c.arc(r.x, r.y, r.r, 0, 7); c.stroke(); }
    c.globalAlpha = 1;
  }
}
