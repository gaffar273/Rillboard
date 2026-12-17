using System;
using System.Drawing;
using System.Windows.Forms;

// A local presentation window on a separate, extended display. Read the source
// monitor only while the user explicitly has live desktop sharing selected.
internal sealed class DesktopProjection : Form {
    readonly Timer refresh = new Timer { Interval = 66 };
    readonly Rectangle source;
    readonly PictureBox picture = new PictureBox { Dock = DockStyle.Fill, SizeMode = PictureBoxSizeMode.Zoom };
    Bitmap frame;
    protected override bool ShowWithoutActivation { get { return true; } }

    internal DesktopProjection(Rectangle desktop, Rectangle projector) {
        if (desktop.IntersectsWith(projector)) throw new ArgumentException("Choose a separate extended display.");
        Text = "Rillboard projection";
        source = desktop;
        FormBorderStyle = FormBorderStyle.None;
        ShowInTaskbar = false;
        StartPosition = FormStartPosition.Manual;
        Bounds = projector;
        BackColor = Color.Black;
        TopMost = true;
        Controls.Add(picture);
        refresh.Tick += delegate { RefreshDesktop(); };
    }

    internal void ShowBoard(Bitmap board) {
        refresh.Stop();
        picture.Image = board;
    }
    internal void ShowDesktop() {
        if (frame == null) frame = new Bitmap(source.Width, source.Height);
        refresh.Start();
        RefreshDesktop();
    }
    void RefreshDesktop() {
        try {
            using (var g = Graphics.FromImage(frame)) g.CopyFromScreen(source.Location, Point.Empty, source.Size);
            picture.Image = frame;
            picture.Invalidate();
        } catch (System.ComponentModel.Win32Exception) {
            // Never leave a stale private frame displayed after a display change.
            Close();
        }
    }
    protected override void Dispose(bool disposing) {
        if (disposing) {
            refresh.Dispose();
            if (frame != null) { frame.Dispose(); frame = null; }
        }
        base.Dispose(disposing);
    }
}
