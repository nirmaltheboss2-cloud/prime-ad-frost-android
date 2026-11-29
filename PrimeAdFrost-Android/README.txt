Prime Ad Frost — Android App (Kotlin)
=====================================

WHAT IT DOES
- Monitors the Amazon Prime Video Android app (com.amazon.avod.thirdpartyclient) in the background using an Accessibility Service (immune to DRM screen-capture blackouts).
- Automatically covers the screen with a heavy grey frosted glass overlay (92% opacity + Android 12+ blur-behind) and silences media audio the moment an ad starts.
- Restores your exact audio volume and hides the overlay automatically when your show resumes.
- Includes a "View Ad" button on the frosted screen (and a floating "Frost & Mute Ad" pill if you choose to watch an ad).

HOW TO BUILD THE APK (2 OPTIONS)

Option A — GitHub Actions (No Android Studio needed):
1. Create a new private repository on GitHub and upload the contents of this folder.
2. Open the "Actions" tab in your GitHub repo and run "Build Prime Ad Frost APK".
3. When it finishes (~2 minutes), download "PrimeAdFrost-debug-apk" and install app-debug.apk on your Android phone.

Option B — Android Studio (Local PC):
1. Open Android Studio -> Open -> select this PrimeAdFrost-Android folder.
2. Let Gradle sync, then click Build -> Build Bundle(s) / APK(s) -> Build APK(s) (or click Run with your phone plugged in via USB).

FIRST-TIME SETUP ON YOUR PHONE
1. Open Prime Ad Frost after installing the APK.
2. Tap "Grant" next to "1. Display Over Other Apps" and allow Prime Ad Frost.
3. Tap "Enable" next to "2. Accessibility Service" -> Installed apps -> Prime Ad Frost -> turn ON.
   (On Android 13+, if Accessibility is greyed out for a sideloaded APK: go to Settings -> Apps -> Prime Ad Frost -> tap the 3-dot menu top-right -> "Allow restricted settings", then return to Accessibility and turn it ON.)
4. Tap "Preview Heavy Grey Frost Now" to test the frosted glass look and adjust Frost Opacity (75%-100%) or Blur Intensity.
5. Open Prime Video and play a show — ads will automatically frost and mute!
