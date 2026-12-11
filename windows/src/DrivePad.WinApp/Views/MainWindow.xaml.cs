using System.ComponentModel;
using System.Windows;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using DrivePad.WinApp.ViewModels;

namespace DrivePad.WinApp.Views;

public partial class MainWindow : Window
{
    private readonly MainViewModel _viewModel;
    private readonly bool _smokeTestMode;

    public MainWindow() : this(smokeTestMode: false)
    {
    }

    public MainWindow(bool smokeTestMode)
    {
        _smokeTestMode = smokeTestMode;
        InitializeComponent();
        TryLoadWindowIcon();

        _viewModel = new MainViewModel(Dispatcher);
        DataContext = _viewModel;

        if (_smokeTestMode)
        {
            ShowInTaskbar = false;
            Opacity = 0;
        }

        Loaded += OnWindowLoaded;
        Closing += OnWindowClosing;
    }

    private void TryLoadWindowIcon()
    {
        try
        {
            var uri = new Uri("pack://application:,,,/Assets/DrivePadLogo.png", UriKind.Absolute);
            Icon = BitmapFrame.Create(uri);
        }
        catch
        {
            // Keep default window icon if resource decode fails
        }
    }

    private async void OnWindowLoaded(object sender, RoutedEventArgs e)
    {
        try
        {
            await _viewModel.InitializeAsync();
            if (_smokeTestMode)
            {
                foreach (CompanionTab tab in Enum.GetValues<CompanionTab>())
                {
                    _viewModel.SelectedTab = tab;
                    await Dispatcher.InvokeAsync(() => { }, DispatcherPriority.ApplicationIdle);
                }
                Close();
                Application.Current.Shutdown(0);
            }
        }
        catch (Exception ex)
        {
            if (_smokeTestMode)
            {
                Console.Error.WriteLine($"Smoke test failed: {ex}");
                Application.Current.Shutdown(1);
            }
            else
            {
                MessageBox.Show(
                    $"DrivePad failed to initialize:\n\n{ex.Message}",
                    "DrivePad Startup Warning",
                    MessageBoxButton.OK,
                    MessageBoxImage.Warning);
            }
        }
    }

    private void OnWindowClosing(object? sender, CancelEventArgs e)
    {
        _viewModel.Dispose();
    }
}
