# casio-board

A native Android scientific calculator (Kotlin) for teaching math on a Hikvision smart board,
inspired by the Casio fx-991 ClassWiz. A floating calculator over other apps comes in phase 3.

## Layout
- `engine/` — the math engine, plain Kotlin with no Android code, so it is unit-tested on any computer.
  - `math/` exact fractions, simplified roots, scientific functions
  - `parse/` tokenizer and parser (expression tree, no `eval`)
  - `eval/` evaluator
  - `format/` how results are shown (fractions, roots, ×10ⁿ)
  - `calc/` key layout and the calculator's key-by-key behaviour, history and memory
- `app/` — the Android app (screen, keys, saved state).

## Build
GitHub Actions runs the engine tests and builds the APK on every push
(`.github/workflows/build.yml`). The APK is the `casio-board-apk` artifact of each run.

Locally: `gradle :engine:test :app:assembleDebug` (Gradle 8.14, JDK 17, Android SDK 35).

## Phases
1. Engine + tests + basic calculator ← current
2. Full scientific keypad and natural (textbook) input
3. Floating button and floating calculator over other apps
4. Advanced functions (equations, calculus, statistics, matrices…)
5. Fixes from testing on the Hikvision board and the phone
