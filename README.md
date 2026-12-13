# DriveFolderSync (Android)

An Android app (Kotlin + Jetpack Compose + Material 3 + WorkManager + Room) that syncs files between any folder on your phone and Google Drive, with full support for **Bidirectional (Two-Way)**, **Upload Only**, and **Download Only** sync modes.

## Features

- **Multiple Folder Pairs**: Map any local phone folder (via Android Storage Access Framework — no risky all-files storage permission needed) to any Google Drive folder, or create a new Drive folder directly in the app.
- **Sync Modes**:
  - **Bidirectional (Two-Way)**: Uses a persistent Room baseline database (MD5 checksum + modification time + size) to accurately detect local edits, remote edits, new files, deletions, and conflicts.
  - **Upload Only (Phone -> Drive)**: Uploads new/changed local files to Google Drive without modifying phone files.
  - **Download Only (Drive -> Phone)**: Downloads new/changed Drive files to your phone without modifying Drive.
- **Bidirectional Conflict Resolution**:
  - **Keep Both (Default / Safest)**: Preserves both versions with timestamped conflict copies so no data is ever lost.
  - **Newest File Wins**
  - **Phone Wins**
  - **Google Drive Wins**
- **Safe Deletion Propagation**: Disabled by default. When enabled, remote deletions move files to Google Drive Trash rather than permanently deleting them.
- **Background Auto-Sync (WorkManager)**: Configurable intervals (Manual, 15 min, 30 min, Hourly, Every 6 hours, Daily) with Wi-Fi-only and charging-only toggles.
- **Sync History**: Tracks uploaded, downloaded, removed, and conflict counts per sync run.

## Google Cloud Setup (Required Before First Sign-In)

Because the app accesses your personal Google Drive via OAuth 2.0, you need to register the app in your own Google Cloud project:

1. Go to [Google Cloud Console](https://console.cloud.google.com/) and create or select a project.
2. Open **APIs & Services -> Library**, search for **Google Drive API**, and click **Enable**.
3. Open **APIs & Services -> OAuth consent screen**:
   - Choose **External**, fill in an app name (e.g., `DriveFolderSync`), and add your Google account email under **Test users**.
   - Add the scope `https://www.googleapis.com/auth/drive`.
4. Open **APIs & Services -> Credentials -> Create Credentials -> OAuth client ID**:
   - Application type: **Android**
   - Package name: `com.drivefoldersync.app`
   - SHA-1 certificate fingerprint: run `keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android` (or copy the SHA-1 from Android Studio's Gradle `signingReport` task).

## Building the APK

### Option A: Android Studio (Local)
1. Extract `DriveFolderSync-Android.zip`.
2. Open the `DriveFolderSync` folder in **Android Studio** (Ladybug / 2024.2+ with JDK 17).
3. Wait for Gradle sync to finish, then click **Run** or **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.

### Option B: GitHub Actions (No Local Android Studio Required)
1. Push the extracted `DriveFolderSync` folder to a new GitHub repository.
2. Open the **Actions** tab and run **Build Android APK**.
3. Download the compiled `app-debug.apk` from the workflow's **Artifacts** section.
