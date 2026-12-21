# Rillboard

**[Educational use license](LICENSE)** — You may view the source and use unmodified Rillboard for free in noncommercial education. Modification, resale and commercial use require prior written permission.

Rillboard is an offline whiteboard for Windows, Linux and Android. Write with a pen, sketch diagrams, annotate PDFs, and organize editable boards. All three platforms include graphing, and Windows supports optional live teaching.

[Download Rillboard for Android](https://github.com/gaffar273/Rillboard/releases/download/android-1.2.0/Rillboard.apk) or read the [Android user and build guide](android/README.md).

## Write on the desktop (Windows)

Choose **Desktop** in the top bar. Rillboard minimizes and a floating toolbar stays on screen. Drag the grip to move it. Use the chevron beside the grip to collapse or expand the toolbar without changing your tool.

* **Cursor** lets you open apps, scroll and drag browser tabs, even through existing ink.
* Hold **Pen** or **Marker**, or tap its arrow, to pick a color and thickness. Write with your tablet or mouse.
* Hold **Eraser** to choose an eraser size or erase whole strokes. Undo and redo also work with **Clear**.
* **Laser** points without leaving ink. **Keyboard** opens the Windows on-screen keyboard.
* **Capture to** sets the destination for **Area** and **Screen**. **Library** opens your saved media.
* With an extended display, choose **Project** to show the board as it looked when you entered Desktop, share the live display where Rillboard started, or stop projecting. Projection starts only when you choose it.
* **Board** returns to your whiteboard. You can also restore Rillboard from the taskbar.

### Capture and reuse media

**Area** freezes the visible desktop, including ink, before you drag. Press Esc or right-click to cancel. **Screen** captures the display containing the toolbar. Rillboard hides its tools during capture. The full frozen desktop stays in memory only until you finish or cancel.

Choose **Capture to** before capturing. The choice stays active until you change it or restart Rillboard.

* **Current board** inserts a movable image. This is the default.
* **New board page** adds the picture below your existing work and selects the pen.
* **New Desktop ink page** keeps you in Desktop with the picture behind fresh ink. **Cursor** hides the background to reveal live apps. **Pen** brings it back. Choose **Page** → **Remove page background** to delete the picture and keep the handwriting.
* **Media library** saves a local PNG for reuse without changing your board.
* **PNG file** lets you choose where to save the picture.

Drop image, audio or video files onto **Library** or its panel, or choose **Import**. Rillboard keeps copies in the profile’s `DesktopMedia` folder. Removing a library item leaves the original file and any inserted copies intact.

Drag an image thumbnail to **Board**, or choose **Board**, **Page** or **Ink** beside it. With **Pen** active, dropping an image onto the desktop creates a new Desktop ink page. Images can be PNG, JPEG, BMP or GIF (still frame). Use **Cursor** to drag files, including audio and video, to other apps that accept them.

### Save and reuse desktop ink

Desktop ink stays in place when you scroll or change apps. Rillboard saves your handwriting locally and reopens the last ink page when you next enter Desktop, even after restarting Windows. The **Page** button shows the save status. Desktop pages are shared across your boards in the same Rillboard profile. Ink autosave stores only strokes. Desktop page images that you capture or import are saved separately.

Open **Page** to start a new page, go back to earlier writing, or choose a save option.

* **Copy editable ink to board** adds individual strokes below the current board content. Undo removes the copy in a single step. The desktop original stays available.
* **Save ink file** creates a portable Windows ink file (`.isf`). **Open ink as a new page** brings it back without replacing your current writing.
* **Export transparent PNG** saves a cropped image of the handwriting for documents and slides.
* **Area to PNG** and **Screen to PNG** save an annotated screenshot directly to a file and keep you in Desktop mode.

Rillboard keeps one previous local save per page in the profile's `DesktopInk` folder for recovery. Use **Undo** to reverse a clear. After a restart, Undo can recover the preceding save. Save a separate ink file for a permanent copy.

## Import a PDF or Word document

Open the menu and choose **Import PDF or Word…**, or drop the file onto the board. Each page becomes a picture you can move, resize and write over. Import the entire PDF or choose a page range. Large documents can take more time and local storage. Word documents must be `.docx`; they keep their text, headings, lists, tables and pictures, but not the exact page layout, so save as PDF first when the layout matters. Documents are read on your computer and never uploaded.

On Linux, browser storage capacity varies by device. Use **Save to file…** to keep larger boards.

## Install on Windows

1. Download `Rillboard-Setup.exe` from the [Rillboard download page](https://agslabs.tech/product/rillboard) and run it.
2. Follow the setup wizard. It installs for your account without administrator rights, adds a Start menu shortcut and, if you choose, a desktop shortcut. Remove Rillboard from **Settings › Apps**; your boards are kept.
3. To run without installing, download the standalone **Rillboard.exe** and open it directly.

Rillboard requires Windows 10 or 11 (64-bit), .NET Framework 4.8, and the Microsoft Edge WebView2 Runtime. Boards and history are stored under `%LOCALAPPDATA%\CraftSketchDesktop`. Installing an update keeps those files.

Choose **Import PDF or slides** on the home screen, or **Import PDF or PowerPoint…** in the board menu. Pages appear below your existing work in reading order. The pen is active immediately. PDF import uses Windows. PPT and PPTX import use an installed copy of PowerPoint or WPS Presentation. Press **Ctrl+V** on the canvas to paste a picture. Drag a corner to resize it proportionally.

## Install on Linux

On Ubuntu, Debian or Linux Mint, install `downloads/rillboard.deb`. On other desktops, extract `downloads/rillboard-linux.tar.gz` and run `sh rillboard/linux/install.sh`. Rillboard needs Python 3 and a desktop browser; Chromium or Google Chrome opens it in its own window. Boards are stored in that browser's local storage. See [the Linux notes](linux/README.md).

## Live teaching

Live teaching is available in the Windows app only.

Open Rillboard’s menu, choose **Settings**, and select **Add teaching** under **Add-ons**. Select **Set up** to connect a local MCP client. Node.js 18 or later is required for the connector.

Ask your connected assistant to use the whiteboard. Each chat can keep a separate scrolling lesson. Select a mark and choose **Ask teacher** for feedback. Use **Review lesson** to revisit earlier writing. See [the teaching guide](TEACHER.md) for setup and the tool interface.

## Build from source

On Windows, install Node.js 18 or later and run these commands from the repository root.

```powershell
npm.cmd test
npm.cmd run build
npm.cmd run verify:desktop
npm.cmd run verify:ink
npm.cmd run verify:ink-storage
npm.cmd run verify:teacher
npm.cmd run verify:bridge
```

Run `verify:ink` on an idle interactive Windows desktop. It briefly moves the mouse over its own windows and tests restart and recovery in an isolated profile. `verify:ink-storage` checks autosave and recovery without opening windows or moving the pointer.

The build needs [Inno Setup 6](https://jrsoftware.org/isinfo.php) (`winget install JRSoftware.InnoSetup`) and produces `dist\Rillboard-Setup.exe` (the setup wizard, from `windows/installer.iss`), `dist\Rillboard.exe` and `dist\Rillboard Windows.zip`. The Windows app embeds the drawing workspace and fonts for offline use.

The Linux packages build on Linux or macOS with Node.js 18 or later, Python 3 and `tar`. `npm run build:linux` writes `dist/rillboard-linux.tar.gz` and `dist/rillboard.deb`; copy both into `downloads/` to publish them on the download page.

Official Windows releases are built by GitHub Actions (`.github/workflows/release.yml`) when a `v*` tag is pushed, and published on the [releases page](https://github.com/gaffar273/Rillboard/releases).

## Install with winget

```powershell
winget install AGSLabs.Rillboard
```

The package becomes available once it is accepted into the [Windows Package Manager community repository](https://github.com/microsoft/winget-pkgs) ([submission](https://github.com/microsoft/winget-pkgs/pull/509378)). Manifests live in `winget/`.

## Privacy

This program will not transfer any information to other networked systems unless specifically requested by the user or the person installing or operating it. Boards and history stay on the computer. Live teaching connects only to an assistant the user starts on the same computer.

## License

Rillboard is source available under the [Rillboard Educational Use License](LICENSE). You may study the code and use the unmodified app for noncommercial teaching and learning. [Request written permission](https://github.com/gaffar273/Rillboard/issues) before modifying, redistributing, selling or using it commercially, including for paid courses.

Earlier MIT releases retain their original terms. [Third-party components](windows/THIRD-PARTY-NOTICES.txt) retain their own licenses.
