# Rillboard for Android

Open this directory in Android Studio, or set JAVA_HOME to a JDK 17 installation and ANDROID_HOME to an SDK with Android 36 and Build Tools 35. Run the following from this directory.

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

The debug APK is in `app/build/outputs/apk/debug/`. The minimum device version is Android 8.0. The app runs offline and requests no storage or network permissions. Use the system picker to import or export a file.

## Writing

- Tap a pen, then tap it again to change the nib, color, and size. Pencil uses stylus pressure where available. With Stylus only enabled, one finger pans the canvas.
- Use two fingers to pan and zoom. Tap the zoom percentage for fit and reset options. Undo and redo are in the header.
- On a phone, use the bottom palette for the hand, pen, highlighter, eraser, selection, colors, and additional tools. On a tablet, drag the grip to any edge. Tap the grip to minimize. Tap the compact pen to restore the palette.
- Tap Select to pick a mark or drag from empty space to enclose several marks. Tap Select again for Lasso and Select all. Move, resize with the blue handle, duplicate or delete. Choose Text to edit text.
- Tap Eraser again for Object, Brush or Area. Object erases entire marks. Brush cuts ink and lines at 8, 20 or 40 dp. Area erases enclosed marks. Use Select to delete an image.
- Open More tools (+) for Shapes and arrows or Plot functions. Wide tablet palettes have direct shortcuts. The shape picker includes 14 plane tools and seven 3D cells.
- Plot up to four functions of x, one per line. Try y=x^2, 2sin(x), sqrt(x) or 1/x. Use radians, pi, e, +, -, *, / and ^. Functions include sin, cos, tan, asin, acos, atan, sqrt, abs, exp, ln, log (base 10), floor and ceil. Select a graph and tap Edit graph to change its functions or limits. Graphs are sampled, so narrow the domain for fine detail.
- Tap the board title to open My boards. The menu includes folder and title editing, paper templates, and file actions.

## File formats and storage

The app keeps independent boards and original imported PDFs in its private files directory. Deleting a board or uninstalling the app removes its private data. Export work before uninstalling. Undo history belongs to the open editing session.

PDF import copies the document once, indexes its page sizes and renders visible pages on demand. Tap the page number to jump. The PDF export preserves the source pages and adds on-page ink as transparent overlays. PNG exports the current PDF page. Editable drawing export on a PDF board includes annotations only. Marks outside pages are kept in the board. File capacity depends on the device and document complexity. Password-protected PDFs need an unlocked copy.

Desktop Rillboard drawings support freehand strokes, plane shapes and 3D cells, text, images and graph paper. Saved desktop lessons open as the final drawing. Graphs stay editable as equations in local boards. Editable drawing exports convert graphs to separate lines, text and curves. Live teaching, replay and Word import are outside this Android build.

## Release build

On Windows, run `powershell.exe -NoProfile -File .\release.ps1` with the same SDK and JDK. The script tests, assembles, signs and verifies the APK. It creates a private local signing key on first use under the current user's LocalAppData directory. The password is protected by Windows DPAPI. Retain the key and its password securely for updates. No credentials belong in the repository.

Desktop typefaces and the Rillboard icon are reused here. The font license ships in the app assets. PDF export uses PdfBox-Android under Apache 2.0.
