using System;
using System.Drawing;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Windows.Forms;
using System.Windows.Interop;
using InkCanvas = System.Windows.Controls.InkCanvas;
using Window = System.Windows.Window;
using Point = System.Drawing.Point;
using Application = System.Windows.Forms.Application;
using Button = System.Windows.Controls.Button;
using Cursor = System.Windows.Forms.Cursor;

// Run on an interactive Windows desktop. Only send mouse presses over the
// test app's own windows. Never draw on or capture the underlying desktop.
[ComVisible(true), ClassInterface(ClassInterfaceType.None)]
public sealed class InkScript : IScriptDone {
    public string Result;
    public int Invoke(int error, string value) { Result = value; return 0; }
}

static class InkCheck {
    [StructLayout(LayoutKind.Sequential)]
    struct LastInput { public uint Size, Time; }
    [DllImport("user32.dll")] static extern bool GetLastInputInfo(ref LastInput info);
    static bool WaitForIdle() {
        var input = new LastInput { Size = 8 };
        for (int i = 0; i < 120; i++) {
            if (GetLastInputInfo(ref input) && unchecked((uint)Environment.TickCount - input.Time) > 12000) return true;
            System.Threading.Thread.Sleep(500);
        }
        return false;
    }
    [DllImport("user32.dll")] static extern IntPtr WindowFromPoint(Point p);
    [DllImport("user32.dll")] static extern void mouse_event(uint flags, int x, int y, int delta, UIntPtr extra);
    static object Field(object owner, string name) {
        return owner.GetType().GetField(name, BindingFlags.NonPublic | BindingFlags.Instance).GetValue(owner);
    }
    static void Pump(int ms) {
        var clock = System.Diagnostics.Stopwatch.StartNew();
        while (clock.ElapsedMilliseconds < ms) { Application.DoEvents(); System.Threading.Thread.Sleep(5); }
    }
    static void Check(bool ok, string message) {
        if (!ok) throw new Exception(message);
        Console.WriteLine("PASS " + message);
    }
    static string Script(Form board, string source) {
        var view = (IWebView)Field(board, "webview");
        var callback = new InkScript();
        Marshal.ThrowExceptionForHR(view.ExecuteScript(source, callback));
        for (int i = 0; i < 200 && callback.Result == null; i++) Pump(20);
        return callback.Result;
    }
    static void Drag(IntPtr target, Point start, int length, int height = 0, int hold = 50) {
        Cursor.Position = start;
        Pump(60);
        if (Cursor.Position != start || Control.MouseButtons != MouseButtons.None)
            throw new Exception("Pointer in use. Input cancelled.");
        if (WindowFromPoint(start) != target)
            throw new Exception("Another window covers the test at " + start + ". Input cancelled.");
        mouse_event(2,0,0,0,UIntPtr.Zero);
        try {
            Pump(hold);
            var expected = start;
            for (int i = 1; i <= length; i += 4) {
                if (Cursor.Position != expected) throw new Exception("Pointer in use. Drag cancelled.");
                expected = new Point(start.X + i, start.Y + height * i / length);
                Cursor.Position = expected;
                Pump(6);
            }
        } finally { mouse_event(4,0,0,0,UIntPtr.Zero); }
        Pump(150);
    }
    static void Click(Window tools, string name, int hold = 50) {
        var button = (Button)tools.FindName(name);
        var center = button.PointToScreen(new System.Windows.Point(button.ActualWidth/2, button.ActualHeight/2));
        Drag(((HwndSource)System.Windows.PresentationSource.FromVisual(button)).Handle, new Point((int)center.X,(int)center.Y), 0, 0, hold);
    }
    static void ImportByDrop(Form source, Window tools, string path, Point start) {
        var button = (Button)tools.FindName("Library");
        var center = button.PointToScreen(new System.Windows.Point(30,20));
        var end = new Point((int)center.X,(int)center.Y);
        var hwnd = new WindowInteropHelper(tools).Handle;
        Cursor.Position = start;
        Pump(80);
        if (WindowFromPoint(start) != source.Handle || WindowFromPoint(end) != hwnd || Control.MouseButtons != MouseButtons.None)
            throw new Exception("Import endpoints unavailable.");
        var data = new DataObject(DataFormats.FileDrop, new[] { path });
        using (var timer = new Timer { Interval = 100 }) {
            int tick = 0;
            timer.Tick += delegate {
                if (++tick == 1 && WindowFromPoint(end) == hwnd) Cursor.Position = end;
                if (tick >= 3) { timer.Stop(); mouse_event(4,0,0,0,UIntPtr.Zero); }
            };
            mouse_event(2,0,0,0,UIntPtr.Zero);
            timer.Start();
            try { source.DoDragDrop(data, DragDropEffects.Copy); }
            finally { timer.Stop(); mouse_event(4,0,0,0,UIntPtr.Zero); }
            Pump(200);
        }
    }
    static void DropTile(Window tools, IntPtr target, Point end) {
        var list = (System.Windows.Controls.StackPanel)tools.FindName("MediaItems");
        var row = (System.Windows.Controls.DockPanel)list.Children[0];
        var tile = (System.Windows.Controls.Border)row.Children[0];
        var center = tile.PointToScreen(new System.Windows.Point(tile.ActualWidth/2,tile.ActualHeight/2));
        var start = new Point((int)center.X,(int)center.Y);
        Cursor.Position = start;
        Pump(80);
        if (WindowFromPoint(start) != ((HwndSource)System.Windows.PresentationSource.FromVisual(tile)).Handle ||
            WindowFromPoint(end) != target || Control.MouseButtons != MouseButtons.None)
            throw new Exception("Drag endpoints unavailable.");
        // OLE enters a nested message loop during DoDragDrop.
        using (var timer = new Timer { Interval = 90 }) {
            int tick = 0;
            timer.Tick += delegate {
                if (++tick == 1) Cursor.Position = new Point(start.X + 16, start.Y);
                if (tick == 2 && WindowFromPoint(end) == target) Cursor.Position = end;
                if (tick >= 4) { timer.Stop(); mouse_event(4,0,0,0,UIntPtr.Zero); }
            };
            mouse_event(2,0,0,0,UIntPtr.Zero);
            timer.Start();
            Pump(1000);
        }
    }
    static void PageAction(Window tools, string name) {
        Click(tools, "Files");
        Click(tools, name);
    }
    static void CheckInkFiles(string run, InkCanvas canvas) {
        var store = typeof(IWebView).Assembly.GetType("DesktopInkStore");
        var flags = BindingFlags.Static | BindingFlags.NonPublic;
        string copy = Path.Combine(run, "copy.isf"), png = Path.Combine(run, "ink.png");
        var reopened = (System.Windows.Ink.StrokeCollection)store.GetMethod("Read",flags).Invoke(null,new object[]{copy});
        Check(reopened.Count == 3 && reopened[2].DrawingAttributes.IsHighlighter &&
            reopened[0].StylusPoints.Count == canvas.Strokes[0].StylusPoints.Count, "Portable file keeps pen samples and highlighter");
        using (var bitmap = new Bitmap(png)) {
            int colored = 0;
            for (int x=0; x<bitmap.Width; x++) for (int y=0; y<bitmap.Height; y++) {
                Color pixel = bitmap.GetPixel(x,y);
                if (pixel.A > 0 && pixel.B > pixel.R) colored++;
            }
            Check(bitmap.GetPixel(0,0).A == 0 && colored > 50, "Transparent export contains blue handwriting and transparent margins");
        }
    }
    static void SaveToolbar(System.Windows.FrameworkElement tools, string folder, string name = "toolbar.png") {
        var image = new System.Windows.Media.Imaging.RenderTargetBitmap((int)Math.Ceiling(tools.ActualWidth),
            (int)Math.Ceiling(tools.ActualHeight),96,96,System.Windows.Media.PixelFormats.Pbgra32);
        image.Render(tools);
        var encoder = new System.Windows.Media.Imaging.PngBitmapEncoder();
        encoder.Frames.Add(System.Windows.Media.Imaging.BitmapFrame.Create(image));
        using (var file = File.Create(Path.Combine(folder,name))) encoder.Save(file);
    }
    [STAThread]
    static int Main(string[] args) {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        if (args.Length > 1 && args[1] == "storage") {
            try { InkStorageCheck.Run(args[0]); return 0; }
            catch (Exception error) { Console.WriteLine("FAIL " + error); return 1; }
        }
        if (args.Length == 1 && !WaitForIdle()) {
            Console.WriteLine("Desktop is busy. Run this check on an idle interactive desktop.");
            return 1;
        }
        Point original = Cursor.Position;
        var type = typeof(IWebView).Assembly.GetType("DrawingWindow");
        var board = (Form)Activator.CreateInstance(type, BindingFlags.Instance|BindingFlags.NonPublic,
            null, new object[] { Path.Combine(args[0],"profile") },null);
        using (var target = new Form { Text = "Rillboard input test", StartPosition = FormStartPosition.Manual,
                                       FormBorderStyle = FormBorderStyle.None, Bounds = SystemInformation.VirtualScreen, BackColor = Color.White }) {
            try {
                // The test surface fills the display below the topmost ink layer.
                target.Show();
                int downs = 0, moves = 0;
                target.MouseDown += delegate { downs++; };
                target.MouseMove += delegate(object sender, MouseEventArgs e) { if (e.Button == MouseButtons.Left) moves++; };
                board.Show();
                for (int i = 0; i < 200 && (Field(board,"webview") == null || board.Controls[0].Visible); i++) Pump(50);
                string open = "document.querySelector('#desktop-mode').click();true";
                Check(Script(board,open) == "true","Desktop button in the real WebView");
                Pump(500);
                for (int i = 0; i < 100 && !(bool)Field(board,"desktopActive"); i++) Pump(40);
                var ink = Field(board,"desktopInk");
                if (ink == null || !(bool)Field(board,"desktopActive"))
                    throw new Exception("Desktop did not open. " + Script(board,"document.querySelector('#toast').textContent"));
                Window tools = (Window)Field(ink,"tools"), layer = (Window)Field(ink,"layer");
                var canvas = (InkCanvas)Field(ink,"canvas");
                string chosen = null;
                ink.GetType().GetField("InkDialog",BindingFlags.Instance | BindingFlags.NonPublic).SetValue(ink,
                    new Func<Microsoft.Win32.FileDialog,bool?>(delegate(Microsoft.Win32.FileDialog dialog) {
                        if (chosen == null) return false;
                        dialog.FileName = Path.Combine(args[0],chosen);
                        return true;
                    }));
                IntPtr hwnd = new WindowInteropHelper(layer).Handle;
                var centerScreen = Screen.PrimaryScreen.Bounds;
                var start = new Point(centerScreen.Width / 2 - 80, centerScreen.Height / 2);
                var middle = new Point(start.X+60, start.Y);
                string file = Path.Combine(args[0],"profile","DesktopInk","page-000001.isf");
                if (args.Length > 1) {
                    if (args[1] == "recovery") {
                        Check(((System.Windows.Controls.TextBlock)tools.FindName("Status")).Text == "Recovered" &&
                            canvas.Strokes.Count == 3, "Damaged page recovers from the last valid backup");
                        chosen = "copy.isf";
                        PageAction(tools,"LoadInk");
                        Check(canvas.Strokes.Count == 3 && File.Exists(Path.Combine(args[0],"profile","DesktopInk","page-000003.isf")),
                            "Open ink creates an independent page");
                        Click(tools,"Pen");
                        Click(tools,"Library");
                        DropTile(tools,hwnd,start);
                        Check(canvas.Strokes.Count==0 && File.Exists(Path.Combine(args[0],"profile","DesktopInk","page-000004.png")),
                            "Dropping a thumbnail on the ink surface creates an independent image page");
                        return 0;
                    }
                    if (args[1] == "cleared") {
                        Check(canvas.Strokes.Count == 0,"Clear remains empty after restart");
                        Click(tools,"Undo");
                        Check(canvas.Strokes.Count == 3,"Undo after restart restores the last saved handwriting");
                        Pump(850);
                        Click(tools,"Clear");
                        return 0;
                    }
                    Check(canvas.Strokes.Count == 1 && canvas.Strokes[0].DrawingAttributes.Color.B == 225,
                        "A new process restores the active page, including the final stroke on close");
                    Check(((System.Windows.Controls.Image)Field(ink,"pageImage")).Source != null, "Captured background restored after restart");
                    Click(tools,"Library");
                    Check(((System.Windows.Controls.Panel)tools.FindName("MediaItems")).Children.Count == 2, "Library survives restart");
                    Click(tools,"CloseLibrary");
                    PageAction(tools,"PrevPage");
                    Check(((System.Windows.Controls.Image)Field(ink,"pageImage")).Source == null, "No image on previous page");
                    Check(canvas.Strokes.Count == 3 && canvas.Strokes[0].DrawingAttributes.Color.B == 225,
                        "The first ink page survives restart with its own color");
                    PageAction(tools,"SendInk");
                    Pump(550);
                    Check(!layer.IsVisible && Script(board,"document.querySelectorAll('#scene > [data-element]').length") == "4",
                        "Three editable strokes appended beside the saved capture");
                    Check(Script(board,"JSON.parse(window.DrawingStorage.getItem('local-excalidraw-v1')).elements.filter(e=>e.type==='pencil' && e.points.length).length") == "3",
                        "Board storage contains editable points");
                    Check(Script(board,"document.querySelector('[data-action=undo]').click();document.querySelectorAll('#scene > [data-element]').length") == "1",
                        "One undo removes only the transferred ink");
                    Script(board,open);
                    Pump(450);
                    Click(tools,"Clear");
                    return 0;
                }
                Check(board.WindowState == FormWindowState.Minimized && WindowFromPoint(start) == target.Handle,"Cursor starts over a live window");
                double expanded = tools.ActualHeight;
                Click(tools,"Fold");
                Check(tools.ActualHeight < 100 && !((Button)tools.FindName("Pen")).IsVisible, "Collapse floating tools");
                Click(tools,"Fold");
                Check(Math.Abs(tools.ActualHeight-expanded)<3 && ((Button)tools.FindName("Pen")).IsVisible,"Expand floating tools");
                Click(tools,"Pen",650);
                var options = (System.Windows.Controls.Primitives.Popup)tools.FindName("Options");
                Check(options.IsOpen,"Hold Pen for options");
                var blue = (Button)((System.Windows.Controls.Panel)tools.FindName("Colors")).Children[1];
                var pt = blue.PointToScreen(new System.Windows.Point(blue.ActualWidth/2,blue.ActualHeight/2));
                Drag(((HwndSource)System.Windows.PresentationSource.FromVisual(blue)).Handle,new Point((int)pt.X,(int)pt.Y),0);
                Check(!options.IsOpen && canvas.DefaultDrawingAttributes.Color.B == 225,"Select blue ink");
                SaveToolbar(tools,args[0]);
                Check(WindowFromPoint(start) == hwnd && !canvas.DefaultDrawingAttributes.IgnorePressure,"Pen receives input in an empty area with pressure enabled");
                Drag(hwnd,start,120);
                Check(canvas.Strokes.Count == 1 && canvas.Strokes[0].StylusPoints.Count > 3 && downs == 0,"Mouse drag creates a real ink stroke without clicking through");
                Pump(850);
                Check(File.Exists(file) && ((System.Windows.Controls.TextBlock)tools.FindName("Status")).Text == "Saved",
                    "Idle autosave finished before leaving desktop mode");
                Click(tools,"Pointer");
                Drag(target.Handle,middle,50);
                Check(downs == 1 && moves > 0 && canvas.Strokes.Count == 1,"Underlying app receives click and drag through ink");
                Click(tools,"Marker");
                Drag(hwnd,new Point(start.X,start.Y+50),120);
                Check(canvas.Strokes.Count == 2 && canvas.Strokes[1].DrawingAttributes.IsHighlighter,"Marker stroke");
                Click(tools,"Eraser");
                Drag(hwnd,middle,10);
                Check(canvas.Strokes.Count == 3,"Split a stroke with the eraser");
                Click(tools,"Undo");
                Check(canvas.Strokes.Count == 2,"Undo eraser");
                Click(tools,"Redo");
                Check(canvas.Strokes.Count == 3,"Redo eraser");
                chosen = "copy.isf";
                PageAction(tools,"SaveInk");
                chosen = "ink.png";
                PageAction(tools,"SavePng");
                CheckInkFiles(args[0],canvas);
                chosen = "annotated-area.png";
                PageAction(tools,"AreaPng");
                Pump(180);
                Check(Field(ink,"frozen") != null && !tools.IsVisible,"Area freezes before the first click");
                target.BackColor = Color.Black;
                Pump(150);
                using (var sample = new Bitmap(1,1)) {
                    using (var g = Graphics.FromImage(sample))
                        g.CopyFromScreen(new Point(start.X,start.Y-20),Point.Empty,sample.Size);
                    Check(sample.GetPixel(0,0).R == 255, "Frozen preview stays white while the test window turns black");
                }
                Drag(hwnd,new Point(start.X-30,start.Y-30),180,110);
                Pump(350);
                using (var capture = new Bitmap(Path.Combine(args[0],chosen))) {
                    int blueCount = 0, yellowCount = 0, whiteCount = 0;
                    for (int y = 0; y < capture.Height; y++) for (int x = 0; x < capture.Width; x++) {
                        var pixel = capture.GetPixel(x,y);
                        if (pixel.B > pixel.R + 100) blueCount++;
                        if (pixel.R > pixel.B + 70 && pixel.G > 180) yellowCount++;
                        if (pixel.A == 255 && pixel.R == 255 && pixel.G == 255 && pixel.B == 255) whiteCount++;
                    }
                    Check(layer.IsVisible && tools.IsVisible && capture.Width >= 175 && capture.Height >= 105 &&
                        whiteCount > 5000 && blueCount > 100 && yellowCount > 300,
                        "Area to PNG saves the underlying test window with ink and keeps Desktop open");
                }
                Check(Field(ink,"frozen")==null,"Releases the frozen screen after cropping");
                Click(tools,"Area");
                Pump(160);
                Check(layer.IsActive, "Area selection has keyboard focus");
                var escape = new System.Windows.Input.KeyEventArgs(System.Windows.Input.Keyboard.PrimaryDevice,
                    System.Windows.PresentationSource.FromVisual(layer), Environment.TickCount, System.Windows.Input.Key.Escape);
                escape.RoutedEvent = System.Windows.Input.Keyboard.PreviewKeyDownEvent;
                layer.RaiseEvent(escape);
                Pump(100);
                Check(tools.IsVisible && Field(ink,"frozen")==null && (string)Field(ink,"mode")=="Pointer",
                    "Escape cancels frozen selection, restores toolbar and releases frame");
                target.BackColor = Color.White;
                Click(tools,"Eraser");
                Click(tools,"Clear");
                Check(canvas.Strokes.Count == 0,"Clear desktop");
                Click(tools,"Undo");
                Click(tools,"Board");
                Check(!layer.IsVisible && !tools.IsVisible && board.WindowState != FormWindowState.Minimized,"Return to board");
                Check(Script(board,"document.querySelector('#scene').children.length") == "0","Desktop ink stays out of board");
                // Exercise the extended-display path even on a single monitor.
                type.GetMethod("CaptureBoardForProjection",BindingFlags.Instance|BindingFlags.NonPublic).Invoke(board,null);
                for (int i = 0; i < 100 && !layer.IsVisible; i++) Pump(40);
                var frame = Field(ink,"boardFrame") as Bitmap;
                Check(frame != null && frame.Width > 400,"Captured the board for the projector before minimizing");
                Check(layer.IsVisible && canvas.Strokes.Count == 3 && (string)Field(ink,"mode") == "Eraser","Re-enter with desktop ink and last tool");
                Click(tools,"Laser");
                Drag(hwnd,start,100);
                Check(canvas.Strokes.Count == 3 && ((System.Windows.Shapes.Ellipse)Field(ink,"laser")).IsVisible,"Laser leaves no ink");
                Click(tools,"Area");
                Drag(hwnd,new Point(start.X-30,start.Y-30),180,110);
                Pump(600);
                Check(!layer.IsVisible && Script(board,"document.querySelectorAll('#scene image').length") == "1","Region inserted as an image on the board");
                target.BackColor = Color.Lime;
                target.TopMost = true;
                target.BringToFront();
                Pump(150);
                var source = new Rectangle(start, new Size(80, 60));
                var output = new Rectangle(start.X + 100, start.Y, 140, 80);
                var projector = type.Assembly.GetType("DesktopProjection");
                var flags = BindingFlags.Instance|BindingFlags.NonPublic;
                using (var display = (Form)Activator.CreateInstance(projector,flags,null,new object[]{source,output},null))
                using (var still = new Bitmap(80,60)) {
                    display.Show();
                    projector.GetMethod("ShowDesktop",flags).Invoke(display,null);
                    Pump(150);
                    var preview = (PictureBox)Field(display,"picture");
                    Check(((Bitmap)preview.Image).GetPixel(10,10).G > 200 && ((Bitmap)preview.Image).GetPixel(10,10).R < 30,
                        "Live projection copies the test window into a separate region");
                    projector.GetMethod("ShowBoard",flags).Invoke(display,new object[]{still});
                    Pump(180);
                    Check(preview.Image == still,"Board-only projection stops live updates");
                }
                target.TopMost = false;
                Script(board,open);
                Pump(350);
                board.WindowState = FormWindowState.Normal;
                Pump(150);
                Check(!tools.IsVisible && !layer.IsVisible,"Restoring the board also dismisses the overlay");
                Check(board.Controls[0].Visible == false && board.Visible, "WebView is still loaded");
                Script(board,open);
                Pump(500);
                Click(tools,"Destination");
                Click(tools,"ToPage");
                Click(tools,"Area");
                Pump(120);
                Drag(hwnd,new Point(start.X-30,start.Y-30),180,110);
                Pump(600);
                Check(!layer.IsVisible && Script(board,"document.querySelectorAll('#scene image').length") == "2" &&
                    Script(board,"JSON.parse(window.DrawingStorage.getItem('local-excalidraw-v1')).elements.some(e=>e.documentPage)") == "true",
                    "New board page capture preserves earlier content");
                Script(board,"document.querySelector('[data-action=undo]').click()");
                Script(board,open);
                Pump(500);
                Click(tools,"Destination");
                Click(tools,"ToLibrary");
                Click(tools,"Area");
                Pump(120);
                Drag(hwnd,new Point(start.X-30,start.Y-30),180,110);
                Pump(300);
                var library = (System.Windows.Controls.Primitives.Popup)tools.FindName("LibraryPanel");
                var media = Path.Combine(args[0],"profile","DesktopMedia");
                Check(library.IsOpen && Directory.GetFiles(media,"*.png").Length == 1,"Capture directly to library");
                SaveToolbar((System.Windows.FrameworkElement)library.Child,args[0],"library.png");
                var boardButton = (Button)tools.FindName("Board");
                var dest = boardButton.PointToScreen(new System.Windows.Point(30,20));
                DropTile(tools,new WindowInteropHelper(tools).Handle,new Point((int)dest.X,(int)dest.Y));
                Check(!layer.IsVisible && Script(board,"document.querySelectorAll('#scene image').length") == "2",
                    "Drag a media thumbnail to Board");
                Script(board,"document.querySelector('[data-action=undo]').click()");
                Script(board,open);
                Pump(500);
                Click(tools,"Destination");
                Click(tools,"ToInk");
                ImportByDrop(target,tools,Path.Combine(args[0],"annotated-area.png"),start);
                Check(library.IsOpen && File.Exists(Path.Combine(media,"annotated-area.png")),
                    "Native file drop copies an image into the library");
                target.AllowDrop = true;
                string dropped = null;
                target.DragEnter += delegate(object sender, DragEventArgs drag) {
                    if (drag.Data.GetDataPresent(DataFormats.FileDrop)) drag.Effect = DragDropEffects.Copy;
                };
                target.DragDrop += delegate(object sender, DragEventArgs drag) {
                    dropped = ((string[])drag.Data.GetData(DataFormats.FileDrop))[0];
                };
                DropTile(tools,target.Handle,start);
                Check(dropped == Path.Combine(media,"annotated-area.png"),"Cursor drops a library file into a separate window");
                Click(tools,"CloseLibrary");
                Click(tools,"Screen");
                Pump(650);
                Check(((System.Windows.Controls.Image)Field(ink,"pageImage")).Source != null && (string)Field(ink,"mode") == "Pen",
                    "Full screen creates an ink page with a writable background");
                Click(tools,"Pointer");
                Check(!((System.Windows.Controls.Image)Field(ink,"pageImage")).IsVisible,"Cursor reveals underlying apps");
                Click(tools,"Pen");
                Check(((System.Windows.Controls.Image)Field(ink,"pageImage")).IsVisible,"Pen restores the page image");
                Check(canvas.Strokes.Count == 0 && !((Button)tools.FindName("Undo")).IsEnabled,"Fresh ink page has separate history");
                PageAction(tools,"PrevPage");
                Check(canvas.Strokes.Count == 3,"Previous page restores edited ink");
                PageAction(tools,"NextPage");
                Check(canvas.Strokes.Count == 0,"Next page restores blank page");
                Click(tools,"Pen");
                Drag(hwnd,start,100);
                Check(canvas.Strokes.Count == 1,"Last stroke before immediate exit");
                return 0;
            } catch (Exception e) {
                Console.WriteLine("FAIL " + e);
                return 1;
            } finally {
                Cursor.Position = original;
                board.Close();
                for (int i = 0; i < 150 && !board.IsDisposed; i++) Pump(20);
            }
        }
    }
}
