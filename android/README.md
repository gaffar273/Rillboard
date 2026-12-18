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

Desktop Rillboard drawings support freehand strokes, plane shapes and 3D cells, text, images and graph paper. Saved desktop lesson JSON opens as a drawing. Choose **Review lesson** in the main menu for read-only step playback with captions. The original steps stay separate from subsequent annotations. Graphs stay editable as equations in local boards. Editable drawing exports convert graphs to separate lines, text and curves. Live teaching requires the desktop connector.

## Desktop comparison for Android 1.2.0

| Feature | Where to find it on Android | Behavior |
| --- | --- | --- |
| Layers and drawing style | Select marks and tap the sliders | Move forward or backward, rotate in 15° or 90° increments, recolor, change width and opacity, apply dashes, sketch lines or hatched fills. Rotation and layer changes take effect immediately. Tap Done to apply style changes. |
| Text | Choose Text or select a label and tap Edit | Change typeface, size, color, bold, italic and underline. Android uses local typefaces. |
| Graph paper and graphs | More tools | Drag out a grid with optional axes. Plot functions shows a live preview. Advanced graphs supports implicit, polar and parametric equations, equal scale, tangent, area and volume around the x-axis. Preview and insert advanced results as individual editable marks. |
| Symbolic calculator | More tools | Factor, simplify, expand, solve, differentiate, integrate, evaluate limits, sums and products, and calculate determinants and inverses. Use plain math notation. The calculator and advanced graphs use local scripts in Android System WebView. No network connection is needed. |
| Templates and library | Menu → Templates or More tools → Drawing library | Start a separate board or insert one of nine editable layouts into this board. |
| History and folders | Menu → Version history or My boards | Keep up to 20 compressed local snapshots per board. Earlier work is saved at most once a minute during edits. Saving manually and restoring also create snapshots. Deleting the board removes its history. |
| Presenting | Menu → Present drawing | Hide editing tools. Pan, zoom, fit or hold the laser pointer. Exit to return to your editing view. |
| Documents | Menu → Open a file | Import a PDF or a range of pages. DOCX and PPTX reflow as editable text and PNG or JPEG pictures. Tables become text. Complex layouts, animations, old binary Office files and exact pagination require conversion to PDF first. |
| Export | Header → Export | Choose PNG, transparent PNG, SVG, PDF or editable drawing. Transparent PNG and SVG on PDF boards contain annotations only. SVG uses clean outlines for sketch strokes. |
| Preferences | Style and paper | Choose light, dark or system controls, paper, stylus mode and whether to keep drawing shapes. Changing the app theme leaves drawing colors intact. |
| Keyboard | Menu → Using Rillboard | Common desktop tool, selection, zoom and undo shortcuts work with an external keyboard. |
| Saved lessons | Menu → Review lesson | Play, pause or step through imported lesson JSON. This reviews whole steps. It does not reproduce live writing or connect to a teacher. |

Windows desktop overlays, capturing other apps, external display projection, Windows ink files and the desktop media collection remain desktop features. Android uses the file picker for images. The desktop equation keyboard and live teaching controls are unavailable on Android.

Run `node --test math.test.cjs` alongside the Gradle tests for the offline math workers. Build from the full Rillboard repository so Gradle can bundle the shared math scripts and their notices.

## Release build

On Windows, run `powershell.exe -NoProfile -File .\release.ps1` with the same SDK and JDK. The script tests, assembles, signs and verifies the APK. It creates a private local signing key on first use under the current user's LocalAppData directory. The password is protected by Windows DPAPI. Retain the key and its password securely for updates. No credentials belong in the repository.

Desktop typefaces and the Rillboard icon are reused here. The font license ships in the app assets. PDF export uses PdfBox-Android under Apache 2.0.
