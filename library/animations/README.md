# Exercise animations

One entry per exercise id, in any `*.json` file of this folder. `node library/tools/animate.js build` turns them into
`app/src/main/assets/animations/<id>.json`; run it after every change. `examples.json` shows the four common cases.

## Body
The moving body is made of muscle shapes fixed to the skeleton (`library/tools/muscle_body.js`): the front and back ones
come from `body_map.json`, the side ones are drawn there. The library's `primaryMuscles` are coloured green and its
`secondaryMuscles` blue, like the map under the drawing. `check` reports a main muscle that the view cannot show.

## Space
Units: x to the right, y up, the floor is `y = 0`. Body sizes: upper arm 28, forearm 27 (reach 55), thigh 46, shank 44
(reach 90), torso 58 from hip to shoulder, head centre 20 above the shoulder. Hip height when standing: about 94.
An ankle on the floor has `y = 5`. Lying on the floor: hip and shoulder `y = 14`. Limb thickness: torso 26, thigh 17,
shank 13, arm 10, so the top of a seat is about 10 under the hip.

## Entry
- `view`: `side` (the person faces right) or `front` (mirrored around `x = 0`; use it when the limbs open sideways).
  `back: true` shows the person from behind, for exercises that work the back or the glutes. `armsBehind: true` draws the
  arms behind the body (front and back view).
- `mode`: `rep` (default: poses first to last, then back), `loop` (last pose continues to the first: walking, cycling,
  moves that alternate sides), `hold` (like `rep`, for static exercises: a very small movement such as breathing).
- `tempo`: seconds `{ go, hold, back, rest }`; a loop only uses `go`, for one full cycle. The first pose is the start
  position of the exercise, the last is the effort position. Lower slowly.
- `poses`: 2 or more, evenly spaced in time. Every pose has the same keys (`head` may be left out).
- `floor: false` hides the floor line; `depth: [x, y]` moves the far limbs (side view, default `[4, 2]`).
- `muscleSide`: `L` or `R` (front view) colours one side only, for an exercise done with one arm or leg.

## Pose
- Root: `hip: [x, y]`, or `shoulder: [x, y]` when the shoulders are the fixed point.
- `torso`: angle of the spine from hip to shoulder. 0 upright, 90 face down with the head to the right, -90 on the back
  with the head to the left, in the front view a lean. `bend`: extra curl of the upper half (positive: forward).
  `head`: angle of the neck; it follows the torso when left out.
- Arms, one of: `hand: [x, y]` (the elbow is solved) or `arm: [upperArm, forearm]` angles. Legs: `ankle: [x, y]` or
  `leg: [thigh, shank]`. Angles are absolute: 0 hangs down, 90 to the front (side view) or outwards (front view),
  180 up, negative to the back. Use targets when a hand or a foot is fixed or holds something on a straight path, angles
  when the limb swings in an arc.
- Natural joints: `forearm >= upperArm` and `shank <= thigh` in the side view.
- `toe`: foot angle (default 90, flat; about 180 when the shank is horizontal and the person lies on the back).
- `armLen` / `legLen` `[a, b]` and `torsoLen`: shorten a limb that points to or away from the viewer (usually 0 to 1; a negative first value of
  `armLen` puts the elbow behind the shoulder).
- `elbowFlip` / `kneeFlip`: `true` bends the solved joint to the other side.
- Each limb key applies to both sides. Add `N` (near) or `F` (far) in the side view, `L` or `R` in the front view, for
  one side only: `ankleN`, `armF`. Then use the suffixed key in every pose.

## Props
Drawn grey, or white with `tone: "main"` (what the person holds or moves). `layer`: `back` (default), `middle` (between
the far limbs and the body) or `front`.
- `{ "type": "line", "width": 5, "points": [...] }`: a stroke with round ends: benches, seats, bars, cables (width 2),
  bands (width 3, main).
- `{ "type": "dot", "at": ..., "size": 10, "style": "outlined" }`: a pulley, a roller pad, a wheel.
- `{ "type": "dumbbell", "at": "handN", "angle": 90 }` or `"end": true` when it is seen from its end.
A point is `[x, y]`, a joint (`"handN"`, `"kneeN"`, `"ankleN"`, `"elbowN"`, `"shoulderN"`, `"hipN"`, `"toeN"`, `"head"`,
`"hip"`, `"mid"`, `"shoulder"`), `{ "joint": "handN", "dx": 5, "dy": -3 }`,
`{ "joint": "hipN", "to": "kneeN", "t": 0.6 }` (a place along a limb), `{ "joint": "handN", "angle": 90, "r": 12 }`, or
`{ "path": [[x, y], ...] }` with one place per pose.
