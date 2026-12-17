using System;
using System.IO;
using System.Reflection;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Ink;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;

// Exercise the shipped WPF canvas and autosave timers without showing an
// overlay, capturing the desktop or injecting any system mouse events.
static class InkStorageCheck {
    const BindingFlags Instance = BindingFlags.NonPublic | BindingFlags.Instance;
    static readonly Type Type = typeof(IWebView).Assembly.GetType("DesktopInk");
    static object ink;
    static Window tools;
    static StrokeCollection strokes { get { return ((InkCanvas)Type.GetField("canvas",Instance).GetValue(ink)).Strokes; } }
    static string Status { get { return ((TextBlock)tools.FindName("Status")).Text; } }

    static void Start(string profile) {
        ink = Activator.CreateInstance(Type, Instance, null,
            new object[]{profile, new Action(delegate{}), new Action<object>(delegate{})},null);
        tools = (Window)Type.GetField("tools",Instance).GetValue(ink);
    }
    static void FlushAndClose() {
        Check((bool)Type.GetMethod("CanClose",Instance).Invoke(ink,null), "Final save succeeded");
        Type.GetMethod("Close",Instance).Invoke(ink,null);
    }
    static void Press(string name) {
        var button = (Button)tools.FindName(name);
        if (!button.IsEnabled) throw new InvalidOperationException("Disabled button " + name);
        button.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
    }
    static void WaitForSave() {
        var frame = new DispatcherFrame();
        var timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(50) };
        int ticks = 0;
        timer.Tick += delegate { if (Status != "Saving…" || ++ticks == 80) frame.Continue = false; };
        timer.Start();
        Dispatcher.PushFrame(frame);
        timer.Stop();
    }
    static void Check(bool value, string description) {
        if (!value) throw new Exception(description + " (" + Status + ")");
        Console.WriteLine("PASS " + description);
    }
    static Stroke Sample(int y) {
        var points = new StylusPointCollection();
        for (int i=0; i<50; i++) points.Add(new StylusPoint(100+i, y, 0.1f + i/65f));
        var stroke = new Stroke(points);
        stroke.DrawingAttributes.Color = Colors.Blue;
        return stroke;
    }
    internal static void Run(string root) {
        string profile = Path.Combine(root,"isolated"), folder = Path.Combine(profile,"DesktopInk");
        string file = Path.Combine(folder,"page-000001.isf");
        Start(profile);
        strokes.Add(Sample(50));
        WaitForSave();
        Check(Status=="Saved" && File.Exists(file), "Idle timer saved the first page");
        using (var locked = File.Open(file,FileMode.Open,FileAccess.Read,FileShare.Read)) {
            strokes.Add(Sample(100));
            WaitForSave();
            Check(Status=="Save failed" && strokes.Count==2, "Write failure is visible and ink stays editable");
            Check(new StrokeCollection(locked).Count==1, "Earlier file remains valid after failed replacement");
        }
        Press("RetrySave");
        Check(Status=="Saved", "Retry succeeds after releasing the file lock");
        Press("NewPage");
        Check(strokes.Count==0, "New page starts blank");
        strokes.Add(Sample(200));
        strokes.Add(Sample(230));
        Press("Undo");
        FlushAndClose();
        Start(profile);
        Check(strokes.Count==1 && Math.Abs(strokes[0].StylusPoints[0].Y-200)<1, "Close flushes undo and reopens the correct page");
        Press("PrevPage");
        Check(strokes.Count==2 && strokes[0].DrawingAttributes.Color==Colors.Blue &&
            strokes[0].StylusPoints[0].PressureFactor<0.2 && strokes[0].StylusPoints[49].PressureFactor>0.8,
            "Pen color and synthetic pressure samples round-trip");
        Press("Clear");
        FlushAndClose();
        Start(profile);
        Check(strokes.Count==0,"Cleared page stays blank");
        Press("Undo");
        Check(strokes.Count==2,"Previous save is undoable after restart");
        WaitForSave();
        Press("Clear");
        FlushAndClose();
        File.WriteAllText(file,"damaged");
        Start(profile);
        Check(Status=="Recovered" && strokes.Count==2,"Unreadable active file restores its backup");
        strokes.Add(Sample(140));
        FlushAndClose();
        Start(profile);
        Check(strokes.Count==3,"Recovered ink remains editable and saves again");
        FlushAndClose();
        File.WriteAllText(file,"damaged");
        File.WriteAllText(file+".bak","damaged backup");
        Start(profile);
        Check(Status=="Read failed","Damage to both copies is visible");
        Press("NextPage");
        Check(strokes.Count==1,"Another page is accessible even when both copies fail");
        FlushAndClose();
        Check(Directory.GetFiles(folder,"*.tmp").Length==0,"No temporary files left after recovery");
    }
}
