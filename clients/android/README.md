# Open Skydive Android preview

This is an experimental Android client, not a port of the desktop binary. It
uses the official Gemini API for screenshot-based planning and Android's
AccessibilityService for screen capture and input. The desktop Python brain
and its model weights are not bundled in this app.

## Build

- Android Studio with JDK 17
- Gradle 8.9 or later
- Android SDK Platform 35
- Android 11 (API 30) or later on the device

Open `clients/android/` in Android Studio, allow Gradle sync, then use **Build >
Build APK(s)**. Android Studio writes the debug APK under
`app/build/outputs/apk/debug/`.

With Gradle 8.9+ installed, the equivalent command from this directory is:

```bash
gradle :app:assembleDebug
```

## Build without a computer

When this Android project is pushed to a GitHub branch, the **Android APK**
workflow builds a debug APK in GitHub Actions. Open the repository's **Actions**
tab, select a successful **Android APK** run, and download the
`openskydive-android-debug-...` artifact. On the phone, extract the ZIP, open
`app-debug.apk`, and allow your file manager or browser to install apps from
that source. GitHub Actions must be enabled for the repository or fork.

## Use

1. Install the debug APK and open it.
2. Enable **Open Skydive screen assistant** in Android's Accessibility settings.
3. Enter a Gemini API key from [Google AI Studio](https://aistudio.google.com/app/apikey), choose a supported model, and describe a task.
4. Accept the disclosure that screen images and the task are sent to Google.
5. Start with a harmless task. The app moves to the home screen, observes it,
   and shows an on-screen approval card before every tap, swipe, text entry, or
   Back action. It handles at most 18 proposed steps. Use the card's Stop
   button to end the run.

The API key is held in memory for the current task only; it is not written to
app preferences or source code. Screenshots are sent over HTTPS to Google's
Generative Language API; Google API usage charges may apply. A detected
password field stops capture, and typing into password fields is refused. Do
not use this preview for payments, passwords, security codes, or other
sensitive actions.

This preview has reduced behavior compared with the desktop clients: it
supports one Gemini-backed visual loop with tap, swipe, type, Back and wait
actions. It does not use the desktop brain, support other providers, or include
the full desktop safety and accessibility features. It has not been built or
tested on an Android device in this development environment.
