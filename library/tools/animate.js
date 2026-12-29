// Builds the line animations of the exercises. Format and rules: library/animations/README.md
//   node library/tools/animate.js build            write app/src/main/assets/animations/*.json
//   node library/tools/animate.js check [ids...]   report problems only (exit 1 when there are any)
//   python library/tools/animate_preview.py out.png ids...    still frames of each exercise, to look at
"use strict";
const fs = require("fs");
const path = require("path");
const { SIDE, flat } = require("./muscle_body");

const ROOT = path.join(__dirname, "..", "..");
const SOURCES = path.join(ROOT, "library", "animations");
const OUT = path.join(ROOT, "app", "src", "main", "assets", "animations");

// Body sizes, in the units of the poses. The floor is y = 0 and y grows upwards.
const LEN = { upperArm: 28, foreArm: 27, thigh: 46, shank: 44, foot: 17, torso: 58, neck: 20 };
const ANKLE = 5; // height of the ankle when the foot is flat on the floor
const SHOULDER_HALF = 21;
const HIP_HALF = 10;
const PINGPONG_FRAMES = 9;
const LOOP_FRAMES = 25;
const MIN_BOX = [190, 125];
const RATIO = 1.6;
const DIM = 0, MAIN = 1, ACCENT = 2, SECOND = 3, BODY = 4, FAR = 5, BACKGROUND = 6;
const SOLID = 0, OUTLINED = 1, SHAPE = 2;

const rad = (deg) => (deg * Math.PI) / 180;
const add = (a, b, k = 1) => [a[0] + b[0] * k, a[1] + b[1] * k];
const sub = (a, b) => [a[0] - b[0], a[1] - b[1]];
const mix = (a, b, t) => a + (b - a) * t;
const at = (a, b, t) => [mix(a[0], b[0], t), mix(a[1], b[1], t)];
const size = (v) => Math.hypot(v[0], v[1]);
const unit = (v) => { const n = size(v) || 1; return [v[0] / n, v[1] / n]; };
/** Direction of a limb: 0 hangs down, 90 points to the front (right), 180 points up. */
const limb = (deg, side = 1) => [side * Math.sin(rad(deg)), -Math.cos(rad(deg))];
/** Direction from the hips to the head: 0 upright, 90 face down, -90 on the back. */
const spine = (deg) => [Math.sin(rad(deg)), Math.cos(rad(deg))];

class Problem extends Error {}

/** Joint between [from] and [target]. [flex] picks the side the joint bends to. */
function solve(from, target, a, b, flex, name, problems) {
  const v = sub(target, from);
  let d = size(v);
  if (d > a + b + 0.6) problems.push(`${name}: target is ${(d - a - b).toFixed(1)} too far`);
  if (d < Math.abs(a - b) + 0.5) problems.push(`${name}: target is too close to the ${name.startsWith("hand") ? "shoulder" : "hip"}`);
  d = Math.min(Math.max(d, Math.abs(a - b) + 0.5), a + b - 0.01);
  const dir = unit(v);
  const along = (a * a - b * b + d * d) / (2 * d);
  const off = Math.sqrt(Math.max(0, a * a - along * along));
  const joint = add(add(from, dir, along), [-dir[1], dir[0]], -off * flex);
  return [joint, add(from, dir, d)];
}

const limbsOf = (view) => (view === "side" ? ["F", "N"] : ["L", "R"]);
const sideOf = (s) => (s === "L" ? -1 : 1);

/** One limb value: the side's own key ("handF") or the shared one ("hand"), mirrored or shifted for the far side. */
function pick(pose, key, s, view, depth) {
  if (pose[key + s] !== undefined) return pose[key + s];
  const v = pose[key];
  if (v === undefined) return undefined;
  if (key === "hand" || key === "ankle" || key === "elbow" || key === "knee") {
    if (view === "front") return [sideOf(s) * v[0], v[1]];
    return s === "F" ? add(v, depth) : v;
  }
  return v;
}

/** All joints of a pose. */
function joints(pose, ex, problems) {
  const view = ex.view;
  const depth = ex.depth || [4, 2];
  const J = {};
  const tl = LEN.torso * (pose.torsoLen === undefined ? 1 : pose.torsoLen);
  const bend = pose.bend || 0;
  const low = spine((pose.torso || 0) - bend / 2);
  const high = spine((pose.torso || 0) + bend / 2);
  if (pose.hip) {
    J.hip = pose.hip;
    J.mid = add(J.hip, low, tl / 2);
    J.shoulder = add(J.mid, high, tl / 2);
  } else if (pose.shoulder) {
    J.shoulder = pose.shoulder;
    J.mid = add(J.shoulder, high, -tl / 2);
    J.hip = add(J.mid, low, -tl / 2);
  } else throw new Problem("a pose needs hip or shoulder");
  const headDir = spine(pose.head === undefined ? (pose.torso || 0) + bend / 2 : pose.head);
  J.head = add(J.shoulder, headDir, LEN.neck);
  const across = view === "side" ? null : [high[1], -high[0]];
  const acrossLow = view === "side" ? null : [low[1], -low[0]];
  for (const s of limbsOf(view)) {
    const k = sideOf(s);
    const sh = view === "side" ? (s === "F" ? add(J.shoulder, depth) : J.shoulder) : add(J.shoulder, across, k * SHOULDER_HALF);
    const hi = view === "side" ? (s === "F" ? add(J.hip, depth) : J.hip) : add(J.hip, acrossLow, k * HIP_HALF);
    J["shoulder" + s] = sh;
    J["hip" + s] = hi;
    const al = pick(pose, "armLen", s, view) || [1, 1];
    const ll = pick(pose, "legLen", s, view) || [1, 1];
    const arm = pick(pose, "arm", s, view);
    const hand = pick(pose, "hand", s, view, depth);
    const leg = pick(pose, "leg", s, view);
    const ankle = pick(pose, "ankle", s, view, depth);
    const m = view === "side" ? 1 : k;
    if (hand) {
      const flex = (view === "side" ? 1 : -k) * (pick(pose, "elbowFlip", s, view) ? -1 : 1);
      [J["elbow" + s], J["hand" + s]] = solve(sh, hand, LEN.upperArm * al[0], LEN.foreArm * al[1], flex, "hand" + s, problems);
    } else {
      const [u, f] = arm || [0, 0];
      J["elbow" + s] = add(sh, limb(u, m), LEN.upperArm * al[0]);
      J["hand" + s] = add(J["elbow" + s], limb(f, m), LEN.foreArm * al[1]);
    }
    if (ankle) {
      const flex = (view === "side" ? -1 : -k) * (pick(pose, "kneeFlip", s, view) ? -1 : 1);
      [J["knee" + s], J["ankle" + s]] = solve(hi, ankle, LEN.thigh * ll[0], LEN.shank * ll[1], flex, "ankle" + s, problems);
    } else {
      const [t, c] = leg || [0, 0];
      J["knee" + s] = add(hi, limb(t, m), LEN.thigh * ll[0]);
      J["ankle" + s] = add(J["knee" + s], limb(c, m), LEN.shank * ll[1]);
    }
    const toe = pick(pose, "toe", s, view);
    const fl = LEN.foot * (view === "side" ? 1 : 0.45);
    J["toe" + s] = add(J["ankle" + s], limb(toe === undefined ? 90 : toe, m), fl);
  }
  return J;
}

/** Value between two poses; numbers and arrays are mixed, the rest is taken from the first. */
function blend(a, b, t) {
  const out = {};
  for (const key of new Set([...Object.keys(a), ...Object.keys(b)])) {
    const x = a[key], y = b[key];
    if (x === undefined || y === undefined) throw new Problem(`"${key}" must be in every pose of the exercise`);
    if (typeof x === "number") out[key] = mix(x, y, t);
    else if (Array.isArray(x)) out[key] = x.map((v, i) => mix(v, y[i], t));
    else out[key] = x;
  }
  return out;
}

/** Pose at 0..1 along the whole list of poses. */
function poseAt(poses, u) {
  const n = poses.length - 1;
  const i = Math.min(Math.floor(u * n), n - 1);
  return blend(poses[i], poses[i + 1], u * n - i);
}

/** A prop's point: [x, y], a joint name, { joint, dx, dy, along, angle... } or { path: [[x, y] per pose] }. */
function point(p, J, u, view) {
  if (Array.isArray(p)) return p;
  if (typeof p === "string") {
    if (!J[p]) throw new Problem(`unknown joint "${p}"`);
    return J[p];
  }
  if (p.path) {
    const n = p.path.length - 1;
    const i = Math.min(Math.floor(u * n), n - 1);
    return at(p.path[i], p.path[i + 1], u * n - i);
  }
  if (!J[p.joint]) throw new Problem(`unknown joint "${p.joint}"`);
  let q = J[p.joint];
  if (p.to) q = at(q, J[p.to], p.t === undefined ? 0.5 : p.t);
  if (p.angle !== undefined) q = add(q, limb(p.angle), p.r || 0);
  return add(q, [p.dx || 0, p.dy || 0]);
}

/** Props become plain strokes (a line with a width) and dots. */
function propStrokes(prop, J, u, view) {
  const tone = prop.tone === "main" ? MAIN : DIM;
  const style = prop.style === "outlined" ? OUTLINED : SOLID;
  if (prop.type === "line") {
    return [{ pts: prop.points.map((p) => point(p, J, u, view)), w: prop.width || 3, tone, style }];
  }
  if (prop.type === "dot") return [{ pts: [point(prop.at, J, u, view)], w: prop.size || 8, tone, style }];
  if (prop.type === "dumbbell") {
    const c = point(prop.at, J, u, view);
    if (prop.end) return [{ pts: [c], w: 15, tone: MAIN, style: OUTLINED }, { pts: [c], w: 5, tone: MAIN, style: SOLID }];
    const d = limb(prop.angle === undefined ? 90 : prop.angle);
    const a = add(c, d, -9), b = add(c, d, 9), n = [-d[1], d[0]];
    return [
      { pts: [a, b], w: 3.5, tone: MAIN, style: SOLID },
      { pts: [add(a, n, -4), add(a, n, 4)], w: 6, tone: MAIN, style: SOLID },
      { pts: [add(b, n, -4), add(b, n, 4)], w: 6, tone: MAIN, style: SOLID },
    ];
  }
  throw new Problem(`unknown prop type "${prop.type}"`);
}

const flats = {};
const shapesOf = (view) => (view === "side" ? SIDE : (flats[view] = flats[view] || flat(view)));

/** Turns a shape's own points into places of this pose. */
function placer(part, J, s, view) {
  const side = view === "side";
  const k = side ? 1 : sideOf(s);
  // Along the limb, then towards the front of the body (side view) or outwards (front and back view).
  const on = (from, dir, stretch = 1) => {
    const n = [-dir[1] * k, dir[0] * k];
    return ([u, v]) => add(add(from, dir, u * stretch), n, v);
  };
  const bone = (a, b, length) => on(J[a + s], unit(sub(J[b + s], J[a + s])), size(sub(J[b + s], J[a + s])) / length);
  const half = (a, b, share) => unit(add([a[0] * share, a[1] * share], b, 1 - share));
  const down = unit(sub(J.hip, J.mid));
  switch (part) {
    case "torso": return ([u, v]) => {
      // The spine is a soft curve through the hips, the middle and the shoulders.
      const t = u / LEN.torso, c = Math.min(Math.max(t, 0), 1);
      const ctrl = add(add(J.mid, J.mid), at(J.hip, J.shoulder, 0.5), -1);
      const p = at(at(J.hip, ctrl, c), at(ctrl, J.shoulder, c), c);
      const d = unit(add(sub(ctrl, J.hip), sub(sub(J.shoulder, ctrl), sub(ctrl, J.hip)), c));
      return add(add(p, d, (t - c) * LEN.torso), [d[1], -d[0]], v * k);
    };
    case "head": {
      const d = unit(sub(J.head, J.shoulder));
      return ([u, v]) => add(add(J.head, d, u + 3), [d[1], -d[0]], v * k);
    }
    case "deltoid": {
      const arm = unit(sub(J["elbow" + s], J["shoulder" + s]));
      const rest = unit(sub(J.mid, J.shoulder));
      // Follows the arm part of the way. An arm goes at most 100 degrees back (side view) or 170 across the chest;
      // anything further is an arm raised the other way.
      const out = [-rest[1] * k, rest[0] * k];
      let turn = Math.atan2(arm[0] * out[0] + arm[1] * out[1], arm[0] * rest[0] + arm[1] * rest[1]);
      if (turn < rad(side ? -100 : -170)) turn += 2 * Math.PI;
      turn *= side ? 0.75 : 0.6;
      return on(J["shoulder" + s], add([rest[0] * Math.cos(turn), rest[1] * Math.cos(turn)], out, Math.sin(turn)));
    }
    case "arm": return bone("shoulder", "elbow", LEN.upperArm);
    case "forearm": return bone("elbow", "hand", LEN.foreArm);
    case "hand": return on(J["hand" + s], unit(sub(J["hand" + s], J["elbow" + s])));
    case "thigh": return bone("hip", "knee", LEN.thigh);
    case "glute": return on(J["hip" + s], half(unit(sub(J["knee" + s], J["hip" + s])), down, 0.5));
    case "neck": {
      const d = unit(sub(J.head, J.shoulder));
      return ([u, v]) => add(add(J.shoulder, d, u), [d[1], -d[0]], v);
    }
    case "knee":
    case "shank": return bone("knee", "ankle", LEN.shank);
    case "foot": {
      const d = unit(sub(J["toe" + s], J["ankle" + s]));
      if (side) return ([u, v]) => add(add(J["ankle" + s], d, u), [-d[1], d[0]], v);
      return on(J["ankle" + s], unit(sub(J["ankle" + s], J["knee" + s])));
    }
    default: throw new Problem(`unknown body part "${part}"`);
  }
}

/** The strokes of one frame, back to front. */
function strokes(ex, muscles, J, u) {
  const view = ex.view;
  const side = view === "side";
  const body = side ? "side" : ex.back ? "back" : "front";
  const list = [];
  const props = (layer) => (ex.props || []).filter((p) => (p.layer || "back") === layer).forEach((p) => list.push(...propStrokes(p, J, u, view)));
  const tone = (muscle, s, far) => {
    if (far) return FAR;
    if (ex.muscleSide && ex.muscleSide !== s) return BODY;
    return muscles.main.includes(muscle) ? ACCENT : muscles.second.includes(muscle) ? SECOND : BODY;
  };
  const shapes = (part, s, far = false) => shapesOf(body).filter((x) => x.part === part && (side || x.side === s)).forEach((x) => {
    const place = placer(part, J, s, view);
    list.push({ pts: x.pts.map(place), w: 1.2, tone: tone(x.muscle, s, far), style: SHAPE });
  });
  // Hides what is behind a limb, so the gaps between the muscles are clean.
  const hide = (a, b, w) => list.push({ pts: [at(J[a], J[b], 0.18), at(J[a], J[b], 0.82)], w, tone: BACKGROUND, style: SOLID });
  const leg = (s, far) => {
    shapes("foot", s, far);
    hide("knee" + s, "ankle" + s, 8);
    shapes("shank", s, far);
    hide("hip" + s, "knee" + s, 12);
    shapes("thigh", s, far);
    shapes("knee", s, far);
    if (side) shapes("glute", s, far);
  };
  const arm = (s, far) => {
    hide("elbow" + s, "hand" + s, 6);
    shapes("forearm", s, far);
    shapes("hand", s, far);
    hide("shoulder" + s, "elbow" + s, 8);
    shapes("arm", s, far);
    shapes("deltoid", s, far);
  };
  const torso = () => {
    list.push({ pts: [at(J.hip, J.mid, 0.2), J.mid, at(J.shoulder, J.mid, 0.2)], w: side ? 20 : 34, tone: BACKGROUND, style: SOLID });
    if (side) { shapes("neck", "N"); shapes("torso", "N"); } else { shapes("torso", "L"); shapes("torso", "R"); }
  };
  const head = () => {
    list.push({ pts: [J.shoulder, J.head], w: 10, tone: BACKGROUND, style: SOLID });
    if (side) shapes("head", "N"); else { shapes("head", "L"); shapes("head", "R"); }
  };

  if (ex.floor !== false) list.push({ pts: ["floor0", "floor1"], w: 3, tone: DIM, style: SOLID });
  props("back");
  if (side) {
    arm("F", true); leg("F", true);
    props("middle");
    head(); torso(); leg("N"); arm("N");
  } else {
    if (ex.armsBehind) { arm("L"); arm("R"); }
    leg("L"); leg("R");
    props("middle");
    head(); torso();
    shapes("glute", "L"); shapes("glute", "R");
    if (!ex.armsBehind) { arm("L"); arm("R"); }
  }
  props("front");
  return list;
}

function compile(ex, exercise) {
  const problems = [];
  if (!["side", "front"].includes(ex.view)) throw new Problem('view must be "side" or "front"');
  if (!Array.isArray(ex.poses) || ex.poses.length < 2) throw new Problem("at least 2 poses are needed");
  const loop = ex.mode === "loop";
  // A head angle left out of a pose follows the torso.
  const given = ex.poses.map((p) => ({ head: (p.torso || 0) + (p.bend || 0) / 2, ...p }));
  const poses = loop ? [...given, given[0]] : given;
  const count = loop ? LOOP_FRAMES : PINGPONG_FRAMES;
  const muscles = { main: exercise.primaryMuscles, second: exercise.secondaryMuscles || [] };
  const frames = [];
  const drawn = shapesOf(ex.view === "side" ? "side" : ex.back ? "back" : "front");
  muscles.main.filter((m) => !drawn.some((x) => x.muscle === m)).forEach((m) => problems.push(`${m} cannot be seen in this view`));
  for (let f = 0; f < count; f++) {
    const u = f / (count - 1);
    const found = [];
    const J = joints(poseAt(poses, u), ex, found);
    found.forEach((p) => problems.push(`frame ${f}: ${p}`));
    if (ex.floor !== false) {
      for (const [name, q] of Object.entries(J)) {
        const low = name.startsWith("toe") || name.startsWith("ankle") ? 3 : name === "head" ? 11 : 2;
        if (q[1] < low - 1) problems.push(`frame ${f}: ${name} is under the floor (y ${q[1].toFixed(1)})`);
      }
    }
    frames.push(strokes(ex, muscles, J, u));
  }
  // The box around everything that is drawn, at a fixed ratio, never zoomed in more than MIN_BOX.
  let x0 = Infinity, y0 = Infinity, x1 = -Infinity, y1 = -Infinity;
  frames.forEach((list) => list.forEach((s) => s.pts.forEach((p) => {
    if (typeof p === "string") return;
    const r = s.style === SHAPE ? 1 : s.w / 2 + 2;
    x0 = Math.min(x0, p[0] - r); x1 = Math.max(x1, p[0] + r);
    y0 = Math.min(y0, p[1] - r); y1 = Math.max(y1, p[1] + r);
  })));
  if (ex.floor !== false) y0 = Math.min(y0, -3);
  const pad = 5;
  let w = Math.max(x1 - x0 + 2 * pad, MIN_BOX[0]);
  let h = Math.max(y1 - y0 + 2 * pad, MIN_BOX[1]);
  if (w / h < RATIO) w = h * RATIO; else h = w / RATIO;
  const cx = (x0 + x1) / 2;
  const left = cx - w / 2;
  const top = y0 - pad + h; // the floor stays at the bottom
  const place = (p) => p === "floor0" ? place([left + 8, -1.5]) : p === "floor1" ? place([left + w - 8, -1.5])
    : [Math.round((p[0] - left) * 10), Math.round((top - p[1]) * 10)];
  const draw = frames[0].map((s) => ({ n: s.pts.length, w: Math.round(s.w * 10), c: s.tone, s: s.style }));
  const points = frames.map((list) => list.flatMap((s) => s.pts.flatMap(place)));
  const moved = Math.max(...points[0].map((v, i) => Math.max(...points.map((f) => Math.abs(f[i] - v)))));
  if (moved < (ex.mode === "hold" ? 8 : 60)) problems.push(`hardly moves (${moved / 10} units)`);
  const t = ex.tempo || {};
  const tempo = loop ? [t.go || 2, 0, 0, 0] : [t.go || 2, t.hold === undefined ? 1 : t.hold, t.back || 2, t.rest === undefined ? 0.5 : t.rest];
  return {
    problems,
    data: { mode: ex.mode || "rep", box: [Math.round(w * 10), Math.round(h * 10)], tempoMs: tempo.map((v) => Math.round(v * 1000)), draw, frames: points },
  };
}

function load() {
  const library = JSON.parse(fs.readFileSync(path.join(ROOT, "library", "exercises.json"), "utf8")).exercises;
  const byId = new Map(library.map((e) => [e.id, e]));
  const found = new Map();
  const errors = [];
  for (const file of fs.readdirSync(SOURCES).filter((f) => f.endsWith(".json")).sort()) {
    let group;
    try { group = JSON.parse(fs.readFileSync(path.join(SOURCES, file), "utf8")); } catch (e) { errors.push(`${file}: ${e.message}`); continue; }
    for (const [id, ex] of Object.entries(group)) {
      if (!byId.has(id)) { errors.push(`${file}: unknown exercise "${id}"`); continue; }
      if (found.has(id)) { errors.push(`${file}: "${id}" is already in another file`); continue; }
      try { found.set(id, compile(ex, byId.get(id))); } catch (e) { errors.push(`${id}: ${e.message}`); }
    }
  }
  return { library, found, errors };
}

const [command, ...args] = process.argv.slice(2);
const { library, found, errors } = load();
const ids = args.length ? args : command === "print" ? [...found.keys()] : library.map((e) => e.id);
for (const id of ids) {
  if (!found.has(id)) { if (!errors.some((e) => e.startsWith(id + ":"))) errors.push(`${id}: no animation`); continue; }
  const problems = found.get(id).problems;
  if (problems.length) errors.push(`${id}: ${problems.slice(0, 4).join("; ")}${problems.length > 4 ? ` (+${problems.length - 4})` : ""}`);
}
const text = (id) => JSON.stringify(found.get(id).data) + "\n";
// "print" gives the preview script the compiled exercises, with their problems.
if (command === "print") console.log(JSON.stringify(Object.fromEntries(ids.filter((id) => found.has(id)).map((id) => [id, found.get(id)]))));
else if (command === "check") {
  if (!args.length) for (const id of ids) {
    const asset = path.join(OUT, id + ".json");
    if (found.has(id) && (!fs.existsSync(asset) || fs.readFileSync(asset, "utf8").replace(/\r\n/g, "\n") !== text(id))) errors.push(`${id}: asset is not up to date, run build`);
  }
} else if (command === "build") {
  if (!errors.length) {
    fs.mkdirSync(OUT, { recursive: true });
    for (const id of ids) fs.writeFileSync(path.join(OUT, id + ".json"), text(id));
    console.log(`${ids.length} animations written`);
  }
} else { console.error("build [ids] | check [ids] | print [ids]"); process.exit(2); }
errors.forEach((e) => (command === "print" ? console.error(e) : console.log(e)));
process.exitCode = errors.length && command !== "print" ? 1 : 0;
