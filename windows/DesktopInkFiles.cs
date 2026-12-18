using System;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Ink;
using System.Windows.Media;
using System.Windows.Threading;
using Microsoft.Win32;

internal sealed partial class DesktopInk {
    readonly DesktopInkStore store;
    readonly DispatcherTimer saveTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(350) };
    Popup files;
    Task pending;
    bool dirty;
    string saveError;
    // Native integration tests supply the destination inside their temporary profile.
    internal Func<FileDialog, bool?> InkDialog;

    void InitializeFiles() {
        InkDialog = dialog => dialog.ShowDialog(tools);
        files = (Popup)tools.FindName("FilesPanel");
        files.PlacementTarget = ButtonFor("Files");
        ButtonFor("Files").Click += delegate { ShowFiles(); };
        ButtonFor("RetrySave").Click += delegate { FlushInk(); };
        ButtonFor("NewPage").Click += delegate { SwitchPage(store.Count + 1, new StrokeCollection()); };
        ButtonFor("PrevPage").Click += delegate { SwitchPage(store.Current - 1, null); };
        ButtonFor("NextPage").Click += delegate { SwitchPage(store.Current + 1, null); };
        ButtonFor("RemoveBackground").Click += delegate { RemoveBackground(); };
        ButtonFor("SaveInk").Click += delegate { SaveCopy(false); };
        ButtonFor("SavePng").Click += delegate { SaveCopy(true); };
        ButtonFor("AreaPng").Click += delegate { BeginCapture(true, "File"); };
        ButtonFor("ScreenPng").Click += delegate { BeginCapture(false, "File"); };
        ButtonFor("LoadInk").Click += delegate { OpenCopy(); };
        ButtonFor("SendInk").Click += delegate {
            files.IsOpen = false;
            try { addToBoard(new { type = "desktop-ink", elements = DesktopInkStore.BoardStrokes(canvas.Strokes) }); }
            catch (Exception error) { ShowFileError(error); }
        };
        saveTimer.Tick += delegate {
            if (pending != null && !pending.IsCompleted) return;
            if (!FinishWrite()) { saveTimer.Stop(); return; }
            if (!dirty) { saveTimer.Stop(); return; }
            // Clone on the UI thread. Compression and disk I/O run on a single
            // writer so a slow older save can never replace a more recent one.
            if (canvas.IsStylusCaptureWithin || canvas.IsMouseCaptureWithin) return;
            var snapshot = canvas.Strokes.Clone();
            dirty = false;
            pending = Task.Run(() => store.Save(snapshot));
        };
        canvas.Strokes = store.Start();
        LoadPageImage();
        ResetHistory();
        UpdateFiles();
    }

    void ResetHistory() {
        editing = false;
        history.Clear();
        var previous = store.Previous();
        if (previous != null) history.Add(previous);
        history.Add(new StrokeCollection(canvas.Strokes));
        position = history.Count - 1;
        UpdateHistoryButtons();
    }

    void ScheduleSave() {
        dirty = true;
        saveError = null;
        if (!saveTimer.IsEnabled) saveTimer.Start();
        UpdateFiles();
    }
    bool FinishWrite() {
        if (pending == null) return true;
        var writer = pending;
        pending = null;
        try {
            writer.GetAwaiter().GetResult();
            saveError = null;
        } catch (Exception error) {
            dirty = true;
            saveError = error.Message;
        }
        UpdateFiles();
        return saveError == null;
    }
    bool FlushInk() {
        saveTimer.Stop();
        FinishWrite();
        if (!dirty) return true;
        try {
            store.Save(canvas.Strokes);
            dirty = false;
            saveError = null;
        } catch (Exception error) { saveError = error.Message; }
        UpdateFiles();
        return !dirty;
    }

    internal bool CanClose() {
        if (FlushInk()) return true;
        return MessageBox.Show("Your latest desktop ink could not be saved. " + saveError +
            "\n\nClose anyway and lose the unsaved changes? Choose No to save an ink file from the Page menu.",
            "Rillboard", MessageBoxButton.YesNo, MessageBoxImage.Warning, MessageBoxResult.No) == MessageBoxResult.Yes;
    }
    void UpdateFiles() {
        bool failed = saveError != null;
        bool saving = dirty || pending != null;
        var status = (TextBlock)tools.FindName("Status");
        status.Text = failed ? "Save failed" : saving ? "Saving…" : store.Unreadable ? "Read failed" : store.Recovered ? "Recovered" : "Saved";
        status.Visibility = failed || saving || store.Unreadable || store.Recovered ? Visibility.Visible : Visibility.Collapsed;
        status.Foreground = failed || store.Unreadable ? Brushes.Firebrick : saving ? Brushes.SlateGray : Brushes.SeaGreen;
        ((TextBlock)tools.FindName("PageLabel")).Text = "Page " + store.Current + "  ▸";
        string detail = failed ? saveError : saving ? "Saving…" : store.Unreadable ? "Could not load this page. The damaged file is preserved." :
            store.Recovered ? "Restored the backup" : "";
        ((TextBlock)tools.FindName("SaveDetails")).Text = "Page " + store.Current + " of " + store.Count +
            (detail.Length == 0 ? "" : "  ·  " + detail);
        ButtonFor("PrevPage").IsEnabled = store.Current > 1;
        ButtonFor("NextPage").IsEnabled = store.Current < store.Count;
        ButtonFor("RetrySave").Visibility = failed ? Visibility.Visible : Visibility.Collapsed;
        ButtonFor("SendInk").IsEnabled = ButtonFor("SavePng").IsEnabled =
            ButtonFor("SaveInk").IsEnabled = canvas.Strokes.Count > 0;
    }
    void ShowFiles() {
        ClosePanels();
        FlushInk();
        files.IsOpen = true;
    }
    bool SwitchPage(int number, StrokeCollection newPage, System.Drawing.Bitmap background = null) {
        if (!FlushInk()) { ShowFiles(); return false; }
        try {
            var strokes = store.Switch(number, newPage, background);
            LoadPageImage();
            canvas.Strokes.StrokesChanged -= Record;
            canvas.Strokes = strokes;
            canvas.Strokes.StrokesChanged += Record;
            ResetHistory();
            if (pageImage.Source != null && mode == "Pointer") Select("Pen");
            UpdateFiles();
            files.IsOpen = false;
            return true;
        } catch (Exception error) { ShowFileError(error); return false; }
    }
    void ShowFileError(Exception error) {
        files.IsOpen = false;
        MessageBox.Show(tools, error.Message, "Desktop ink", MessageBoxButton.OK, MessageBoxImage.Warning);
    }
    const string InkFilter = "Editable ink (*.isf)|*.isf";
    void SaveScreenCopy(System.Drawing.Bitmap picture) {
        tools.Show();
        var dialog = new SaveFileDialog {
            Title = "Save annotated capture", Filter = "PNG image (*.png)|*.png",
            FileName = "Rillboard " + DateTime.Now.ToString("yyyy-MM-dd HH-mm-ss"), AddExtension = true, OverwritePrompt = true
        };
        if (InkDialog(dialog) == true) DesktopInkStore.SaveCapture(dialog.FileName, picture);
    }
    void SaveCopy(bool png) {
        files.IsOpen = false;
        string tool = mode;
        Select("Pointer");
        try {
            var dialog = new SaveFileDialog {
                Title = png ? "Export handwriting" : "Save editable ink",
                Filter = png ? "Transparent PNG (*.png)|*.png" : InkFilter,
                FileName = "Desktop ink " + store.Current, AddExtension = true, OverwritePrompt = true
            };
            if (InkDialog(dialog) != true) return;
            if (png) DesktopInkStore.ExportPng(dialog.FileName, canvas.Strokes);
            else DesktopInkStore.Write(dialog.FileName, canvas.Strokes, false);
        } catch (Exception error) { ShowFileError(error); }
        finally { if (layer.IsVisible) Select(tool); }
    }
    void OpenCopy() {
        files.IsOpen = false;
        string tool = mode;
        Select("Pointer");
        try {
            var dialog = new OpenFileDialog { Title = "Open ink as a new page", Filter = InkFilter, CheckFileExists = true };
            if (InkDialog(dialog) == true) SwitchPage(store.Count + 1, DesktopInkStore.Read(dialog.FileName));
        } catch (Exception error) { ShowFileError(error); }
        finally { if (layer.IsVisible) Select(tool); }
    }
}
