# Find Pete

Android app that shows where Pete (M0PTN) was last seen, using whichever is newer:

- Garmin inReach MapShare feed (share.garmin.com/PeterNewman)
- APRS positions from aprs.fi for M0PTN and M0PTN-1 … M0PTN-15

Download the latest APK from **Releases** (right-hand side of this page).

## Releasing a new version
1. Bump `appVersionCode` and `appVersionName` in `app/build.gradle`.
2. Add the new version at the top of `app/src/main/assets/version_history.txt`.
3. Commit to `main`. GitHub Actions builds the signed APK and publishes release `v<version>`.

The signing key and aprs.fi API key live only in the repo secrets (`FP_KEYSTORE_B64`, `FP_STORE_PASS`, `APRS_KEY`) and Pete's private copy. Never commit it.

Built by M0PTN.
