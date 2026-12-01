# Neo Meet

A fast, lightweight and easy-to-use swim meet manager. It covers the job Hy-Tek Meet Manager does:
meet setup, entries, seeding, running the meet, scoring, reports and results exchange. It is written
in Kotlin with Compose Multiplatform.

Neo Meet is a **desktop app**. It installs on any Windows, macOS or Linux laptop with a bundled Java
runtime (no separate Java install) and runs fully offline. Mobile is not a goal for now.

See [TODO.md](TODO.md) for the feature roadmap.

## Project layout

```
neo-meet/
├── core/                     # Pure domain logic, no UI. Targets: JVM (+ wasm, kept for a future web viewer)
│   └── src/commonMain/kotlin/dev/neomeet/core/
│       ├── model/            # Meet, Event, Athlete, Team, Entry, Course, AgeGroup, PoolConfig
│       ├── time/             # SwimTime parsing/formatting, AgeCalculator, CourseConverter
│       ├── seeding/          # Seeder (standard / circle), FinalsSelector
│       ├── results/          # Result, Ranker (placing with ties)
│       ├── scoring/          # ScoringRules, Scorer, team standings
│       └── validation/       # EntryValidator (eligibility, limits, qualifying times)
├── composeApp/               # Compose Desktop UI
│   └── src/
│       ├── commonMain/       # Screens, theme, MeetSession, sample data
│       └── desktopMain/      # Desktop entry point
└── gradle/libs.versions.toml # Dependency versions
```

Design rules:
- **All meet logic lives in `:core`** as pure, deterministic functions over immutable data. Randomness, such as breaking seeding ties by lot, comes in through a `Random` parameter so tests can pin it.
- **Every `:core` feature ships with tests in `commonTest`**. Those tests run on the JVM and wasm targets.
- The UI stays thin: screens show what `:core` computes and don't add rules of their own.

## Requirements

- JDK 17 or newer (JDK 21 recommended) to build. End users need nothing: the installer includes its own runtime.
- Each installer must be built on its own OS. CI builds all of them (see `.github/workflows/ci.yml`) and uploads them as workflow artifacts.

## Common tasks

```bash
./gradlew check                          # all tests on every available target
./gradlew :core:jvmTest                  # fast feedback loop for domain logic
./gradlew :composeApp:run                # launch the desktop app (with sample meet data)
./gradlew :composeApp:createDistributable               # unpacked app with bundled runtime (any OS)
./gradlew :composeApp:packageDistributionForCurrentOS   # installer for this OS (msi+exe / dmg / deb+rpm)
```
