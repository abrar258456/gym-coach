// Builds app/src/main/assets/body_map.json from react-native-body-highlighter 3.2.0 (MIT). Only needed again
// when the outline changes:
//   npm pack react-native-body-highlighter@3.2.0 && tar -xzf react-native-body-highlighter-3.2.0.tgz
//   node library/tools/body_map.js package app/src/main/assets/body_map.json
"use strict";
const fs = require("fs");
const path = require("path");

const [pkg, out] = process.argv.slice(2);
const VIEWS = [
  ["male", "front", "bodyFront"], ["male", "back", "bodyBack"],
  ["female", "front", "bodyFemaleFront"], ["female", "back", "bodyFemaleBack"],
];
const MUSCLES = {
  chest: "chest", deltoids: "shoulders", "lower-back": "lower_back", adductors: "hip_adductors",
  quadriceps: "quads", hamstring: "hamstrings", calves: "calves", biceps: "biceps", triceps: "triceps",
  abs: "core", obliques: "core",
};
// [muscle of the largest path of a side, muscle of the others]
const SPLIT = { "upper-back": ["lats", "upper_back"], gluteal: ["glutes", "hip_abductors"] };

const ARGS = { m: 2, l: 2, h: 1, v: 1, c: 6, s: 4, q: 4, t: 2, a: 7, z: 0 };

// [command, args] per segment. Arc flags may be glued to the next number ("0 01-.2.3").
function segments(d) {
  const number = /[\s,]*([-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?)/y, flag = /[\s,]*([01])/y, command = /[\s,]*([a-zA-Z])/y;
  const out = [];
  let at = 0, cmd = "";
  const read = (re) => {
    re.lastIndex = at;
    const m = re.exec(d);
    if (m) at = re.lastIndex;
    return m && m[1];
  };
  while (d.slice(at).trim()) {
    const next = read(command);
    if (next) cmd = next;
    const count = ARGS[cmd.toLowerCase()];
    if (count === undefined || (!next && count === 0)) throw new Error(`Bad path at ${at}: ${d.slice(at, at + 40)}`);
    const args = [];
    for (let k = 0; k < count; k++) {
      const value = read(count === 7 && (k === 3 || k === 4) ? flag : number);
      if (value === null) throw new Error(`Bad ${cmd} at ${at}: ${d.slice(at, at + 40)}`);
      args.push(Number(value));
    }
    out.push([cmd, args]);
    if (cmd === "m") cmd = "l"; else if (cmd === "M") cmd = "L"; // repeated pairs after a move are lines
  }
  return out;
}

// Bounds from end and control points (the arcs here are tiny, so their end points are enough).
function bounds(d) {
  const b = [Infinity, Infinity, -Infinity, -Infinity];
  let x = 0, y = 0, sx = 0, sy = 0;
  const see = (px, py) => {
    b[0] = Math.min(b[0], px); b[1] = Math.min(b[1], py); b[2] = Math.max(b[2], px); b[3] = Math.max(b[3], py);
  };
  for (const [cmd, a] of segments(d)) {
    const c = cmd.toLowerCase(), rel = cmd === c;
    if (c === "z") { x = sx; y = sy; continue; }
    const ox = rel ? x : 0, oy = rel ? y : 0;
    if (c === "h") x = ox + a[0];
    else if (c === "v") y = oy + a[0];
    else if (c === "a") { x = ox + a[5]; y = oy + a[6]; }
    else {
      for (let k = 0; k < a.length; k += 2) see(ox + a[k], oy + a[k + 1]);
      x = ox + a[a.length - 2]; y = oy + a[a.length - 1];
    }
    see(x, y);
    if (c === "m") { sx = x; sy = y; }
  }
  return b;
}
// Every segment with its command and separated numbers: the simplest form for any parser.
const clean = (d) => segments(d).map(([c, a]) => c + a.map((n) => Math.round(n * 100) / 100).join(" ")).join("");
const area = (d) => { const b = bounds(d); return (b[2] - b[0]) * (b[3] - b[1]); };

const views = VIEWS.map(([sex, side, file]) => {
  const parts = Object.values(require(path.resolve(pkg, "dist/assets", `${file}.js`))).find(Array.isArray);
  const byMuscle = new Map();
  const put = (muscle, d) => byMuscle.set(muscle, [...(byMuscle.get(muscle) || []), clean(d)]);
  const box = [Infinity, Infinity, -Infinity, -Infinity];
  for (const { slug, path: p } of parts) {
    for (const paths of [p.common || [], p.left || [], p.right || []]) {
      const largest = Math.max(...paths.map(area));
      for (const d of paths) {
        const b = bounds(d);
        box[0] = Math.min(box[0], b[0]); box[1] = Math.min(box[1], b[1]);
        box[2] = Math.max(box[2], b[2]); box[3] = Math.max(box[3], b[3]);
        const muscle = SPLIT[slug] ? SPLIT[slug][area(d) === largest ? 0 : 1]
          : slug === "trapezius" && side === "back" ? "upper_back" : MUSCLES[slug] || null;
        put(muscle, d);
      }
    }
  }
  const r = (n) => Math.round(n * 10) / 10;
  return {
    sex, side, box: [r(box[0]), r(box[1]), r(box[2] - box[0]), r(box[3] - box[1])],
    parts: [...byMuscle].map(([muscle, paths]) => ({ muscle, paths })),
  };
});
const notice = "Body outline from react-native-body-highlighter 3.2.0.\n" + fs.readFileSync(path.join(pkg, "LICENSE"), "utf8");
fs.writeFileSync(out, JSON.stringify({ notice, views }) + "\n");
for (const v of views) console.log(v.sex, v.side, v.box.join(" "), v.parts.map((p) => `${p.muscle}:${p.paths.length}`).join(" "));
