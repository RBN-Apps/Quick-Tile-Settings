# Adding a tile that needs Root or Shizuku

Use this path when Android checks the caller’s identity on each operation. Private DNS and USB debugging use a separate one-time permission flow.

## Ownership

- The application container owns the shared access method and privileged runner. Inject them into each feature. All runners in this process use the same Shizuku connection owner. A screen or tile never creates a service binding itself.
- The shared access screen checks the selected method. A tile separately checks whether the device supports its operation. An unsupported operation on one tile should leave other tiles available.
- Each tile owns its setting, lock-screen preference and in-flight changes. Serialize changes to the same setting across its screen, tile and shortcuts. Keep lifecycle cleanup local to the caller. A tile going off screen must never unbind a connection another tile is using.

## Connection lifecycle

Concurrent callers share the first bind. The connection owner gives binding 10 seconds and each subsequent call 15 seconds, including queueing and reauthorization. Four workers handle up to 16 pending operations. The UI thread never waits for a synchronous operation. A cancelled caller withdraws an unsent request and leaves other callers alone.

If a sent operation misses its deadline, the owner retires the session and requests destruction of the helper. Other calls using that session can fail too. The next request binds again. The owner ignores late callbacks from the old session and never replays a write. A timeout does not prove that the system rejected a change.

## Root helper

Each start of the root helper is a `su` grant, which root managers announce to the user, plus about a second to start its VM. A request to a running helper takes milliseconds. The runner therefore keeps one helper per app process. Requests go to it one line at a time, and it is closed 60 seconds after its last request. It exits when its input closes, so it never outlives the app.

A missed 20-second deadline, a cancelled caller or a dead process ends the helper, and the next request starts a new one. A sent request is never repeated. No answer at all from a new helper means root was refused. A helper that already answered and then dies is a failed connection.

An open helper keeps the root it was given, even after the grant is taken away in the root manager. The access check therefore always starts a new helper, so it asks `su` again. The helper's error output is discarded. Only lines that start with the answer prefix count, and other output on the same stream is skipped.

Acquire root to write, never just to show a value. If any app may read the setting, read it without privileges and leave the access verdict alone: such a read proves nothing about root. Read through root again once root has failed, so the tile notices when access returns. Shizuku reads stay privileged. They are cheap, and they are what notices a stopped Shizuku before the tap.

## Adding an operation

1. Define a fixed operation identifier and validate every argument in the privileged process. Register it in `PrivilegedServer.execute`. Both execution methods use this allowlist. Keep shell text, arbitrary class names and user-supplied commands out of the protocol.
2. Implement a feature gateway using `PrivilegedRunner`. The current protocol accepts one integer argument and returns a non-negative integer or a reserved failure code. Validate the response before converting it to feature state.
3. Read the current setting before a toggle, without privileges where the root helper section allows it. Verify writes against the live system value. If a write times out or is cancelled, the system may already have applied it. Invalidate the previous result and read again before allowing another toggle. Never replay a write automatically.
4. Link to the shared access page. Keep platform compatibility checks and recovery messages specific to the feature. Apply the same restrictions to Quick Settings, launcher shortcuts, onboarding and app navigation.
5. Exercise two clients sharing one runner. Include simultaneous first use, cancellation, service replacement and recovery after a timeout. Test a failed write with a refresh pending and a method change while a previous result is still in flight.

## Device checks

The opt-in `ScanThrottleDeviceInstrumentedTest` requires Android 11 or later and an already authorized test installation. Install the matching debug and instrumentation APKs. Run the following on a reserved emulator with Shizuku running, replacing SERIAL with its serial number.

```sh
adb -s SERIAL shell am instrument -w \
  -e class com.rbn.qtsettings.ScanThrottleDeviceInstrumentedTest \
  -e wifiScanMethod Shizuku \
  com.rbn.qtsettings.test/androidx.test.runner.AndroidJUnitRunner
```

The concurrent test runs a real Wi-Fi read alongside an access probe and an unsupported operation and checks that each caller gets its own result. The write test changes the system setting briefly and restores it in a finally block. Use `-e wifiScanMethod Root` on a rooted test device to exercise the root path. The concurrent Shizuku test is skipped in that mode. Afterwards open quick settings with Root selected and no helper running: `pidof qt_settings_root` must stay empty until the tile is tapped, and must be empty again a minute after the last tap.
