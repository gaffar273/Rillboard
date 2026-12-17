using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Ink;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Shapes;
using Forms = System.Windows.Forms;

// Keep native tablet input and desktop ink independent of the WebView and its board history.
internal sealed partial class DesktopInk {
    const int ExtendedStyle = -20, Transparent = 0x20;
    const uint NoActivate = 0x10, NoMove = 2, NoSize = 1, FrameChanged = 0x20;
    static readonly IntPtr Topmost = new IntPtr(-1);
    [DllImport("user32.dll")] static extern int GetWindowLong(IntPtr window, int index);
    [DllImport("user32.dll", SetLastError=true)] static extern int SetWindowLong(IntPtr window, int index, int style);
    [DllImport("user32.dll", SetLastError=true)] static extern bool SetWindowPos(IntPtr window, IntPtr order, int x, int y, int w, int h, uint flags);

    readonly InkCanvas canvas = new InkCanvas {
        Background = Brushes.Transparent,
        EditingModeInverted = InkCanvasEditingMode.EraseByStroke,
        FocusVisualStyle = null
    };
    readonly Window layer, tools;
    readonly Popup options;
    DesktopProjection projection;
    System.Drawing.Bitmap boardFrame;
    Forms.Screen sourceScreen;
    readonly Action<object> addToBoard;
    readonly Canvas guide = new Canvas { Background = Brushes.Transparent, Visibility = Visibility.Collapsed };
    readonly Ellipse laser = new Ellipse {
        Width = 28, Height = 28, Fill = new SolidColorBrush(Color.FromArgb(55,255,0,0)),
        Stroke = Brushes.Red, StrokeThickness = 3, Visibility = Visibility.Hidden
    };
    readonly Rectangle selection = new Rectangle {
        Fill = new SolidColorBrush(Color.FromArgb(95,90,100,115)), Stroke = Brushes.White,
        StrokeThickness = 1, Visibility = Visibility.Hidden
    };
    Point? anchor;
    System.Windows.Threading.DispatcherTimer captureTimer;
    bool editing;
    readonly Action returnToBoard;
    readonly List<StrokeCollection> history = new List<StrokeCollection> { new StrokeCollection() };
    readonly Color[] palette = {
        Color.FromRgb(224,49,49), Color.FromRgb(35,92,225), Color.FromRgb(0,148,106),
        Color.FromRgb(255,208,20), Color.FromRgb(25,35,53), Colors.White
    };
    readonly string[] modes = { "Pointer", "Pen", "Marker", "Eraser", "Laser", "Area" };
    readonly UniformGrid colors, widths;
    int position, penColor, markerColor = 3, penWidth = 1, markerWidth = 1, eraserWidth = 1;
    string mode;
    bool disposing, placed, wholeStroke;

    internal DesktopInk(string profile, Action onReturn, Action<object> onTransfer) {
        returnToBoard = onReturn;
        addToBoard = onTransfer;
        store = new DesktopInkStore(profile);
        using (var stream = typeof(DesktopInk).Assembly.GetManifestResourceStream("DesktopTools.xaml"))
            tools = (Window)XamlReader.Load(stream);
        var surface = new Grid();
        surface.Children.Add(pageImage);
        surface.Children.Add(canvas);
        surface.Children.Add(guide);
        guide.Children.Add(laser);
        guide.Children.Add(selection);
        guide.Children.Add(captureHint);
        guide.MouseMove += MoveGuide;
        guide.MouseLeave += delegate { laser.Visibility = Visibility.Hidden; };
        guide.MouseLeftButtonDown += delegate(object sender, MouseButtonEventArgs e) {
            if (frozen != null && guide.CaptureMouse()) anchor = e.GetPosition(guide);
        };
        guide.MouseLeftButtonUp += FinishArea;
        guide.LostMouseCapture += delegate { anchor = null; selection.Visibility = Visibility.Hidden; };
        guide.MouseRightButtonDown += delegate { Select("Pointer"); };
        layer = new Window {
            Title = "Rillboard desktop ink", WindowStyle = WindowStyle.None,
            ResizeMode = ResizeMode.NoResize, AllowsTransparency = true, Background = Brushes.Transparent,
            ShowInTaskbar = false, ShowActivated = false, Topmost = true, Content = surface
        };
        Stylus.SetIsPressAndHoldEnabled(canvas, false);
        Stylus.SetIsFlicksEnabled(canvas, false);
        foreach (var window in new[] { layer, tools }) {
            window.Closing += delegate(object sender, CancelEventArgs e) {
                if (!disposing) { e.Cancel = true; returnToBoard(); }
            };
            window.PreviewKeyDown += OnKey;
        }
        var grip = (Border)tools.FindName("Grip");
        grip.MouseLeftButtonDown += delegate {
            ClosePanels();
            if (Mouse.LeftButton == MouseButtonState.Pressed) tools.DragMove();
            KeepVisible();
        };
        ButtonFor("Fold").Click += delegate {
            ClosePanels();
            var list = (StackPanel)tools.FindName("ToolList");
            bool fold = list.Visibility == Visibility.Visible;
            list.Visibility = fold ? Visibility.Collapsed : Visibility.Visible;
            var toggle = ButtonFor("Fold");
            toggle.ToolTip = fold ? "Expand toolbar" : "Collapse toolbar";
            AutomationProperties.SetName(toggle, (string)toggle.ToolTip);
            ((Path)tools.FindName("Chevron")).LayoutTransform = new RotateTransform(fold ? 180 : 0);
            tools.UpdateLayout();
            KeepVisible();
        };
        ButtonFor("Board").Click += delegate { returnToBoard(); };
        ButtonFor("Project").Click += delegate { ShowProjectionMenu(); };
        options = (Popup)tools.FindName("Options");
        foreach (string name in modes)
            if (name != "Area") ButtonFor(name).Click += delegate { Select(name); };
        foreach (string name in new[] { "Pen", "Marker", "Eraser" }) ConfigureOptions(name);
        ButtonFor("Whole").Click += delegate { wholeStroke = true; Select("Eraser"); };
        InitializeCapture();
        InitializeMedia(profile);
        ButtonFor("Keyboard").Click += delegate {
            Select("Pointer");
            try { System.Diagnostics.Process.Start(System.IO.Path.Combine(Environment.SystemDirectory, "osk.exe")); }
            catch (Win32Exception ex) { MessageBox.Show(tools, ex.Message, "On-screen keyboard"); }
        };

        colors = (UniformGrid)tools.FindName("Colors");
        widths = (UniformGrid)tools.FindName("Widths");
        string[] names = { "Red", "Blue", "Green", "Yellow", "Black", "White" };
        for (int i = 0; i < palette.Length; i++) {
            int index = i;
            AddChoice(colors, names[i], palette[i], 19, delegate {
                if (mode == "Marker") markerColor = index;
                else penColor = index;
            });
        }
        for (int i = 0; i < 3; i++) {
            int index = i;
            AddChoice(widths, new[] { "Thin", "Medium", "Thick" }[i], palette[4], 5 + i * 6, delegate {
                if (mode == "Marker") markerWidth = index;
                else if (mode == "Eraser") { eraserWidth = index; wholeStroke = false; }
                else penWidth = index;
            });
        }
        ButtonFor("Clear").Click += delegate { editing = false; canvas.Strokes.Clear(); };
        ButtonFor("Undo").Click += delegate { Restore(position - 1); };
        ButtonFor("Redo").Click += delegate { Restore(position + 1); };
        InitializeFiles();
        canvas.Strokes.StrokesChanged += Record;
        layer.PreviewMouseDown += delegate { editing = false; };
        layer.PreviewStylusDown += delegate { editing = false; };
        UpdateHistoryButtons();
    }

    Button ButtonFor(string name) { return (Button)tools.FindName(name); }

    void ConfigureOptions(string name) {
        var button = ButtonFor(name);
        var hold = new System.Windows.Threading.DispatcherTimer { Interval = TimeSpan.FromMilliseconds(450) };
        bool held = false;
        Stylus.SetIsPressAndHoldEnabled(button, false);
        hold.Tick += delegate {
            hold.Stop();
            if (button.IsPressed) { held = true; ShowOptions(name); }
        };
        button.PreviewMouseLeftButtonDown += delegate { held = false; hold.Start(); };
        button.LostMouseCapture += delegate { hold.Stop(); };
        button.PreviewMouseLeftButtonUp += delegate(object sender, MouseButtonEventArgs e) {
            hold.Stop();
            var p = e.GetPosition(button);
            if (held || (p.X >= button.ActualWidth - 26 && p.Y > button.ActualHeight / 2)) {
                e.Handled = true;
                button.ReleaseMouseCapture();
                ShowOptions(name);
            }
        };
        button.MouseRightButtonUp += delegate { ShowOptions(name); };
    }
    void ShowOptions(string name) {
        Select(name);
        ((TextBlock)tools.FindName("Heading")).Text = name;
        colors.Visibility = name == "Eraser" ? Visibility.Collapsed : Visibility.Visible;
        ButtonFor("Whole").Visibility = name == "Eraser" ? Visibility.Visible : Visibility.Collapsed;
        ButtonFor("Whole").Tag = wholeStroke ? "selected" : null;
        options.PlacementTarget = ButtonFor(name);
        options.IsOpen = true;
    }

    void AddChoice(Panel panel, string label, Color color, int size, Action change) {
        var button = new Button {
            ToolTip = label, Height = 30,
            Content = new Ellipse {
                Width = size, Height = size, Fill = new SolidColorBrush(color),
                Stroke = new SolidColorBrush(Color.FromArgb(70,38,57,90))
            }
        };
        AutomationProperties.SetName(button, label);
        button.Click += delegate { change(); Select(mode); };
        panel.Children.Add(button);
    }

    // The canvas is a layered HWND. WS_EX_TRANSPARENT passes input through even
    // the painted pixels to other processes. The tools have their own HWND.
    void Select(string name) {
        if (name != "Area") EndCapture();
        options.IsOpen = false;
        guide.ReleaseMouseCapture();
        guide.Visibility = name == "Laser" || name == "Area" ? Visibility.Visible : Visibility.Collapsed;
        guide.Cursor = name == "Laser" ? Cursors.None : Cursors.Cross;
        laser.Visibility = Visibility.Hidden;
        bool pointer = name == "Pointer", marker = name == "Marker";
        // Never let a screenshot conceal live controls in click-through mode.
        pageImage.Visibility = pointer ? Visibility.Hidden : Visibility.Visible;
        var hwnd = new WindowInteropHelper(layer).Handle;
        int style = GetWindowLong(hwnd, ExtendedStyle);
        int next = pointer ? style | Transparent : style & ~Transparent;
        if (style != next) {
            if (SetWindowLong(hwnd, ExtendedStyle, next) == 0)
                throw new Win32Exception(Marshal.GetLastWin32Error());
            Position(layer, 0, 0, 0, 0, NoMove | NoSize | FrameChanged);
        }
        mode = name;
        int color = marker ? markerColor : penColor;
        int width = marker ? markerWidth : name == "Eraser" ? eraserWidth : penWidth;
        double size = new[] { 2.0, 4.0, 8.0 }[width];
        canvas.DefaultDrawingAttributes = new DrawingAttributes {
            Color = palette[color], IsHighlighter = marker, IgnorePressure = marker,
            Width = marker ? size * 3 : size, Height = marker ? size * 4 : size,
            StylusTip = marker ? StylusTip.Rectangle : StylusTip.Ellipse
        };
        // A zero-alpha background would let pen-down events miss empty regions.
        canvas.Background = pointer ? Brushes.Transparent : new SolidColorBrush(Color.FromArgb(1,0,0,0));
        double diameter = new[] { 12, 28, 54 }[eraserWidth];
        canvas.EraserShape = new EllipseStylusShape(diameter, diameter);
        canvas.EditingModeInverted = wholeStroke ? InkCanvasEditingMode.EraseByStroke : InkCanvasEditingMode.EraseByPoint;
        canvas.EditingMode = name == "Eraser" ? canvas.EditingModeInverted :
            marker || name == "Pen" ? InkCanvasEditingMode.Ink : InkCanvasEditingMode.None;
        foreach (string tool in modes) ButtonFor(tool).Tag = name == tool ? "selected" : null;
        for (int i = 0; i < colors.Children.Count; i++)
            ((Button)colors.Children[i]).Tag = color == i ? "selected" : null;
        for (int i = 0; i < widths.Children.Count; i++)
            ((Button)widths.Children[i]).Tag = width == i && !(mode == "Eraser" && wholeStroke) ? "selected" : null;
    }

    void MoveGuide(object sender, MouseEventArgs e) {
        var p = e.GetPosition(guide);
        if (mode == "Laser") {
            Canvas.SetLeft(laser, p.X - laser.Width / 2);
            Canvas.SetTop(laser, p.Y - laser.Height / 2);
            laser.Visibility = Visibility.Visible;
        } else if (anchor.HasValue) {
            captureHint.Visibility = Visibility.Hidden;
            var box = new Rect(anchor.Value, p);
            Canvas.SetLeft(selection, box.Left);
            Canvas.SetTop(selection, box.Top);
            selection.Width = box.Width;
            selection.Height = box.Height;
            selection.Visibility = Visibility.Visible;
        }
    }
    // InkCanvas replaces partially erased strokes with fragments. Share unchanged
    // strokes across undo entries instead of copying tablet samples per edit.
    void Record(object sender, StrokeCollectionChangedEventArgs args) {
        // A single eraser drag may replace several fragments.
        if (editing && position > 0) position--;
        editing = args.Removed.Count > 0;
        history.RemoveRange(position + 1, history.Count - position - 1);
        history.Add(new StrokeCollection(canvas.Strokes));
        if (history.Count > 51) history.RemoveAt(0);
        position = history.Count - 1;
        UpdateHistoryButtons();
        ScheduleSave();
    }
    void Restore(int index) {
        if (index < 0 || index >= history.Count) return;
        editing = false;
        canvas.Strokes.StrokesChanged -= Record;
        canvas.Strokes = new StrokeCollection(history[index]);
        canvas.Strokes.StrokesChanged += Record;
        position = index;
        UpdateHistoryButtons();
        ScheduleSave();
    }
    void UpdateHistoryButtons() {
        ButtonFor("Clear").IsEnabled = canvas.Strokes.Count > 0;
        ButtonFor("Undo").IsEnabled = position > 0;
        ButtonFor("Redo").IsEnabled = position < history.Count - 1;
    }
    void OnKey(object sender, KeyEventArgs e) {
        if (captureTimer != null || frozen != null) {
            if (e.Key == Key.Escape) Select("Pointer");
        } else if (e.Key == Key.Escape) {
            if (library.IsOpen || destinations.IsOpen || files.IsOpen || options.IsOpen) { ClosePanels(); e.Handled = true; return; }
            if (mode == "Pointer") returnToBoard();
            else Select("Pointer");
        } else if (Keyboard.Modifiers == ModifierKeys.Control && e.Key == Key.S) {
            ShowFiles();
        } else if (Keyboard.Modifiers == ModifierKeys.Control && (e.Key == Key.Z || e.Key == Key.Y)) {
            Restore(position + (e.Key == Key.Z ? -1 : 1));
        } else return;
        e.Handled = true;
    }

    static void Position(Window window, int x, int y, int w, int h, uint flags) {
        if (!SetWindowPos(new WindowInteropHelper(window).Handle, Topmost, x, y, w, h, flags | NoActivate))
            throw new Win32Exception(Marshal.GetLastWin32Error());
    }

    // Use physical screen coordinates, including negative origins on secondary monitors.
    void KeepVisible() {
        var hwnd = new WindowInteropHelper(tools).Handle;
        var area = Forms.Screen.FromHandle(hwnd).WorkingArea;
        var content = (FrameworkElement)tools.Content;
        var scale = PresentationSource.FromVisual(tools).CompositionTarget.TransformToDevice.M22;
        double fit = Math.Min(1, (area.Height - 8) / (scale * (content.ActualHeight + 10)));
        content.LayoutTransform = new ScaleTransform(fit, fit);
        tools.UpdateLayout();
        var start = tools.PointToScreen(new Point());
        var end = tools.PointToScreen(new Point(tools.ActualWidth, tools.ActualHeight));
        int x = Math.Max(area.Left, Math.Min((int)start.X, area.Right - (int)(end.X - start.X)));
        int y = Math.Max(area.Top, Math.Min((int)start.Y, area.Bottom - (int)(end.Y - start.Y)));
        Position(tools, x, y, 0, 0, NoSize);
    }

    void ShowProjectionMenu() {
        var menu = new ContextMenu { PlacementTarget = ButtonFor("Project"), Placement = PlacementMode.Right };
        foreach (var display in Forms.Screen.AllScreens) {
            if (display.DeviceName == sourceScreen.DeviceName) continue;
            string suffix = Forms.Screen.AllScreens.Length > 2 ? " on " + display.DeviceName : "";
            var board = new MenuItem { Header = "Show board only" + suffix, IsEnabled = boardFrame != null };
            var live = new MenuItem { Header = "Share live desktop" + suffix };
            board.Click += delegate { Project(display, false); };
            live.Click += delegate { Project(display, true); };
            menu.Items.Add(board);
            menu.Items.Add(live);
        }
        var stop = new MenuItem { Header = "Stop projection", IsEnabled = projection != null };
        stop.Click += delegate { projection.Close(); };
        menu.Items.Add(stop);
        menu.IsOpen = true;
    }
    void Project(Forms.Screen display, bool live) {
        if (projection != null) projection.Close();
        var label = (TextBlock)tools.FindName("ProjectLabel");
        projection = new DesktopProjection(sourceScreen.Bounds, display.Bounds);
        projection.FormClosed += delegate {
            projection = null;
            label.Text = "Project";
            ButtonFor("Project").Tag = null;
        };
        label.Text = live ? "Live" : "Board only";
        ButtonFor("Project").Tag = "selected";
        projection.Show();
        if (live) projection.ShowDesktop();
        else projection.ShowBoard(boardFrame);
    }
    internal void Show(Forms.Screen screen, System.Drawing.Bitmap board) {
        sourceScreen = screen;
        boardFrame = board;
        ButtonFor("Project").Visibility = Forms.Screen.AllScreens.Length > 1 ? Visibility.Visible : Visibility.Collapsed;
        var bounds = Forms.SystemInformation.VirtualScreen;
        layer.Show();
        Position(layer, bounds.X, bounds.Y, bounds.Width, bounds.Height, 0);
        Select(mode ?? (pageImage.Source == null ? "Pointer" : "Pen"));
        LayoutPageImage();
        if (!placed) {
            tools.Owner = layer;
            var area = screen.WorkingArea;
            var scale = PresentationSource.FromVisual(layer).CompositionTarget.TransformFromDevice;
            tools.Left = area.Left * scale.M11 + 14;
            tools.Top = area.Top * scale.M22 + 150;
            placed = true;
        }
        tools.Show();
        tools.UpdateLayout();
        KeepVisible();
    }
    internal void Hide() {
        FlushInk();
        if (projection != null) projection.Close();
        if (boardFrame != null) { boardFrame.Dispose(); boardFrame = null; }
        if (captureTimer != null || frozen != null) Select("Pointer");
        ClosePanels();
        guide.ReleaseMouseCapture();
        tools.Hide();
        layer.Hide();
    }
    internal void Close() {
        saveTimer.Stop();
        disposing = true;
        EndCapture();
        ClosePanels();
        tools.Close();
        layer.Close();
    }
}
