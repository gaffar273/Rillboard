using System;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Microsoft.Win32;
using Drawing = System.Drawing;

internal sealed partial class DesktopInk {
    const string Pictures = "*.png;*.jpg;*.jpeg;*.bmp;*.gif";
    const string Media = Pictures + ";*.mp4;*.m4v;*.mov;*.avi;*.webm;*.mkv;*.wmv;*.mp3;*.wav;*.m4a;*.ogg;*.wma;*.flac";
    const int Batch = 12;
    string mediaFolder;
    int offset;
    Popup library;

    static bool Accepts(string path, string filter) {
        return filter.Split(';').Contains("*" + Path.GetExtension(path), StringComparer.OrdinalIgnoreCase);
    }
    void InitializeMedia(string profile) {
        mediaFolder = Path.Combine(profile, "DesktopMedia");
        library = (Popup)tools.FindName("LibraryPanel");
        library.PlacementTarget = ButtonFor("Library");
        library.Opened += delegate { ButtonFor("Library").Tag = "selected"; };
        library.Closed += delegate { ButtonFor("Library").Tag = null; };
        ButtonFor("Library").Click += delegate {
            if (library.IsOpen) library.IsOpen = false;
            else ShowLibrary();
        };
        ButtonFor("CloseLibrary").Click += delegate { library.IsOpen = false; };
        ButtonFor("MediaPrev").Click += delegate { ShowLibrary(offset - Batch); };
        ButtonFor("MediaNext").Click += delegate { ShowLibrary(offset + Batch); };
        ButtonFor("ImportMedia").Click += delegate {
            library.IsOpen = false;
            var dialog = new OpenFileDialog { Title = "Import media", Filter = "Media files|" + Media, Multiselect = true };
            if (InkDialog(dialog) == true) ImportMedia(dialog.FileNames);
            else ShowLibrary(offset);
        };
        // Cursor passes through the layered window, so other applications
        // receive ordinary file drops. Drawing tools accept a new ink page.
        EnableDrop((Border)tools.FindName("MediaDrop"), "Library");
        EnableDrop(ButtonFor("Library"), "Library");
        EnableDrop(ButtonFor("Board"), "Board");
        EnableDrop(layer, "Ink");
    }
    void EnableDrop(UIElement control, string target) {
        control.AllowDrop = true;
        DragEventHandler handle = delegate(object sender, DragEventArgs e) {
            e.Handled = true;
            e.Effects = DragDropEffects.None;
            if (captureTarget != null || (e.AllowedEffects & DragDropEffects.Copy) == 0) return;
            var files = e.Data.GetData(DataFormats.FileDrop) as string[];
            if (files == null || files.Length == 0) return;
            bool toLibrary = target == "Library";
            if (toLibrary ? !files.Any(file => Accepts(file, Media)) :
                    files.Length != 1 || !Accepts(files[0], Pictures)) return;
            e.Effects = DragDropEffects.Copy;
            if (e.RoutedEvent != DragDrop.PreviewDropEvent) return;
            if (toLibrary) ImportMedia(files);
            else InsertMedia(files[0], target);
        };
        control.PreviewDragEnter += handle;
        control.PreviewDragOver += handle;
        control.PreviewDrop += handle;
    }
    string MediaPath(string name) {
        Directory.CreateDirectory(mediaFolder);
        string path = Path.Combine(mediaFolder, Path.GetFileName(name));
        for (int i = 2; File.Exists(path); i++)
            path = Path.Combine(mediaFolder, Path.GetFileNameWithoutExtension(name) + " (" + i + ")" + Path.GetExtension(name));
        return path;
    }
    void ImportMedia(string[] paths) {
        int skipped = 0;
        string reason = null;
        foreach (string path in paths) {
            try {
                if (!Accepts(path, Media) || !File.Exists(path)) { skipped++; continue; }
                if (String.Equals(Path.GetDirectoryName(path), mediaFolder, StringComparison.OrdinalIgnoreCase)) continue;
                if (Accepts(path, Pictures)) ReadImage(path, true);
                var copy = MediaPath(path);
                File.Copy(path, copy);
                File.SetAttributes(copy, FileAttributes.Normal);
                File.SetLastWriteTimeUtc(copy, DateTime.UtcNow);
            } catch (Exception error) { skipped++; reason = error.Message; }
        }
        ShowLibrary();
        if (skipped > 0) MessageBox.Show(tools, "Skipped " + skipped + " file(s). " +
            (reason ?? "Choose supported images, videos or audio."), "Rillboard media library");
    }

    // Decode thumbnails on demand, and release the file before it can be dragged or removed.
    static BitmapSource ReadImage(string path, bool thumbnail) {
        using (var stream = File.OpenRead(path)) {
            var frame = BitmapFrame.Create(stream, BitmapCreateOptions.DelayCreation, BitmapCacheOption.None);
            CheckSize(frame.PixelWidth, frame.PixelHeight);
            stream.Position = 0;
            var image = new BitmapImage();
            image.BeginInit();
            image.StreamSource = stream;
            image.CacheOption = BitmapCacheOption.OnLoad;
            if (thumbnail && Math.Max(frame.PixelWidth, frame.PixelHeight) > 160) {
                if (frame.PixelWidth >= frame.PixelHeight) image.DecodePixelWidth = 160;
                else image.DecodePixelHeight = 160;
            }
            image.EndInit();
            image.Freeze();
            return image;
        }
    }
    void InsertMedia(string path, string target) {
        try {
            if (new FileInfo(path).Length > 128L * 1024 * 1024) throw new IOException("Choose an image under 128 MB.");
            using (var image = new Drawing.Bitmap(path)) {
                CheckSize(image.Width, image.Height);
                // Detach from the input, including indexed GIF palettes and file locks.
                using (var copy = new Drawing.Bitmap(image)) {
                    ClosePanels();
                    Deliver(copy, target);
                }
            }
        } catch (Exception error) { ShowFileError(error); }
    }
    void ShowLibrary(int first = 0) {
        try {
            files.IsOpen = options.IsOpen = destinations.IsOpen = false;
            Directory.CreateDirectory(mediaFolder);
            var items = new DirectoryInfo(mediaFolder).EnumerateFiles()
                .Where(f => Accepts(f.Name, Media)).OrderByDescending(f => f.LastWriteTimeUtc).ThenBy(f => f.Name).ToList();
            offset = Math.Max(0, Math.Min(first, (items.Count - 1) / Batch * Batch));
            var list = (StackPanel)tools.FindName("MediaItems");
            list.Children.Clear();
            foreach (var item in items.Skip(offset).Take(Batch)) list.Children.Add(MediaRow(item));
            ((TextBlock)tools.FindName("EmptyMedia")).Visibility = items.Count == 0 ? Visibility.Visible : Visibility.Collapsed;
            ((TextBlock)tools.FindName("MediaCount")).Text = items.Count == 0 ? "Saved on this device" :
                (offset + 1) + "–" + (offset + list.Children.Count) + " of " + items.Count;
            ButtonFor("MediaPrev").IsEnabled = offset > 0;
            ButtonFor("MediaNext").IsEnabled = offset + Batch < items.Count;
            var scroll = (ScrollViewer)tools.FindName("MediaScroll");
            scroll.MaxHeight = Math.Max(90, Math.Min(320, SystemParameters.WorkArea.Height - 185));
            scroll.ScrollToTop();
            library.IsOpen = true;
        } catch (Exception error) { ShowFileError(error); }
    }
    static Button MediaAction(string label, string hint, Action action) {
        var button = new Button { Content = label, ToolTip = hint, Height = 27, Padding = new Thickness(4,0,4,0) };
        button.Click += delegate { action(); };
        return button;
    }
    FrameworkElement MediaRow(FileInfo item) {
        string path = item.FullName;
        var row = new DockPanel { Margin = new Thickness(1,2,1,2), Background = Brushes.White };
        var tile = new Border { Width = 78, Height = 60, Cursor = Cursors.Hand, Background = Brushes.AliceBlue,
            Margin = new Thickness(5), ToolTip = "Drag " + item.Name };
        bool picture = Accepts(path, Pictures);
        if (picture) {
            try { tile.Child = new Image { Source = ReadImage(path, true), Stretch = Stretch.Uniform }; }
            catch (Exception) { picture = false; }
        }
        if (!picture) tile.Child = new TextBlock { Text = item.Extension.TrimStart('.').ToUpperInvariant(),
            Foreground = Brushes.SteelBlue, FontSize = 14, HorizontalAlignment = HorizontalAlignment.Center,
            VerticalAlignment = VerticalAlignment.Center };
        row.Children.Add(tile);
        var info = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(2,0,4,0) };
        row.Children.Add(info);
        info.Children.Add(new TextBlock { Text = item.Name, ToolTip = item.Name, TextTrimming = TextTrimming.CharacterEllipsis,
            Margin = new Thickness(3,0,0,4), Foreground = Brushes.MidnightBlue });
        var actions = new UniformGrid { Rows = 1 };
        info.Children.Add(actions);
        if (picture) {
            actions.Children.Add(MediaAction("Board", "Add image to board", () => InsertMedia(path, "Board")));
            actions.Children.Add(MediaAction("Page", "New board page", () => InsertMedia(path, "Page")));
            actions.Children.Add(MediaAction("Ink", "New Desktop ink page", () => InsertMedia(path, "Ink")));
        } else {
            actions.Children.Add(new TextBlock { Text = "Drag to an app", Foreground = Brushes.SlateGray, VerticalAlignment = VerticalAlignment.Center });
        }
        actions.Children.Add(MediaAction(picture ? "×" : "Remove", "Remove from library", delegate {
            library.IsOpen = false;
            if (MessageBox.Show(tools, "Remove “" + item.Name + "” from the library?", "Rillboard",
                    MessageBoxButton.YesNo, MessageBoxImage.Question, MessageBoxResult.No) == MessageBoxResult.Yes) {
                try { File.Delete(path); } catch (Exception error) { ShowFileError(error); }
            }
            ShowLibrary(offset);
        }));
        Point? start = null;
        tile.MouseLeftButtonDown += delegate(object sender, MouseButtonEventArgs e) {
            if (tile.CaptureMouse()) start = e.GetPosition(tile);
        };
        tile.MouseLeftButtonUp += delegate { tile.ReleaseMouseCapture(); };
        tile.LostMouseCapture += delegate { start = null; };
        tile.MouseMove += delegate(object sender, MouseEventArgs e) {
            if (!start.HasValue || e.LeftButton != MouseButtonState.Pressed) return;
            var delta = e.GetPosition(tile) - start.Value;
            if (Math.Abs(delta.X) < SystemParameters.MinimumHorizontalDragDistance &&
                Math.Abs(delta.Y) < SystemParameters.MinimumVerticalDragDistance) return;
            tile.ReleaseMouseCapture();
            try { DragDrop.DoDragDrop(tile, new DataObject(DataFormats.FileDrop, new[] { path }), DragDropEffects.Copy); }
            catch (Exception error) { ShowFileError(error); }
        };
        return row;
    }
}
