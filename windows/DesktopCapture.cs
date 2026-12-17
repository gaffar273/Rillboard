using System;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Ink;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using Drawing = System.Drawing;
using Forms = System.Windows.Forms;

internal sealed partial class DesktopInk {
    Popup destinations;
    string destination = "Board", captureTarget;
    Drawing.Bitmap frozen;
    Drawing.Rectangle captureBounds;
    readonly Border captureHint = new Border {
        Background = new SolidColorBrush(Color.FromArgb(235,24,41,69)), CornerRadius = new CornerRadius(9),
        Padding = new Thickness(16,9,16,9), Visibility = Visibility.Hidden, IsHitTestVisible = false,
        Child = new TextBlock { Text = "Screen frozen    ·    Drag to capture    ·    Esc to cancel",
            Foreground = Brushes.White, FontSize = 14, FontWeight = FontWeights.SemiBold }
    };
    readonly Image pageImage = new Image {
        IsHitTestVisible = false, Stretch = Stretch.Uniform,
        HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top
    };

    void InitializeCapture() {
        destinations = (Popup)tools.FindName("Destinations");
        destinations.PlacementTarget = ButtonFor("Destination");
        ButtonFor("Destination").Click += delegate {
            ClosePanels();
            destinations.IsOpen = true;
        };
        var choices = new[] { "Board", "Page", "Ink", "Library", "File" };
        var labels = new[] { "Board", "New page", "Ink page", "Library", "PNG" };
        for (int i = 0; i < choices.Length; i++) {
            int index = i;
            var button = ButtonFor("To" + choices[i]);
            button.Tag = i == 0 ? "selected" : null;
            button.Click += delegate {
                ButtonFor("To" + destination).Tag = null;
                destination = choices[index];
                button.Tag = "selected";
                ((TextBlock)tools.FindName("DestinationLabel")).Text = labels[index] + "  ▸";
                destinations.IsOpen = false;
            };
        }
        ButtonFor("Area").Click += delegate { BeginCapture(true, destination); };
        ButtonFor("Screen").Click += delegate { BeginCapture(false, destination); };
    }
    void ClosePanels() {
        files.IsOpen = options.IsOpen = destinations.IsOpen = library.IsOpen = false;
    }

    void BeginCapture(bool area, string target) {
        ClosePanels();
        var previous = pageImage.Visibility;
        Select(area ? "Area" : "Pointer");
        pageImage.Visibility = previous;
        // Avoid tinting the captured pixels with the ink hit-test surface.
        canvas.Background = Brushes.Transparent;
        captureTarget = target;
        captureBounds = area ? Forms.SystemInformation.VirtualScreen :
            Forms.Screen.FromHandle(new WindowInteropHelper(tools).Handle).Bounds;
        tools.Hide();
        if (area) layer.Activate();
        // Allow the compositor to remove the toolbar and popups. Leave ink visible.
        captureTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(100) };
        captureTimer.Tick += delegate {
            captureTimer.Stop();
            captureTimer = null;
            try {
                CheckSize(captureBounds.Width, captureBounds.Height, area ? 64000000 : 32000000);
                frozen = new Drawing.Bitmap(captureBounds.Width, captureBounds.Height, Drawing.Imaging.PixelFormat.Format24bppRgb);
                using (var g = Drawing.Graphics.FromImage(frozen))
                    g.CopyFromScreen(captureBounds.Location, Drawing.Point.Empty, captureBounds.Size);
                if (area) {
                    // Cover the live applications AND the ink with this same opaque frame.
                    var data = frozen.LockBits(new Drawing.Rectangle(Drawing.Point.Empty, frozen.Size),
                        Drawing.Imaging.ImageLockMode.ReadOnly, frozen.PixelFormat);
                    try {
                        var pixels = BitmapSource.Create(data.Width, data.Height, 96, 96, PixelFormats.Bgr24,
                            null, data.Scan0, checked(data.Stride * data.Height), data.Stride);
                        pixels.Freeze();
                        guide.Background = new ImageBrush(pixels) { Stretch = Stretch.Fill };
                    } finally { frozen.UnlockBits(data); }
                    var bounds = Forms.Screen.FromPoint(Forms.Cursor.Position).WorkingArea;
                    var top = guide.PointFromScreen(new Point(bounds.Left + bounds.Width / 2, bounds.Top));
                    captureHint.Visibility = Visibility.Visible;
                    captureHint.Measure(new Size(Double.PositiveInfinity, Double.PositiveInfinity));
                    Canvas.SetTop(captureHint, top.Y + 16);
                    Canvas.SetLeft(captureHint, top.X - captureHint.DesiredSize.Width / 2);
                } else {
                    using (var image = frozen) {
                        frozen = null;
                        Deliver(image, target);
                    }
                }
            } catch (Exception error) { CaptureFailed(error); }
        };
        captureTimer.Start();
    }
    static void CheckSize(int width, int height, long maxPixels = 32000000) {
        if ((long)width * height > maxPixels)
            throw new InvalidOperationException("This image is too large. Choose a smaller image or capture a single display.");
    }
    void FinishArea(object sender, MouseButtonEventArgs e) {
        if (!anchor.HasValue || frozen == null) return;
        var box = new Rect(guide.PointToScreen(anchor.Value), guide.PointToScreen(e.GetPosition(guide)));
        guide.ReleaseMouseCapture();
        var crop = Drawing.Rectangle.Intersect(captureBounds, Drawing.Rectangle.FromLTRB(
            (int)box.Left, (int)box.Top, (int)box.Right, (int)box.Bottom));
        if (crop.Width < 3 || crop.Height < 3) { captureHint.Visibility = Visibility.Visible; return; }
        crop.Offset(-captureBounds.X, -captureBounds.Y);
        try {
            CheckSize(crop.Width, crop.Height);
            using (var image = frozen.Clone(crop, frozen.PixelFormat)) Deliver(image, captureTarget);
        } catch (Exception error) { CaptureFailed(error); }
    }
    void EndCapture() {
        if (captureTimer != null) { captureTimer.Stop(); captureTimer = null; }
        if (frozen != null) { frozen.Dispose(); frozen = null; }
        guide.Background = Brushes.Transparent;
        captureHint.Visibility = Visibility.Hidden;
        if (captureTarget != null && layer.IsVisible && !disposing) tools.Show();
        captureTarget = null;
    }
    void CaptureFailed(Exception error) {
        Select("Pointer");
        MessageBox.Show(error.Message, "Rillboard capture", MessageBoxButton.OK, MessageBoxImage.Warning);
    }
    void Deliver(Drawing.Bitmap image, string target) {
        Select("Pointer");
        switch (target) {
            case "File": SaveScreenCopy(image); break;
            case "Library":
                DesktopInkStore.SaveCapture(MediaPath("Capture " + DateTime.Now.ToString("yyyy-MM-dd HH-mm-ss") + ".png"), image);
                ShowLibrary();
                break;
            case "Ink":
                if (SwitchPage(store.Count + 1, new StrokeCollection(), image)) Select("Pen");
                break;
            case "Board":
            case "Page":
                using (var buffer = new MemoryStream()) {
                    image.Save(buffer, Drawing.Imaging.ImageFormat.Png);
                    if (buffer.Length > 24 * 1024 * 1024) throw new InvalidOperationException("Choose a smaller area to capture.");
                    addToBoard(new { type = "desktop-capture", newPage = target == "Page",
                        png = Convert.ToBase64String(buffer.GetBuffer(), 0, (int)buffer.Length) });
                }
                break;
        }
    }

    void RemoveBackground() {
        files.IsOpen = false;
        if (MessageBox.Show(tools, "Permanently remove the image from this Desktop page? Your handwriting will stay.",
            "Rillboard", MessageBoxButton.YesNo, MessageBoxImage.Question, MessageBoxResult.No) != MessageBoxResult.Yes) return;
        try {
            File.Delete(store.BackgroundFile);
            LoadPageImage();
        } catch (Exception error) { ShowFileError(error); }
    }
    void LoadPageImage() {
        pageImage.Source = null;
        bool exists = File.Exists(store.BackgroundFile);
        ButtonFor("RemoveBackground").Visibility = exists ? Visibility.Visible : Visibility.Collapsed;
        if (!exists) return;
        try {
            pageImage.Source = ReadImage(store.BackgroundFile, false);
            LayoutPageImage();
        } catch (Exception error) {
            MessageBox.Show("Could not load the page background. " + error.Message, "Rillboard");
        }
    }
    void LayoutPageImage() {
        if (pageImage.Source == null || !layer.IsVisible) return;
        var screen = sourceScreen.Bounds;
        var start = layer.PointFromScreen(new Point(screen.Left, screen.Top));
        var end = layer.PointFromScreen(new Point(screen.Right, screen.Bottom));
        pageImage.Margin = new Thickness(start.X, start.Y, 0, 0);
        pageImage.Width = end.X - start.X;
        pageImage.Height = end.Y - start.Y;
    }
}
