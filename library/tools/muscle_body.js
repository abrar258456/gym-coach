// The muscled body of the exercise animations: small closed shapes, each fixed to one part of the skeleton.
// The front and back shapes come from app/src/main/assets/body_map.json, the side ones are drawn here.
"use strict";
const fs = require("fs");
const path = require("path");

const MAP = path.join(__dirname, "..", "..", "app", "src", "main", "assets", "body_map.json");

// Side view. Points are [along the part from its first joint, towards the front of the body], in the units of the poses.
// "torso" runs from the hips (0) to the shoulders (58).
const SIDE = [
  // Trunk
  { part: "torso", muscle: "lower_back", pts: [[3, -9], [12, -8.5], [24, -9], [26, -6], [16, -4], [5, -4.5]] },
  { part: "torso", muscle: "lats", pts: [[23, -10], [34, -13], [45, -13], [49, -8], [47, -2], [38, -1], [28, -5]] },
  { part: "torso", muscle: "upper_back", pts: [[47, -14], [55, -12.5], [63, -6.5], [67, -4], [62, -2], [54, -5], [50.5, -9]] },
  { part: "torso", muscle: "core", pts: [[6, 5], [6, 9.5], [14, 11], [15.5, 7.5], [11, 5]] },
  { part: "torso", muscle: "core", pts: [[17, 7.5], [16, 11.2], [23, 12], [24, 8.5]] },
  { part: "torso", muscle: "core", pts: [[25.5, 8.5], [24.7, 12], [31, 12.6], [32, 9]] },
  { part: "torso", muscle: "core", pts: [[33.3, 9], [32.6, 12.6], [37, 12.8], [38, 9.4]] },
  { part: "torso", muscle: "core", pts: [[3, -2.5], [3, 3], [11, 3.2], [17, 5.5], [20, 1], [16, -2.5]] },
  { part: "torso", muscle: "core", pts: [[18, -3], [21.5, 1.5], [19, 5.8], [26, 7], [29, 1.5], [26, -3.5]] },
  { part: "torso", muscle: "core", pts: [[28.5, -2.5], [31, 2], [28, 7], [35, 7.5], [38, 3.5], [36, 0.8]] },
  { part: "torso", muscle: "chest", pts: [[39.5, 4], [38.5, 11], [41, 14.5], [47, 14.5], [53, 11], [54.5, 6], [50, 2], [44, 1]] },
  // Neck, from the shoulders to the head
  { part: "neck", muscle: "upper_back", pts: [[-3, -9], [5, -6.8], [14, -6.6], [15, -4], [6, -2.6], [-2, -3]] },
  { part: "neck", muscle: null, pts: [[-2, 5.6], [2, 7.4], [14, 1], [14.5, -3], [8, -1.2]] },
  { part: "neck", muscle: null, pts: [[6, 6.6], [13, 7], [14, 3], [10, 4]] },
  // Arm
  { part: "arm", muscle: "triceps", pts: [[7, -4.5], [13, -6.3], [20, -5.6], [26, -2.8], [22, -1.2], [14, -1.2], [9, -1.8]] },
  { part: "arm", muscle: "biceps", pts: [[8, 2.2], [13, 5], [19, 5.4], [25, 3.4], [24, 0.8], [16, 0], [10, 0]] },
  { part: "deltoid", muscle: "shoulders", pts: [[-6, -2], [-6, 3], [-1, 6.6], [5, 5.8], [11.5, 0.8], [5, -5.8], [-1, -6.6]] },
  { part: "forearm", muscle: null, pts: [[1, 0.8], [6, 4.6], [13, 4], [23, 2], [22, 0.5], [10, 0.6]] },
  { part: "forearm", muscle: null, pts: [[0, -2.6], [6, -4.4], [13, -3.6], [23, -2], [22, -0.7], [10, -0.7], [2, -0.4]] },
  { part: "hand", muscle: null, pts: [[-3, -2.4], [-3, 2.6], [0.5, 4.2], [4.4, 3], [5, -1.5], [2, -3.8]] },
  // Leg
  { part: "thigh", muscle: "hamstrings", pts: [[8, -9.6], [18, -10], [30, -8.4], [43, -5.6], [40, -3.4], [28, -4], [14, -5]] },
  { part: "thigh", muscle: "hamstrings", pts: [[10, -3.6], [22, -3.2], [34, -2.8], [42, -2.6], [34, -0.8], [22, -0.6], [12, -1.4]] },
  { part: "thigh", muscle: "quads", pts: [[8, 0.4], [20, 0.8], [33, 0.6], [41, 0.2], [39, 3], [28, 4.4], [15, 4.4]] },
  { part: "thigh", muscle: "quads", pts: [[2, 5], [12, 5.8], [26, 5.8], [39, 4.4], [40, 6.4], [30, 9.4], [18, 10.4], [7, 9.4]] },
  { part: "glute", muscle: "glutes", pts: [[-9, -4], [-8, -10], [-1, -14], [7, -12.5], [11, -7], [7, -2], [-2, 0]] },
  { part: "glute", muscle: "hip_abductors", pts: [[-10, -2.5], [-9.5, 3.5], [-4, 6], [3, 4], [6, 0.6], [-1, 1.6]] },
  { part: "knee", muscle: null, pts: [[-4.6, 1.6], [-4.4, 6], [0, 7.6], [4, 5.6], [4, 2], [0, 0.6]] },
  { part: "shank", muscle: "calves", pts: [[0, -5.4], [8, -9.6], [16, -9.2], [26, -4.6], [23, -2.4], [12, -2], [2, -2.4]] },
  { part: "shank", muscle: "calves", pts: [[4, -1], [16, -1], [28, -3], [42, -3.4], [40, -1], [28, 0.4], [14, 1.2]] },
  { part: "shank", muscle: null, pts: [[5, 2.4], [7, 5], [16, 5.6], [29, 4], [42, 2.4], [41, 0.2], [20, 2]] },
  { part: "foot", muscle: null, pts: [[-5, 3.4], [-6.4, -2.4], [-3, -4.4], [6, -4], [16, -4.4], [18, -2.2], [12, 0.8], [4, 4.4], [-1, 5]] },
  // Head, from the neck up
  { part: "head", muscle: null, pts: [[-9.6, 2], [-10.6, 6.6], [-9, 9], [-5.6, 8.8], [-2.6, 9.4], [-1.4, 10.8], [1.6, 9.2], [5, 9.2], [9.6, 6.4], [11.8, 0.6], [10.2, -6], [5, -9.8], [-1.4, -9.8], [-6, -6.8], [-7, -2]] },
];

/** Joints of the drawings of body_map.json, for the right side of the picture; x is counted from the middle. */
const JOINTS = {
  front: { middle: 364, shoulder: [131, 345], elbow: [163, 505], hand: [226, 690], hip: [56, 690], knee: [64, 975], ankle: [71, 1225] },
  back: { middle: 1084, shoulder: [131, 345], elbow: [166, 515], hand: [231, 690], hip: [56, 690], knee: [70, 978], ankle: [73, 1260] },
};
const HEAD = { front: [0, 178], back: [0, 170] };
const UNIT = 6; // map units in one unit of the poses

const ARGS = { m: 2, l: 2, h: 1, v: 1, c: 6, s: 4, q: 4, t: 2, a: 7, z: 0 };

/** Points along the outline of a path of body_map.json. */
function outline(d) {
  const out = [];
  let x = 0, y = 0, sx = 0, sy = 0, cx = 0, cy = 0, last = "";
  for (const [, cmd, rest] of d.matchAll(/([a-zA-Z])([^a-zA-Z]*)/g)) {
    const c = cmd.toLowerCase(), a = rest.trim() ? rest.trim().split(/\s+/).map(Number) : [];
    if (a.length !== ARGS[c]) throw new Error(`bad path command ${cmd}${rest}`);
    const ox = cmd === c ? x : 0, oy = cmd === c ? y : 0;
    const curve = (p1, p2, p) => {
      for (let i = 1; i <= 12; i++) {
        const t = i / 12, k = 1 - t;
        out.push([0, 1].map((n) => k * k * k * [x, y][n] + 3 * k * k * t * p1[n] + 3 * k * t * t * p2[n] + t * t * t * p[n]));
      }
      [x, y] = p;
    };
    const line = (p) => { const f = [x, y]; for (let i = 1; i <= 6; i++) out.push([f[0] + (p[0] - f[0]) * i / 6, f[1] + (p[1] - f[1]) * i / 6]); [x, y] = p; };
    const quad = (q, p) => curve([x + (q[0] - x) * 2 / 3, y + (q[1] - y) * 2 / 3], [p[0] + (q[0] - p[0]) * 2 / 3, p[1] + (q[1] - p[1]) * 2 / 3], p);
    const P = (i) => [ox + a[i], oy + a[i + 1]];
    if (c === "m") { [x, y] = P(0); sx = x; sy = y; out.push([x, y]); }
    else if (c === "l") line(P(0));
    else if (c === "h") line([ox + a[0], y]);
    else if (c === "v") line([x, oy + a[0]]);
    else if (c === "a") line(P(5));
    else if (c === "c") { const q = P(2); curve(P(0), q, P(4)); [cx, cy] = q; }
    else if (c === "s") { const p1 = "cs".includes(last) ? [2 * x - cx, 2 * y - cy] : [x, y], q = P(0); curve(p1, q, P(2)); [cx, cy] = q; }
    else if (c === "q") { const q = P(0); quad(q, P(2)); [cx, cy] = q; }
    else if (c === "t") { const q = "qt".includes(last) ? [2 * x - cx, 2 * y - cy] : [x, y]; quad(q, P(0)); [cx, cy] = q; }
    else if (c === "z") line([sx, sy]);
    last = c;
  }
  return out;
}

/** The same outline with few points, evenly spread. */
function thin(pts) {
  const dist = pts.map((p, i) => { const q = pts[(i + 1) % pts.length]; return Math.hypot(q[0] - p[0], q[1] - p[1]); });
  const total = dist.reduce((a, b) => a + b, 0);
  const n = Math.min(18, Math.max(8, Math.round(total / 20)));
  const out = [];
  let i = 0, done = 0;
  for (let k = 0; k < n; k++) {
    const goal = total * k / n;
    while (done + dist[i] < goal) done += dist[i++];
    const t = dist[i] ? (goal - done) / dist[i] : 0, p = pts[i], q = pts[(i + 1) % pts.length];
    out.push([p[0] + (q[0] - p[0]) * t, p[1] + (q[1] - p[1]) * t]);
  }
  return out;
}

function partOf(muscle, x, y) {
  const far = Math.abs(x);
  if (muscle === "shoulders") return "deltoid";
  if (muscle === "biceps" || muscle === "triceps") return "arm";
  if (["quads", "hamstrings", "hip_adductors"].includes(muscle)) return "thigh";
  if (muscle === "calves") return "shank";
  if (muscle) return "torso";
  if (far > 185 && y > 685) return null; // open hands: the figure has fists
  if (far > 140) return "forearm";
  if (y < 262 && far < 70) return "head";
  if (y < 400) return "torso";
  if (y > 1205) return "foot";
  if (y < 1015 && far < 85 && y > 940) return "knee";
  return "shank";
}

/** Shapes of the front or the back, for both sides: { part, side, muscle, pts: [along, outwards] }. */
function flat(name) {
  const view = JSON.parse(fs.readFileSync(MAP, "utf8")).views.find((v) => v.sex === "male" && v.side === name);
  const J = JOINTS[name];
  const shapes = [];
  for (const { muscle, paths } of view.parts) {
    for (const d of paths) {
      const pts = thin(outline(d)).map(([x, y]) => [x - J.middle, y]);
      const cx = pts.reduce((a, p) => a + p[0], 0) / pts.length, cy = pts.reduce((a, p) => a + p[1], 0) / pts.length;
      const part = partOf(muscle, cx, cy);
      if (!part) continue;
      const k = cx < 0 ? -1 : 1;
      const local = (from, to, length) => {
        const v = [to[0] - from[0], to[1] - from[1]], n = Math.hypot(...v), e = [v[0] / n, v[1] / n];
        return pts.map(([x, y]) => {
          const p = [k * x - from[0], y - from[1]];
          return [(p[0] * e[0] + p[1] * e[1]) * length / n, (p[0] * e[1] - p[1] * e[0]) / UNIT];
        });
      };
      let q;
      if (part === "head") q = pts.map(([x, y]) => [(HEAD[name][1] - y) / UNIT * 0.88, k * x / UNIT * 0.88]);
      else if (part === "torso") q = pts.map(([x, y]) => [(J.hip[1] - y) / (J.hip[1] - J.shoulder[1]) * 58, k * x / UNIT]);
      else if (part === "arm" || part === "deltoid") q = local(J.shoulder, J.elbow, 28);
      else if (part === "forearm") q = local(J.elbow, J.hand, 27);
      else if (part === "thigh") q = local(J.hip, J.knee, 46);
      else if (part === "shank" || part === "knee") q = local(J.knee, J.ankle, 44);
      else q = pts.map(([x, y]) => [(y - J.ankle[1]) / UNIT * (name === "front" ? 0.36 : 0.5) - 1.5, (k * x - J.ankle[0]) / UNIT]);
      shapes.push({ part, side: k < 0 ? "L" : "R", muscle, pts: q });
    }
  }
  for (const side of ["L", "R"]) {
    if (name === "front") {
      // The outer hip, missing from the map: the only place where the hip muscles show from the front.
      shapes.push({ part: "glute", side, muscle: "hip_abductors", pts: [[-10, 5.6], [-7, 8.6], [-2, 10.4], [0.4, 9.8], [-3, 6]] });
      shapes.push({ part: "glute", side, muscle: "glutes", pts: [[-1, 6.4], [2, 10.6], [8, 11.8], [14, 10.8], [8, 7.8]] });
    }
    shapes.push({ part: "hand", side, muscle: null, pts: [[-2.6, -3], [-3, 2.6], [0.5, 3.8], [4.4, 3], [5, -2], [2, -4]] });
  }
  return shapes;
}

module.exports = { SIDE, flat };
