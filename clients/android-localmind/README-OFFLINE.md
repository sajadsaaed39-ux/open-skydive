# OpenSkydive Offline for Android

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
