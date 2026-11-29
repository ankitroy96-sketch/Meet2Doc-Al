# Meet2Doc-AI

A native Android, offline-first meeting recorder and minutes tool.

## Features in this starter release

- Local audio recording (M4A/AAC) saved inside the app's private storage.
- Live speech-to-text through the Android speech recognition service.
- Requests offline recognition where the device service supports it.
- Local meeting title and notes persistence.
- Export of meeting notes as a Microsoft Word `.docx` document.
- GitHub Actions workflow to build a debug APK automatically.

## Offline speech recognition note

The app requests `EXTRA_PREFER_OFFLINE` and uses Android's on-device recognizer when the device exposes one. Offline transcription is dependent on the installed speech service and downloaded language model. The audio recorder itself works offline. This starter release does not bundle a speech model, so do not assume every phone can transcribe offline until tested in Airplane mode.

## Build

Requirements: JDK 17, Android SDK 35, Gradle 8.9.

```bash
gradle assembleDebug
```

APK output:

`app/build/outputs/apk/debug/app-debug.apk`

## GitHub Actions

Push to `main` or run the workflow manually from the Actions tab. Download the `Meet2Doc-AI-debug-apk` artifact from the completed workflow run.

## Install

Download the APK to the Android phone, open it, and approve installation from that source when Android prompts. Only install APKs you built or trust.

## Privacy

Recordings and notes are stored in the app's private local storage. Exported Word documents are saved to the location selected by the user.
