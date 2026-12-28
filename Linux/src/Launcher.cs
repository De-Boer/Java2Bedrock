using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Threading;
using System.Windows.Forms;

// The single-file Java2Bedrock.exe: it carries the whole app inside itself, unpacks it once and starts it.
// Built by build.bat with the C# compiler that comes with Windows.
static class Launcher
{
    [STAThread]
    static int Main()
    {
        try
        {
            string root = Path.Combine(Environment.GetEnvironmentVariable("LOCALAPPDATA"), "Java2Bedrock", "program");
            // Every build gets a new id, so a newer .exe unpacks into its own folder.
            string version = Assembly.GetExecutingAssembly().ManifestModule.ModuleVersionId.ToString("N");
            string folder = Path.Combine(root, version);
            string app = Path.Combine(folder, "Java2Bedrock", "Java2Bedrock.exe");
            if (!File.Exists(app))
            {
                Unpack(root, folder, app);
                RemoveOldVersions(root, folder);
            }
            Process.Start(new ProcessStartInfo(app) { UseShellExecute = false });
            return 0;
        }
        catch (Exception e)
        {
            MessageBox.Show("Java2Bedrock could not start:\n\n" + e.Message, "Java2Bedrock",
                    MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }

    // Unpacking takes a few seconds, so show that something is happening.
    static void Unpack(string root, string folder, string app)
    {
        Application.EnableVisualStyles();
        Form window = new Form
        {
            Text = "Java2Bedrock",
            ClientSize = new Size(320, 70),
            FormBorderStyle = FormBorderStyle.FixedDialog,
            ControlBox = false,
            StartPosition = FormStartPosition.CenterScreen
        };
        window.Controls.Add(new Label
        {
            Text = "Preparing Java2Bedrock for first use...",
            Dock = DockStyle.Fill,
            TextAlign = ContentAlignment.MiddleCenter
        });
        Exception failure = null;
        window.Shown += delegate
        {
            ThreadPool.QueueUserWorkItem(delegate
            {
                try { Extract(root, folder, app); }
                catch (Exception e) { failure = e; }
                window.BeginInvoke(new MethodInvoker(window.Close));
            });
        };
        Application.Run(window);
        if (failure != null) throw failure;
    }

    static void Extract(string root, string folder, string app)
    {
        // Unpack next to the target and rename at the end, so a half-finished copy is never started.
        string temp = Path.Combine(root, "unpacking-" + Guid.NewGuid().ToString("N"));
        using (Stream payload = Assembly.GetExecutingAssembly().GetManifestResourceStream("payload.zip"))
        using (ZipArchive zip = new ZipArchive(payload))
        {
            zip.ExtractToDirectory(temp);
        }
        for (int attempt = 1; ; attempt++)
        {
            try
            {
                if (File.Exists(app)) Directory.Delete(temp, true); // another copy of this .exe was faster
                else
                {
                    if (Directory.Exists(folder)) Directory.Delete(folder, true); // damaged
                    Directory.Move(temp, folder);
                }
                return;
            }
            catch (Exception)
            {
                // Virus scanners like to hold on to freshly written files for a moment.
                if (attempt == 20) throw;
                Thread.Sleep(500);
            }
        }
    }

    static void RemoveOldVersions(string root, string keep)
    {
        foreach (string old in Directory.GetDirectories(root))
        {
            if (string.Equals(old, keep, StringComparison.OrdinalIgnoreCase)) continue;
            try
            {
                // Renaming fails while that version is still running, and then it is left alone.
                string gone = old + "-old";
                Directory.Move(old, gone);
                Directory.Delete(gone, true);
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
        }
    }
}
