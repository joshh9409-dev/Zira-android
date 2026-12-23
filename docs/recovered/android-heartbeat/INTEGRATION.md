# Android heartbeat integration

This is an integration source file, not a complete Android application module.
Add AndroidX WorkManager KTX and Kotlin coroutines dependencies to the app,
provide a `ZiraNotifications.show()` implementation that creates a notification
channel on Android 8+ and requests `POST_NOTIFICATIONS` on Android 13+, and
configure `BuildConfig.ZIRA_BASE_URL` and `BuildConfig.ZIRA_HEARTBEAT_TOKEN`
from secure build/deployment configuration.

Use an HTTPS base URL reachable by the phone. Do not expose the unauthenticated
development API directly to the internet. Set `ZIRA_HEARTBEAT_TOKEN` in the
backend environment and use a distinct long random token for the mobile client.
For production, prefer a managed secret/configuration mechanism and token rotation.

WorkManager persists the periodic job while offline and waits for connectivity.
The 30-minute interval is a minimum scheduling cadence, not an exact execution
time. Android battery optimisation may delay it. The worker retries network and
server errors; authentication/configuration errors fail and require correction.

The backend heartbeat is read-only. It reports counts and attention signals;
it does not execute tasks, spend money, contact companies, publish websites or
make product decisions. Notifications are emitted only when `isImportant` is true.


## Required Gradle configuration

Add dependencies (use versions compatible with your Android Gradle Plugin):
- `androidx.work:work-runtime-ktx`
- `androidx.core:core-ktx`
- `org.jetbrains.kotlinx:kotlinx-coroutines-android`

Define `ZIRA_BASE_URL` and `ZIRA_HEARTBEAT_TOKEN` as app BuildConfig string fields.
For example, read them from local Gradle properties or CI secrets; do not commit a
real token. Add the permissions in `AndroidManifest-snippet.xml` to your manifest.
Ask for notification permission at runtime on Android 13+ before expecting alerts.

Call `scheduleZira(applicationContext)` after app setup. This source set is a
reference integration and has not been compiled against your specific Android app.
