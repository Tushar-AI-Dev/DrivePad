using System.IO;
using System.Windows;
using System.Windows.Threading;
using DrivePad.WinApp.Views;

namespace DrivePad.WinApp;

public partial class App : Application
{
    private bool _smokeTestMode;

    protected override void OnStartup(StartupEventArgs e)
    {
        base.OnStartup(e);

        _smokeTestMode = e.Args.Any(a => string.Equals(a, "--smoke-test", StringComparison.OrdinalIgnoreCase));

        DispatcherUnhandledException += OnDispatcherUnhandledException;
        AppDomain.CurrentDomain.UnhandledException += OnDomainUnhandledException;
        TaskScheduler.UnobservedTaskException += OnUnobservedTaskException;

        try
        {
            var window = new MainWindow(_smokeTestMode);
            MainWindow = window;
            window.Show();
        }
        catch (Exception ex)
        {
            ReportFatalError("Startup failed", ex);
            Shutdown(1);
        }
    }

    private void OnDispatcherUnhandledException(object sender, DispatcherUnhandledExceptionEventArgs e)
    {
        e.Handled = true;
        ReportFatalError("UI Error", e.Exception);
        if (_smokeTestMode)
        {
            Environment.Exit(1);
        }
    }

    private void OnDomainUnhandledException(object sender, UnhandledExceptionEventArgs e)
    {
        if (e.ExceptionObject is Exception ex)
        {
            ReportFatalError("Fatal Error", ex);
        }
    }

    private void OnUnobservedTaskException(object? sender, UnobservedTaskExceptionEventArgs e)
    {
        WriteCrashLog("Unobserved Task Exception", e.Exception);
        e.SetObserved();
    }

    private void ReportFatalError(string title, Exception ex)
    {
        string logPath = WriteCrashLog(title, ex);
        if (_smokeTestMode)
        {
            Console.Error.WriteLine($"{title}: {ex}");
            return;
        }

        try
        {
            MessageBox.Show(
                $"DrivePad Companion encountered an error:\n\n{ex.Message}\n\nDetails saved to:\n{logPath}",
                $"DrivePad - {title}",
                MessageBoxButton.OK,
                MessageBoxImage.Error);
        }
        catch
        {
            // Ignore MessageBox failure
        }
    }

    private static string WriteCrashLog(string context, Exception ex)
    {
        try
        {
            string dir = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "DrivePad");
            Directory.CreateDirectory(dir);
            string path = Path.Combine(dir, "crash.log");
            File.AppendAllText(path, $"[{DateTimeOffset.Now:O}] {context}:\n{ex}\n\n");
            return path;
        }
        catch
        {
            return "crash.log";
        }
    }
}
