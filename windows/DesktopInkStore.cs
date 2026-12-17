using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Windows.Ink;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows;

// ISF autosaves contain strokes only. An explicitly captured or imported
// page background is a separate PNG, independent of the media library.
internal sealed class DesktopInkStore {
    readonly string folder;
    string IndexFile { get { return Path.Combine(folder, "current.txt"); } }
    internal int Current { get; private set; }
    internal int Count { get; private set; }
    internal bool Recovered { get; private set; }
    internal bool Unreadable { get; private set; }

    internal DesktopInkStore(string profile) {
        folder = Path.Combine(profile, "DesktopInk");
        Current = Count = 1;
    }
    string Page(int number) { return Path.Combine(folder, "page-" + number.ToString("D6") + ".isf"); }

    internal StrokeCollection Start() {
        Directory.CreateDirectory(folder);
        foreach (string file in Directory.EnumerateFiles(folder, "page-*.isf*")) {
            var name = Path.GetFileName(file);
            int id;
            if (name.Length >= 15 && Int32.TryParse(name.Substring(5,6), out id) &&
                (file == Page(id) || file == Page(id) + ".bak")) Count = Math.Max(Count, id);
        }
        int page;
        if (!File.Exists(IndexFile) || !Int32.TryParse(File.ReadAllText(IndexFile), out page) ||
            page < 1 || page > Count) page = Count;
        Current = page;
        return Load(page);
    }
    StrokeCollection Load(int page) {
        string file = Page(page);
        Recovered = false;
        Unreadable = false;
        if (!File.Exists(file) && !File.Exists(file + ".bak")) return new StrokeCollection();
        try { return Read(file); }
        catch (Exception) {
            try {
                var previous = Read(file + ".bak");
                Recovered = true;
                return previous;
            } catch (Exception) {
                // Don't strand all the other pages behind one damaged file.
                // Preserve the originals before writing any replacement.
                Unreadable = true;
                return new StrokeCollection();
            }
        }
    }
    internal string BackgroundFile { get { return Path.ChangeExtension(Page(Current), ".png"); } }
    internal StrokeCollection Switch(int page, StrokeCollection newPage, System.Drawing.Bitmap background = null) {
        if (page < 1 || page > Count + 1) throw new ArgumentOutOfRangeException("page");
        bool create = page == Count + 1;
        if (create) {
            if (page > 999999 || newPage == null) throw new InvalidOperationException("Cannot create another ink page.");
            Write(Page(page), newPage, false);
            if (background != null) {
                try { SaveCapture(Path.ChangeExtension(Page(page), ".png"), background); }
                catch { File.Delete(Page(page)); throw; }
            }
            Count++;
        }
        bool recovered = Recovered, unreadable = Unreadable;
        try {
            var strokes = create ? newPage : Load(page);
            WriteFile(IndexFile, false, stream => {
                byte[] value = Encoding.ASCII.GetBytes(page.ToString());
                stream.Write(value, 0, value.Length);
            });
            Current = page;
            if (create) Recovered = Unreadable = false;
            return strokes;
        } catch { Recovered = recovered; Unreadable = unreadable; throw; }
    }

    internal static StrokeCollection Read(string path) {
        using (var input = File.OpenRead(path)) {
            if (input.Length == 0 || input.Length > 64 * 1024 * 1024)
                throw new InvalidDataException("Choose an ink file between 1 byte and 64 MB.");
            return new StrokeCollection(input);
        }
    }

    internal StrokeCollection Previous() {
        string backup = Page(Current) + ".bak";
        if (Recovered || !File.Exists(backup)) return null;
        try { return Read(backup); }
        catch (Exception) { return null; }
    }
    internal void Save(StrokeCollection strokes) {
        if (Unreadable) {
            string file = Page(Current);
            if (File.Exists(file)) File.Copy(file, file + ".damaged-" + Guid.NewGuid().ToString("N"));
            Unreadable = false;
            Recovered = true;
        }
        // When recovering, keep the good backup until the new file is in place.
        Write(Page(Current), strokes, !Recovered);
        Recovered = false;
    }
    internal static void Write(string path, StrokeCollection strokes, bool backup) {
        WriteFile(path, backup, stream => {
            strokes.Save(stream, true);
            if (stream.Length > 64 * 1024 * 1024)
                throw new InvalidDataException("This page exceeds 64 MB. Export it as PNG or split your writing across pages.");
        });
    }
    static void WriteFile(string path, bool backup, Action<Stream> encode) {
        string temp = path + "." + Guid.NewGuid().ToString("N") + ".tmp";
        try {
            using (var stream = new FileStream(temp, FileMode.CreateNew, FileAccess.Write, FileShare.None)) {
                encode(stream);
                stream.Flush(true);
            }
            if (File.Exists(path)) File.Replace(temp, path, backup ? path + ".bak" : null);
            else File.Move(temp, path);
        } finally { if (File.Exists(temp)) File.Delete(temp); }
    }

    internal static void ExportPng(string path, StrokeCollection strokes) {
        if (strokes.Count == 0) throw new InvalidOperationException("Write something first.");
        Rect box = strokes.GetBounds();
        box.Inflate(12,12);
        double scale = Math.Min(2, 4096 / Math.Max(box.Width, box.Height));
        var image = new RenderTargetBitmap((int)Math.Ceiling(box.Width * scale),
            (int)Math.Ceiling(box.Height * scale), 96 * scale, 96 * scale, PixelFormats.Pbgra32);
        var visual = new DrawingVisual();
        using (var dc = visual.RenderOpen()) {
            dc.PushTransform(new TranslateTransform(-box.X,-box.Y));
            strokes.Draw(dc);
            dc.Pop();
        }
        image.Render(visual);
        var encoder = new PngBitmapEncoder();
        encoder.Frames.Add(BitmapFrame.Create(image));
        WriteFile(path, false, stream => encoder.Save(stream));
    }
    internal static void SaveCapture(string path, System.Drawing.Bitmap picture) {
        WriteFile(path, false, stream => picture.Save(stream, System.Drawing.Imaging.ImageFormat.Png));
    }

    // Convert to ordinary board strokes, with coordinates relative to each
    // stroke. Split unusually long strokes at the board's per-object limit.
    internal static List<object> BoardStrokes(StrokeCollection strokes) {
        var result = new List<object>();
        int total = 0;
        foreach (var stroke in strokes) {
            var attr = stroke.DrawingAttributes;
            var samples = stroke.StylusPoints;
            total += samples.Count;
            if (total > 250000) throw new InvalidOperationException("Too much ink for one board transfer. Save an ink file or export a PNG.");
            for (int start = 0; start < samples.Count; start += 11999) {
                if (result.Count >= 2000) throw new InvalidOperationException("This page exceeds the board's 2,000 object limit.");
                var origin = samples[start];
                var points = new List<double[]>();
                int end = Math.Min(start + 12000, samples.Count);
                for (int i = start; i < end; i++) {
                    var p = samples[i];
                    double x = Math.Round(p.X - origin.X, 2), y = Math.Round(p.Y - origin.Y, 2);
                    points.Add(attr.IgnorePressure ? new[] { x,y } : new[] { x,y,Math.Round(p.PressureFactor,3) });
                }
                result.Add(new {
                    type = "pencil", x = origin.X, y = origin.Y, points,
                    stroke = String.Format("#{0:X2}{1:X2}{2:X2}", attr.Color.R, attr.Color.G, attr.Color.B),
                    strokeWidth = attr.Height, penStyle = attr.IsHighlighter ? "highlighter" : "pen",
                    opacity = attr.IsHighlighter ? 45 : 100, rough = 0, keepInkColor = true
                });
                if (end == samples.Count) break;
            }
        }
        return result;
    }
}
