<!-- category: Tests -->
- **The nightly Android Maestro leg runs again.** It had never passed in the retained history. It now boots API 33 with `-gpu guest`, retries once when the emulator drops (and says so), and no longer hangs until the step timeout when the emulator is gone.
