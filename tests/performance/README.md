Scripts for repeatable device measurements. See docs/development/performance.md for method and the baseline table.

- `startup.sh [runs] [cold|warm]` start-up time via `am start -W`
- `memory.sh [minutes] [interval]` memory CSV for long sessions
- `jank.sh [seconds]` frame statistics from `dumpsys gfxinfo`

They need `adb` and a connected device with USB debugging. They have not been run yet.
