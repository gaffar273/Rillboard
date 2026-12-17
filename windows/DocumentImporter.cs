using System;
using System.Collections.Generic;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using System.Threading.Tasks;
using Windows.Data.Pdf;
using Windows.Foundation;
using Windows.Graphics.Imaging;
using Windows.Storage;
using Windows.Storage.Streams;

internal sealed class DocumentImporter {
    readonly List<object> pages = new List<object>();
    readonly int remaining;
    readonly CancellationToken cancel;
    readonly Action<int,int> progress;
    int encodedLength;

    internal DocumentImporter(int remaining, CancellationToken cancel, Action<int,int> progress) {
        this.remaining = remaining;
        this.cancel = cancel;
        this.progress = progress;
    }
    void BeginPage(int page, int count) {
        cancel.ThrowIfCancellationRequested();
        if (count > remaining) throw new InvalidDataException("This document has more pages than the board has room for.");
        progress(page, count);
    }
    void AddPage(double width, double height, byte[] jpeg) {
        cancel.ThrowIfCancellationRequested();
        var src = "data:image/jpeg;base64," + Convert.ToBase64String(jpeg);
        encodedLength += src.Length;
        if (encodedLength > 25 * 1024 * 1024) throw new InvalidDataException("The rendered pages exceed the drawing file limit. Import a shorter document.");
        pages.Add(new { width, height, src });
    }
    internal async Task<List<object>> Read(string file) {
        switch (Path.GetExtension(file).ToLowerInvariant()) {
            case ".pdf": await ReadPdf(file); break;
            case ".ppt": case ".pptx": await ReadPresentation(file); break;
            default: throw new InvalidDataException("Choose a PDF, PPT, or PPTX file.");
        }
        if (pages.Count == 0) throw new InvalidDataException("This document has no pages.");
        return pages;
    }

    // Adapt the WinRT contracts shipped with Windows directly, without a separate SDK installation.
    static Task<T> Complete<T>(IAsyncOperation<T> operation) {
        var done = new TaskCompletionSource<T>(TaskCreationOptions.RunContinuationsAsynchronously);
        operation.Completed = (result, status) => {
            try { done.SetResult(result.GetResults()); } catch (Exception e) { done.SetException(e); }
        };
        return done.Task;
    }
    static Task Complete(IAsyncAction operation) {
        var done = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        operation.Completed = (result, status) => {
            try { result.GetResults(); done.SetResult(true); } catch (Exception e) { done.SetException(e); }
        };
        return done.Task;
    }
    async Task ReadPdf(string path) {
        var file = await Complete(StorageFile.GetFileFromPathAsync(path)).ConfigureAwait(false);
        var document = await Complete(PdfDocument.LoadFromFileAsync(file)).ConfigureAwait(false);
        for (uint i = 0; i < document.PageCount; i++) {
            BeginPage((int)i + 1, (int)document.PageCount);
            using (var page = document.GetPage(i))
            using (var buffer = new InMemoryRandomAccessStream()) {
                var size = page.Size;
                var options = new PdfPageRenderOptions { BitmapEncoderId = BitmapEncoder.JpegEncoderId, IsIgnoringHighContrast = true };
                if (size.Width >= size.Height) options.DestinationWidth = 1800;
                else options.DestinationHeight = 1800;
                await Complete(page.RenderToStreamAsync(buffer, options)).ConfigureAwait(false);
                buffer.Seek(0);
                using (var reader = new DataReader(buffer)) {
                    var bytes = new byte[checked((int)buffer.Size)];
                    await Complete<uint>(reader.LoadAsync((uint)bytes.Length)).ConfigureAwait(false);
                    reader.ReadBytes(bytes);
                    AddPage(size.Width, size.Height, bytes);
                }
            }
        }
    }
    Task ReadPresentation(string path) {
        var done = new TaskCompletionSource<bool>(TaskCreationOptions.RunContinuationsAsynchronously);
        var worker = new Thread(delegate() {
            try { ExportSlides(path); done.SetResult(true); }
            catch (Exception e) { done.SetException(e); }
        });
        worker.IsBackground = true;
        worker.SetApartmentState(ApartmentState.STA);
        worker.Start();
        return done.Task;
    }
    static void Release(object value) {
        if (value != null && Marshal.IsComObject(value)) Marshal.ReleaseComObject(value);
    }
    void ExportSlides(string path) {
        var type = Type.GetTypeFromProgID("PowerPoint.Application");
        if (type == null) throw new InvalidOperationException("Install PowerPoint or WPS Presentation, or save the presentation as a PDF to import it.");
        string temp = Path.Combine(Path.GetTempPath(), Guid.NewGuid().ToString("N") + ".jpg");
        dynamic app = null, presentations = null, deck = null, setup = null, slides = null;
        try {
            app = Activator.CreateInstance(type);
            presentations = app.Presentations;
            int security = app.AutomationSecurity;
            try {
                app.AutomationSecurity = 3; // msoAutomationSecurityForceDisable
                deck = presentations.Open(path, -1, -1, 0); // Read-only, untitled copy, no window.
            } finally { app.AutomationSecurity = security; }
            setup = deck.PageSetup;
            double width = setup.SlideWidth, height = setup.SlideHeight;
            double scale = 1800 / Math.Max(width, height);
            slides = deck.Slides;
            int count = slides.Count;
            for (int i = 1; i <= count; i++) {
                BeginPage(i, count);
                dynamic slide = slides.Item(i);
                try {
                    slide.Export(temp, "JPG", Math.Max(1,(int)Math.Round(width*scale)), Math.Max(1,(int)Math.Round(height*scale)));
                    AddPage(width, height, File.ReadAllBytes(temp));
                    File.Delete(temp);
                } finally { Release((object)slide); }
            }
        } finally {
            try { if (deck != null) deck.Close(); }
            finally {
                Release((object)slides); Release((object)setup); Release((object)deck);
                Release((object)presentations); Release((object)app);
                if (File.Exists(temp)) File.Delete(temp);
            }
        }
    }
}
