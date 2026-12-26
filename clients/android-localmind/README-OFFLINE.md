# Jarvis Offline for Android

This build replaces the Gemini-key prototype with an open-source, on-device
Llama/VLM app based on LocalMind (MIT). No Gemini API key is embedded or
required. The vision model is downloaded once to the phone, and inference runs
locally.

Requirements:

- Android 12 or later
- arm64-v8a
- Enough storage for a vision model (roughly 500 MB to 1.1 GB)
- Accessibility service enabled by the user

The app captures screenshots through Android's accessibility screenshot API,
uses the local vision model to propose one action at a time, and can tap,
swipe, type in a focused non-password field, press Back, or go Home. Password
fields stop capture. It runs up to 24 steps and can be stopped at any time.

## Project workspace

Jarvis can read, edit, create, and delete text files only inside a project
folder selected by the user with Android's document picker. The selected folder
is granted persistently; it can be revoked from the app. Write and delete tools
ask for confirmation before changing the project.

## GitHub repositories

Jarvis can clone public or private GitHub repositories inside app-private
storage. A fine-grained personal access token is optional and stored in Android
Keystore-backed secure storage. Jarvis can list repository files, read them,
and show Git status. Editing or deleting repository files requires confirmation.

## Jarvis interface and memory

The Jarvis control center allows Arabic voice, notification, theme accent,
layout density, and learning preferences. Interface changes update the app
live. Learning is opt-in and stores approved lessons locally. Jarvis asks before
saving a mistake as a lesson and before applying interface or file changes.

## Jarvis terminal sandbox

The app includes a built-in terminal screen. Commands run in app-private
`files/jarvis_terminal`, not as a privileged shell. It includes stop/reset
controls and output history. Commands that attempt to reboot, switch users,
mount storage, or recursively delete broad filesystem roots are refused. The
terminal and the selected project workspace are separate: project edits use the
document permission and require confirmation.
