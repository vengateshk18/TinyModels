# TinyModels image reports on Spark

No Cloud Functions, cloud billing, credentials in GitHub, or hosted report URL. The app signs in anonymously on an explicit Report action. A Firestore batch writes only the report category, public model ID, app version, and server timestamp, with a private per-installation throttle marker. These rules deny reads, deletes and edits, reject extra fields, and allow at most one new report per minute per anonymous ID. This is not a substitute for Play Integrity App Check enforcement, which should be enabled after testing a Play-signed build.

Deploy only Firestore rules to the existing project, or publish them in Firebase Console. Verify the package/certificate in Play Integrity App Check. Inspect reports in Firebase Console as a project owner, never from the Android app. Keep billing on Spark.
