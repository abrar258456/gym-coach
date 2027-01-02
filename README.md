# Gym Coach

An Android app that helps absolute beginners start at the gym: a training plan built for their own gym, clear
instructions for every exercise, quick logging that works offline, and progress they can see.

Built for two real users who train in different gyms with different goals.

<p>
  <img src="docs/images/programme.png" width="260" alt="Programme screen: a full-body day with its muscles on a body map">
  <img src="docs/images/exercise.png" width="260" alt="Exercise screen: muscles worked, numbered steps and common mistakes">
  <img src="docs/images/programme-arabic-dark.png" width="260" alt="Programme screen in Arabic, right to left, dark theme">
</p>

## What it does

- **Personal plan.** Built on the device from the user's goals, training days, age, injuries, session length and
  available equipment. It comes in 4-week blocks, starting with full-body sessions, and every new plan is shown for
  review before it is used.
- **Gym and home.** Each training day also has a home version that uses the equipment the user has there.
- **Workout logging.** Large buttons, one-tap effort rating, automatic rest timer. Weights adapt after each set, and
  pain stops the exercise instead of pushing through it.
- **Exercise library.** 79 exercises with numbered steps, common mistakes and videos.
- **Body map.** Each exercise and training day shows the muscles it works, and Home shows which ones worked in the last
  7 days and which are still recovering.
- **Progress.** Charts for lifts, body weight and waist, sets per muscle group, and workout history.
- **Training group.** 2 to 8 people join with an invite code, cheer each other on and share one challenge at a time.
  No ranking, and weights stay private.
- **Badges.** They reward coming regularly, never lifting heavy.
- **Home-screen widget.** Today's session and a start button, in the app's colour: lime, blue, pink or violet.
- **Three languages.** English, French and Arabic, with full right-to-left layout, in light and dark themes.

## Status

A work in progress. Everything above is built and tested; the training group will work between phones once its security
rules are deployed. Two AI cloud functions, one that recognises a gym machine from a photo and one that generates a
plan, are written and tested but not deployed yet. A coach chat and a food score are planned.

## Tech stack

| Area | Tools |
|---|---|
| App | Kotlin, Jetpack Compose, Material 3 |
| Architecture | MVVM, Hilt, coroutines and Flow |
| Data | Room as the source of truth, WorkManager sync to Firestore |
| Backend | Firebase Auth, Firestore, Storage, Cloud Functions (TypeScript) |
| Media | CameraX, Coil, Vico charts, YouTube videos |
| Tests | JUnit 4, Truth, Robolectric, Node test runner |

## Design choices

- **Offline first.** Gyms often have a bad signal, so every write goes to Room first and is uploaded later.
- **Rules in code, not in the AI.** Every generated plan goes through the same kind of checks as a built-in one:
  known exercises only, available equipment, injuries, weekly volume. A plan that fails twice is replaced by a
  built-in one.
- **Predictable progression.** Weights and reps come from a deterministic engine on the device, covered by unit tests.
- **No keys in the app.** The AI model is called only from the Cloud Functions.

## Run it

You need JDK 17, the Android SDK (API 36), a device or emulator with Android 13 or later, and your own
Firebase project.

1. In Firebase, add an Android app with the package name `com.company.gymme`, turn on Email/Password sign-in, and put
   `google-services.json` in `app/`.
2. Replace the project id in `.firebaserc` with yours.
3. Build and test:

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

Cloud Functions (Node 22):

```bash
cd functions
npm ci
npm run build
npm test
```

## Project layout

- `app/`: the Android app
- `functions/`: the Cloud Functions
- `library/`: the exercise library and plan templates, with their [rules](library/README.md)
- `firestore.rules`, `storage.rules`: security rules

## Credits

- Body outline: [react-native-body-highlighter](https://www.npmjs.com/package/react-native-body-highlighter), MIT licence.
- The licences of bundled assets are in `licenses/`.
