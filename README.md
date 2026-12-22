# YOU Call
SIM-free username-based Android internet calling app starter.

## Current build
- Native Android app using Kotlin + Jetpack Compose.
- Dark contacts/search/call UI prototype.
- GitHub Actions workflow builds a debug APK.

## Important status
The current call screen is a UI prototype; real calls are not connected yet. To make calls work between users, configure Supabase Auth, database tables and Realtime signaling plus WebRTC and a TURN server. Username-only sign-in can be implemented by mapping usernames to internal email credentials or by a custom Supabase Auth flow; users should never see or need a phone number. Never put Supabase service-role keys in the Android app.

## Build
Push to GitHub and run the "Build YOU Call APK" workflow under Actions.
