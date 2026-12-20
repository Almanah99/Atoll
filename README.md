# Atoll Android

Native Android shared-purchases app built with Kotlin, Jetpack Compose and Firebase.

## Current functionality

- Shared room codes and locally remembered room.
- Realtime purchase list synchronization through Cloud Firestore.
- Purchase completion checkboxes.
- Separate realtime chat for each purchase.
- Photo attachments from gallery and camera.
- Message editing, deletion and read receipts.
- Firebase anonymous authentication and FCM device-token registration.
- Dark Material 3 interface.

## Requirements

- Android Studio with JDK 17.
- Firebase project with Authentication (Anonymous), Cloud Firestore, Storage and Cloud Messaging enabled.
- Android Firebase app registered with package ID `com.Atoll.app`.

## Firebase setup

1. Place the Firebase Android configuration at `app/google-services.json`.
2. Enable Anonymous sign-in in Firebase Authentication.
3. Create a Cloud Firestore database and a Firebase Storage bucket.
4. Deploy the repository's `firestore.rules` and `storage.rules` to Firebase.
5. Configure and deploy the Firebase Cloud Functions in `functions/` if push notifications are required.

The Android CI workflow builds a debug APK on pushes and pull requests to `main`, and publishes it as the `Atoll-debug-apk` workflow artifact.

## Build locally

Open the project in Android Studio and run the `assembleDebug` Gradle task, or run:

```bash
gradle assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`.

## Current limitations

- The floating overlay / island is not implemented yet.
- Camera capture currently uses the preview bitmap rather than a full-resolution image.
- Firebase security rules must be deployed separately; a successful Android CI build does not deploy them.
