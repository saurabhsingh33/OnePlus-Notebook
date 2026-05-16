# OnePlus Notebook

Native Android notes app for OnePlus Pad-style stylus note taking.

## Open In Android Studio

1. Open Android Studio.
2. Choose `Open`.
3. Select this folder: `E:\OnePlus Notebook`.
4. Let Gradle sync.
5. Connect the OnePlus Pad 3 with USB debugging enabled.
6. Press Run.

If Android Studio says `Run configuration app is not supported in the current project`, close the project, delete the old `.idea` directory, then reopen `E:\OnePlus Notebook` as a Gradle project. That error means Android Studio is still using stale metadata from before this folder became an Android app. After reopening, wait for Gradle sync to finish and choose the `app` run configuration.

If Gradle complains about Java, set Android Studio to use its bundled JDK:

`File > Settings > Build, Execution, Deployment > Build Tools > Gradle > Gradle JDK > Embedded JDK`

For terminal builds on this machine, set:

`JAVA_HOME=C:\Program Files\Android\Android Studio\jbr`

## App Features

- Bookshelf home screen with multiple notebook books.
- Each book contains multiple pages.
- Native drawing canvas with pen, highlighter, eraser, and selection tool.
- Pressure-sensitive strokes through Android `MotionEvent`.
- One shared size slider with separate remembered pen and eraser sizes.
- Object eraser preview circle while erasing.
- Object eraser removes the whole touched stroke, so a single-stroke letter or line disappears at once.
- Stylus tilt support where the device reports tilt data.
- Stylus barrel button eraser support where Android exposes the button state.
- Pen-side stylus gesture handling where OxygenOS reports it as a standard Android stylus key or button event.
- Android tablet vibration/haptic feedback with adjustable strength.
- Autosaves books and pages to an app-private `notebooks.json` file.
- Dark mode.
- Animated page turns.
- Status-bar-safe layout for Android 15 edge-to-edge behavior.

## Notes

Some OnePlus Stylo 2 hardware features are controlled by device firmware or private OnePlus integrations. Standard Android apps can use pressure, tilt, pointer tool type, eraser tool type, stylus buttons when reported, touch input, stylus key events when reported, and tablet haptics. Android does not provide a public API for third-party apps to vibrate the Stylo 2 motor directly.

The app listens for standard Android stylus key/button events and applies the configured double-tap action when one is received. If OxygenOS does not expose the Stylo 2 finger double-tap as one of those events, third-party apps cannot detect that gesture.

To test whether the Stylo 2 gesture is exposed, open `Stylus` settings and perform the pen-side double tap. The dialog shows the last stylus hardware key/button event received by the app. If that line does not change, OxygenOS is not sending the gesture to this app.
