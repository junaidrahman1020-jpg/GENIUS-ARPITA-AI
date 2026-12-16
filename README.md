# GENIUS URPITA AI (free: Firebase Spark + Gemini free key, no servers)
One Android app (`com.genius.urpita`), one APK, Admin Desktop for the owner Gmail, User dashboard for everyone else.
Created and customized by Safayet Rahman Junaid from Bangladesh.

## Security model
- Owner = the Gmail written in `firestore.rules`. Only that verified Google account can read `meta/owner` (the app uses this to open the Admin Desktop) and write config, users, payments and the AI key.
- Trial = one doc per email created once with the Firestore server time; never editable by the user. Reinstalling does not restart it.
- AI key lives in Firestore `keys/ai`. Rules let the key be READ only while the trial/membership is active (or owner). When a trial ends, the key can no longer be fetched.
- Limits you should know: daily message limits and tool tiers are checked in the app (not enforceable on the free plan); the key is on the device of active users while they use AI.

## Setup
1. Firebase: Authentication (Google) + Firestore + Android app (SHA-1) + google-services.json. Publish `firestore.rules` (owner Gmail already inside).
2. Keystore + GitHub secrets: GOOGLE_SERVICES_JSON, KEYSTORE_B64, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD. Run "Build APK".
3. Install, sign in with the owner Gmail -> Admin Desktop -> key icon (top bar) -> paste a free key from https://aistudio.google.com/apikey -> Save.
