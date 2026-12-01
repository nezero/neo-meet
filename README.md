# Neo Meet

A fast, lightweight and easy-to-use swim meet manager. It covers the job Hy-Tek Meet Manager does:
meet setup, entries, seeding, running the meet, scoring, reports and results exchange. It is written
in Kotlin Multiplatform with Compose Multiplatform.

See [TODO.md](TODO.md) for the feature roadmap.

## Project layout

```
neo-meet/
├── core/                     # Pure domain logic, no UI. Targets: JVM, wasm (JS), iOS
│   └── src/commonMain/kotlin/dev/neomeet/core/
│       ├── model/            # Meet, Event, Athlete, Team, Entry, Course, AgeGroup, PoolConfig
│       ├── time/             # SwimTime parsing/formatting, AgeCalculator, CourseConverter
│       ├── seeding/          # Seeder (standard / circle), FinalsSelector
│       ├── results/          # Result, Ranker (placing with ties)
│       ├── scoring/          # ScoringRules, Scorer, team standings
│       └── validation/       # EntryValidator (eligibility, limits, qualifying times)
├── composeApp/               # Compose Multiplatform UI (desktop today; Android/iOS/web later)
│   └── src/
│       ├── commonMain/       # Screens, theme, MeetSession, sample data
│       └── desktopMain/      # Desktop entry point
└── gradle/libs.versions.toml # Dependency versions
```

Design rules:
- **All meet logic lives in `:core`** as pure, deterministic functions over immutable data. Randomness, such as breaking seeding ties by lot, comes in through a `Random` parameter so tests can pin it.
- **Every `:core` feature ships with tests in `commonTest`**. Those tests run on every target (JVM, wasm, and iOS on macOS).
- The UI stays thin: screens show what `:core` computes and don't add rules of their own.

## Requirements

- JDK 17 or newer (JDK 21 recommended)
- Android SDK only when the Android target is added (see TODO.md)
- Xcode on macOS to build and test the iOS targets

## Common tasks

```bash
./gradlew check                          # all tests on every available target
./gradlew :core:jvmTest                  # fast feedback loop for domain logic
./gradlew :composeApp:run                # launch the desktop app (with sample meet data)
./gradlew :composeApp:packageDistributionForCurrentOS   # build a native installer (dmg/msi/deb)
```
