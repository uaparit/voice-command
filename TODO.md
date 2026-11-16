# TODO

## Control Musicolet and Tidal by name (voice media control)

**Problem:** A generic "Play" (e.g. from Bluetooth headphones) goes to whichever
app currently holds media-button priority, so it is unpredictable which of
Musicolet / Tidal starts. Solve it by naming the player out loud.

**Approach (planned, not built):**
- Service reads the active media sessions via `MediaSessionManager.getActiveSessions(...)`,
  picks the one whose package matches the spoken app name and calls its
  `MediaController` transport controls (`play` / `pause` / `skipToNext` /
  `skipToPrevious`). Volume stays global via `AudioManager`.
- Commands like "Spiele Tidal", "Musicolet weiter", "Pausiere Tidal" (DE/EN).
  A bare "Play"/"Pause" without a name keeps controlling the active session.
- Packages to map (verify on device): `com.aspiro.tidal`, `in.krosbits.musicolet`.

**Needs:**
- Notification-listener access (a `NotificationListenerService` +
  `BIND_NOTIFICATION_LISTENER_SERVICE`, user grants it in Android settings).
  `getActiveSessions` requires it for a non-system app. Verify the toggle is
  available in the secondary GrapheneOS "daily" profile.
- `<queries>` for the two packages (Android 11+ package visibility).

**Edge case:** A fully closed app has no media session, so it cannot be
addressed; it would first have to be launched, which is the uncertain
background activity start (restricted on Android 15 / GrapheneOS secondary
profile). Both apps usually keep a session while paused, so the by-name
control works for the common case.

**Open decisions:**
- Fixed names ("Tidal", "Musicolet") vs. configurable aliases (e.g. "Musik" =
  Musicolet) in the settings.

**Suggested first step:** an on-device test in the "daily" profile — grant
notification access, confirm both sessions show up with their package names and
that `play()` targets the chosen one.

**Dropped for now:** CoMaps (launch + navigate) — needs the background activity
start and you have to look at the phone anyway.
