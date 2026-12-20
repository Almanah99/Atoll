# Atoll Android

Native Android shared-purchases app built with Kotlin, Jetpack Compose and Firebase.

## Current functionality

- Shared room codes and locally remembered room.
- Realtime purchase list synchronization through Cloud Firestore.
- Purchase completion checkboxes, editing and deletion.
- Separate realtime chat for each purchase.
- Photo attachments from gallery and camera.
- Message editing, deletion and read receipts.
- Firebase anonymous authentication and FCM device-token registration.
- High-priority push notifications for chat and purchase changes.
- Dark Material 3 interface.

## Requirements

- Android Studio with JDK 17.
- Firebase project with Authentication (Anonymous), Cloud Firestore, Storage and Cloud Messaging enabled.
- Android Firebase app registered with package ID `com.Atoll.app`.

## Firebase setup

1. Place the Firebase Android configuration at `app/google-services.json`.
2. Enable Anonymous sign-in in Firebase Authentication.
3. Create a Cloud Firestore database and a Firebase Storage bucket.
4. Configure the Firebase Cloud Functions in `functions/`.
5. Deploy Firestore rules, Storage rules and Functions using the manual GitHub Actions workflow described below.

### One-time GitHub deployment setup

1. In Firebase Console, open Project settings → Service accounts and generate a private key for a service account with permission to deploy Firebase rules, Storage rules and Cloud Functions.
2. In GitHub, open Settings → Secrets and variables → Actions → New repository secret.
3. Create a secret named `FIREBASE_SERVICE_ACCOUNT_ATOLL`. Paste the complete service-account JSON file contents as its value. Do not commit this JSON file or share it in chat.
4. In GitHub Actions, run the **Deploy Firebase** workflow using **Run workflow**.

The workflow installs Firebase CLI and Functions dependencies, then deploys to project `atoll-2cf15`:
- Cloud Firestore security rules.
- Firebase Storage security rules.
- Cloud Functions for chat and purchase notifications.

The deployment workflow is manual and requires the repository secret. A successful Android build does not mean Firebase services have been deployed. Confirm the deployment workflow finishes successfully before testing push notifications.

## Android CI and APK

The Android CI workflow builds a debug APK on pushes and pull requests to `main`, validates the Functions JavaScript syntax, and publishes the APK as the `Atoll-debug-apk` workflow artifact.

To get the APK, open the successful Android CI run in GitHub Actions and download its `Atoll-debug-apk` artifact.

## Build locally

Open the project in Android Studio and run the `assembleDebug` Gradle task, or run:

```bash
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Current limitations

- The floating overlay / island is not implemented yet.
- Camera capture uses a temporary FileProvider URI for full-resolution image upload.
- Real-device testing is still required for camera capture, background push delivery, photo upload, and read receipts.
