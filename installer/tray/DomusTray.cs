// Ícone de um app do Domus na bandeja do Windows (ADR-0025, item 7). O app em si é o serviço; este
// programa só mostra o estado e dá atalhos: abrir, abrir no celular, parar/iniciar, sair. Sair fecha
// só o ícone (o serviço continua), como no Tailscale. Com a atualização pelo app (I3), mostra
// "Atualizar para vX.Y.Z…" quando há versão nova: abre o app no aviso, para ver as notas e confirmar lá.
//
// Não conhece o app: lê só o registro dele no Domus (ProgramData\Domus\apps\<id>.json: nome, serviço,
// endereço) e o health. O mesmo código é compilado com o nome e o ícone de cada app
// (installer\build.ps1, com o csc do .NET Framework 4: C# 5, sem interpolação de string nem "?.").
//
//   <App>.exe --registro <apps\id.json> [--open]
//   --open: abre o navegador (atalho do Menu Iniciar); no login, só aparece o ícone.
//
// O programa companheiro (ADR-0054, o Ollama do app): se o registro declara um `companheiro`, o menu mostra o estado
// dele ("Ollama · no ar") e "Ligar o Ollama". A bandeja roda na conta de quem entrou no Windows, então só ela enxerga o
// programa e os modelos do perfil e abre processo na sessão do usuário; o serviço não. A cada ciclo ela POSTa na `api`
// do companheiro se achou o programa e se está subindo o servidor, e recebe se ele já responde, se a pessoa pediu para
// ligar agora (pelo app) e se deve ligá-lo ao entrar no Windows (a opção do app). Ela o sobe escondido, sem janela e sem
// ícone, e nunca o fecha. Se o registro declara um `ambiente` (o nome de uma variável), a resposta traz o `host:porta` onde
// o app procura o servidor, e a bandeja o passa ao programa nessa variável, para ele escutar ali (outra porta que não a
// padrão); só vale endereço da própria máquina, o resto é ignorado. Não conhece o Ollama: o nome, a api, os caminhos, os
// argumentos e a variável vêm do registro.
//
// Menu nativo do Windows (o mesmo do ícone do Tailscale): com o manifesto PerMonitorV2, o Windows o
// desenha na escala do monitor onde ele abre. Sem janelas próprias: o QR do celular abre no navegador
// (/celular) e os avisos vão no balão do ícone.
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Net;
using System.Runtime.InteropServices;
using System.ServiceProcess;
using System.Text;
using System.Text.RegularExpressions;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows.Forms;

namespace Domus
{
    internal static class Program
    {
        [STAThread]
        private static int Main(string[] args)
        {
            string registry = null;
            bool open = false;
            for (int i = 0; i < args.Length; i++)
            {
                if (args[i] == "--registro" && i + 1 < args.Length) registry = args[i + 1];
                if (args[i] == "--open") open = true;
            }
            if (registry == null) return 2;

            // nada derruba o ícone: um erro inesperado é ignorado e o estado volta no próximo ciclo
            Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
            Application.ThreadException += delegate { };

            bool created;
            using (var mutex = new Mutex(true, @"Local\DomusTray-" + MutexName(registry), out created))
            {
                AppInfo app = AppInfo.Read(registry);
                if (open || !created) Shell.Open(app.Url);
                if (!created) return 0;
                Theme.FollowWindows();
                Application.EnableVisualStyles();
                Application.SetCompatibleTextRenderingDefault(false);
                Application.Run(new TrayContext(registry));
            }
            return 0;
        }

        private static string MutexName(string registry)
        {
            return Regex.Replace(Path.GetFullPath(registry).ToLowerInvariant(), "[^a-z0-9]", "_");
        }
    }

    /// <summary>O registro do app no Domus (gravado pelo instalador; Usuários só leem).</summary>
    internal sealed class AppInfo
    {
        public string Name = "App";
        public string Service;
        public string Url = "http://localhost/";
        public string Health;
        public string Tailnet;
        public string UpdateApi; // onde perguntar se há versão nova (null: o app não atualiza pelo app)
        public string UpdateScreen; // a tela do app que mostra a versão nova
        public CompanionInfo Companion; // o programa companheiro do app (null: não tem)
        // atalhos extras do manifesto (nome do item e o script .ps1 que roda como o usuário)
        public readonly List<KeyValuePair<string, string>> Shortcuts = new List<KeyValuePair<string, string>>();
        public bool Found;

        public static AppInfo Read(string path)
        {
            var info = new AppInfo();
            try
            {
                var data = new JavaScriptSerializer().DeserializeObject(File.ReadAllText(path, Encoding.UTF8))
                    as Dictionary<string, object>;
                if (data == null) return info;
                info.Name = Text(data, "nome") ?? info.Name;
                info.Service = Text(data, "servico");
                info.Url = Text(data, "url") ?? info.Url;
                info.Health = Text(data, "health");
                info.Tailnet = Text(data, "tailnet");
                object update;
                var updateData = data.TryGetValue("atualizacao", out update) ? update as Dictionary<string, object> : null;
                if (updateData != null)
                {
                    info.UpdateApi = Text(updateData, "api");
                    info.UpdateScreen = Text(updateData, "tela");
                }
                object companion;
                var companionData = data.TryGetValue("companheiro", out companion) ? companion as Dictionary<string, object> : null;
                if (companionData != null) info.Companion = CompanionInfo.Read(companionData);
                object shortcuts;
                var shortcutList = data.TryGetValue("atalhos", out shortcuts) ? shortcuts as System.Collections.IEnumerable : null;
                if (shortcutList != null)
                {
                    foreach (object item in shortcutList)
                    {
                        var shortcut = item as Dictionary<string, object>;
                        if (shortcut == null) continue;
                        var shortcutName = Text(shortcut, "nome");
                        var shortcutScript = Text(shortcut, "script");
                        if (shortcutName != null && shortcutScript != null)
                            info.Shortcuts.Add(new KeyValuePair<string, string>(shortcutName, shortcutScript));
                    }
                }
                info.Found = info.Service != null;
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
            catch (ArgumentException) { }
            catch (InvalidOperationException) { }
            return info;
        }

        private static string Text(Dictionary<string, object> data, string key)
        {
            object value;
            return data.TryGetValue(key, out value) && value != null && value.ToString().Length > 0 ? value.ToString() : null;
        }
    }

    /// <summary>O programa companheiro do app, como o registro o declara (ADR-0054).</summary>
    internal sealed class CompanionInfo
    {
        public string Name;
        public string Api; // onde a bandeja conta o que viu e recebe o que fazer (POST)
        public string Arguments; // os argumentos que sobem o servidor (ex.: serve)
        public string Variable; // a variável de ambiente pela qual o programa recebe o host:porta que o app diz (null: não recebe)
        public readonly List<string> Executables = new List<string>(); // onde procurar o programa (variáveis do Windows valem)

        public static CompanionInfo Read(Dictionary<string, object> data)
        {
            var info = new CompanionInfo();
            object value;
            info.Name = data.TryGetValue("nome", out value) && value != null ? value.ToString() : null;
            info.Api = data.TryGetValue("api", out value) && value != null ? value.ToString() : null;
            info.Arguments = data.TryGetValue("argumentos", out value) && value != null ? value.ToString() : "";
            string variable = data.TryGetValue("ambiente", out value) && value != null ? value.ToString() : null;
            if (variable != null && Regex.IsMatch(variable, @"^[A-Za-z_][A-Za-z0-9_]*\z")) info.Variable = variable;
            var list = data.TryGetValue("executaveis", out value) ? value as System.Collections.IEnumerable : null;
            if (list != null)
            {
                foreach (object item in list)
                {
                    if (item != null && item.ToString().Length > 0) info.Executables.Add(item.ToString());
                }
            }
            return info.Name != null && info.Api != null && info.Executables.Count > 0 ? info : null;
        }

        /// <summary>
        /// O host:porta que o app disse, se é da própria máquina (localhost, 127.0.0.1 ou [::1], com porta de 1 a 65535);
        /// null no resto: um endereço de fora nunca vai para o programa.
        /// </summary>
        public static string LocalAddress(string address)
        {
            if (address == null) return null;
            Match match = Regex.Match(address, @"^(localhost|127\.0\.0\.1|\[::1\]):([0-9]{1,5})\z", RegexOptions.IgnoreCase);
            if (!match.Success) return null;
            int port = int.Parse(match.Groups[2].Value);
            return port >= 1 && port <= 65535 ? address : null;
        }

        /// <summary>O programa, no primeiro caminho declarado que existe; null se não está instalado.</summary>
        public string FindExecutable()
        {
            foreach (string candidate in Executables)
            {
                try
                {
                    string path = Environment.ExpandEnvironmentVariables(candidate);
                    if (File.Exists(path)) return path;
                }
                catch (ArgumentException) { }
                catch (NotSupportedException) { }
            }
            return null;
        }
    }

    /// <summary>O que o app respondeu à consulta da bandeja sobre o companheiro.</summary>
    internal sealed class CompanionStatus
    {
        public bool Installed; // a bandeja achou o programa
        public bool Running; // o app diz que o servidor responde
        public bool StartRequested; // a pessoa pediu para ligar agora (o app repete até a bandeja contar que subiu)
        public bool StartOnLogin; // a opção de ligar ao entrar no Windows
        public string Address; // o host:porta onde o app procura o servidor, só da própria máquina (null: o padrão do programa)
    }

    internal static class Shell
    {
        public static void Open(string url)
        {
            try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); }
            catch (System.ComponentModel.Win32Exception) { }
            catch (InvalidOperationException) { }
        }

        /// <summary>Roda um script .ps1 do manifesto (um atalho extra) como o usuário, numa janela própria.</summary>
        public static void RunScript(string script)
        {
            try
            {
                Process.Start(new ProcessStartInfo("powershell.exe",
                    "-NoProfile -ExecutionPolicy Bypass -File \"" + script + "\"") { UseShellExecute = true });
            }
            catch (System.ComponentModel.Win32Exception) { }
            catch (InvalidOperationException) { }
        }
    }

    /// <summary>Menu escuro quando o Windows está escuro (uxtheme, ordinais 135 e 136); se falhar, o claro.</summary>
    internal static class Theme
    {
        [DllImport("uxtheme.dll", EntryPoint = "#135")]
        private static extern int SetPreferredAppMode(int mode);

        [DllImport("uxtheme.dll", EntryPoint = "#136")]
        private static extern void FlushMenuThemes();

        public static void FollowWindows()
        {
            try
            {
                SetPreferredAppMode(1); // AllowDark: segue o tema do Windows
                FlushMenuThemes();
            }
            catch (EntryPointNotFoundException) { }
            catch (DllNotFoundException) { }
        }
    }

    /// <summary>O ícone do próprio .exe no tamanho da DPI do monitor da bandeja.</summary>
    internal static class Icons
    {
        private const int SmallIconMetric = 49; // SM_CXSMICON
        private const int GroupIcon = 14; // RT_GROUP_ICON

        [DllImport("user32.dll")]
        private static extern IntPtr FindWindow(string className, string windowName);

        [DllImport("user32.dll")]
        private static extern uint GetDpiForWindow(IntPtr hwnd);

        [DllImport("user32.dll")]
        private static extern int GetSystemMetricsForDpi(int index, uint dpi);

        [DllImport("user32.dll", SetLastError = true)]
        private static extern bool DestroyIcon(IntPtr icon);

        [DllImport("kernel32.dll")]
        private static extern IntPtr GetModuleHandle(string name);

        [DllImport("comctl32.dll")]
        private static extern int LoadIconWithScaleDown(IntPtr instance, IntPtr name, int cx, int cy, out IntPtr icon);

        private delegate bool EnumResNameProc(IntPtr module, IntPtr type, IntPtr name, IntPtr param);

        [DllImport("kernel32.dll")]
        private static extern bool EnumResourceNames(IntPtr module, IntPtr type, EnumResNameProc callback, IntPtr param);

        /// <summary>A DPI da barra de tarefas (onde fica a bandeja); 96 se não der para saber.</summary>
        public static uint TrayDpi()
        {
            try
            {
                IntPtr taskbar = FindWindow("Shell_TrayWnd", null);
                uint dpi = taskbar == IntPtr.Zero ? 0 : GetDpiForWindow(taskbar);
                return dpi == 0 ? 96 : dpi;
            }
            catch (EntryPointNotFoundException) { return 96; }
        }

        public static int SmallIconSize(uint dpi)
        {
            try
            {
                int size = GetSystemMetricsForDpi(SmallIconMetric, dpi);
                return size > 0 ? size : (int)(16 * dpi / 96);
            }
            catch (EntryPointNotFoundException) { return (int)(16 * dpi / 96); }
        }

        /// <summary>O ícone do .exe (compilado com /win32icon) no tamanho pedido, escolhido do .ico pelo Windows.</summary>
        public static Icon Load(int size)
        {
            IntPtr module = GetModuleHandle(null);
            IntPtr first = IntPtr.Zero;
            EnumResourceNames(module, (IntPtr)GroupIcon, delegate (IntPtr m, IntPtr t, IntPtr name, IntPtr p)
            {
                first = name;
                return false;
            }, IntPtr.Zero);
            IntPtr handle;
            if (first != IntPtr.Zero && LoadIconWithScaleDown(module, first, size, size, out handle) == 0)
            {
                // uma cópia gerenciada, para devolver o handle ao Windows
                using (Icon loaded = Icon.FromHandle(handle))
                {
                    Icon copy = (Icon)loaded.Clone();
                    DestroyIcon(handle);
                    return copy;
                }
            }
            return new Icon(SystemIcons.Application, size, size);
        }

        /// <summary>O mesmo ícone em cinza, meio transparente (parado, iniciando).</summary>
        public static Icon Gray(Icon source)
        {
            using (Bitmap color = source.ToBitmap())
            using (var gray = new Bitmap(color.Width, color.Height))
            {
                for (int y = 0; y < color.Height; y++)
                {
                    for (int x = 0; x < color.Width; x++)
                    {
                        Color c = color.GetPixel(x, y);
                        int l = (int)(c.R * 0.3 + c.G * 0.59 + c.B * 0.11);
                        gray.SetPixel(x, y, Color.FromArgb(c.A * 3 / 5, l, l, l));
                    }
                }
                IntPtr handle = gray.GetHicon();
                using (Icon temporary = Icon.FromHandle(handle))
                {
                    Icon copy = (Icon)temporary.Clone();
                    DestroyIcon(handle);
                    return copy;
                }
            }
        }
    }

    /// <summary>O que o ícone mostra: o serviço (pelo Windows) e a versão (pelo health).</summary>
    internal sealed class Status
    {
        public string Service; // null = o serviço não existe
        public string Version; // null = o health não respondeu

        public bool Running { get { return Service == "Running" && Version != null; } }

        public bool Starting { get { return (Service == "Running" && Version == null) || Service == "StartPending"; } }

        public bool CanStop { get { return Service == "Running" || Service == "StartPending"; } }

        public string Text
        {
            get
            {
                if (Service == null) return "não instalado";
                if (Running) return "no ar · v" + Version;
                if (Starting) return "iniciando…";
                if (Service == "StopPending") return "parando…";
                return "parado";
            }
        }
    }

    /// <summary>A última consulta à atualização pelo app.</summary>
    internal sealed class UpdateInfo
    {
        public string Available; // a versão nova, ou null
        public bool Updating;
        public DateTime CheckedAt;
    }

    internal sealed class TrayContext : ApplicationContext
    {
        private const int RefreshMs = 5000;
        private static readonly TimeSpan UpdateEvery = TimeSpan.FromMinutes(30);
        private const int HealthTimeoutMs = 1500;
        private const int StartTimeoutSec = 120;
        private const int LaunchWindowSec = 45; // depois de subir o companheiro, quanto tempo ele pode demorar a responder
        private const int RetrySec = 90; // depois de uma tentativa de ligar o companheiro, quando o pedido do app pode tentar de novo
        private const int LoginGraceSec = 15; // ao entrar no Windows, espera um pouco: o próprio app do companheiro pode subir o servidor

        private readonly string registry;
        private readonly SynchronizationContext ui;
        private readonly NotifyIcon icon;
        private readonly ContextMenu menu;
        private readonly MenuItem header;
        private readonly MenuItem startStop;
        private readonly MenuItem updateItem;
        private readonly MenuItem companionSeparator;
        private readonly MenuItem companionHeader;
        private readonly MenuItem companionStart;
        private readonly System.Windows.Forms.Timer timer;
        private AppInfo app;
        private Icon iconOn;
        private Icon iconOff;
        private uint iconDpi;
        private Status status = new Status();
        private UpdateInfo update; // null até a primeira consulta
        private int checking; // 1 enquanto uma consulta está em andamento (Interlocked)
        private volatile bool busy; // parando ou iniciando pelo menu
        private DateTime launchedAt = DateTime.MinValue; // quando a bandeja subiu o companheiro pela última vez
        private DateTime attemptedAt = DateTime.MinValue; // a última tentativa de subi-lo, deu certo ou não
        private readonly DateTime startedAt = DateTime.UtcNow;
        private bool loginHandled; // a decisão de ligar ao entrar no Windows já foi tomada (uma vez por bandeja)
        private string companionAddress; // o host:porta que o app disse na última resposta (null: ainda não disse, ou não tem)

        public TrayContext(string registry)
        {
            this.registry = registry;
            ui = SynchronizationContext.Current ?? new WindowsFormsSynchronizationContext();
            app = AppInfo.Read(registry);

            header = new MenuItem(app.Name) { Enabled = false };
            var open = new MenuItem("Abrir o " + app.Name, delegate { Shell.Open(app.Url); }) { DefaultItem = true };
            var phone = new MenuItem("Abrir no celular…", delegate { Shell.Open(app.Url.TrimEnd('/') + "/celular"); });
            startStop = new MenuItem("Parar o " + app.Name, delegate { ToggleService(); });
            var quit = new MenuItem("Sair (o " + app.Name + " continua no ar)", delegate { Quit(); });
            // não atualiza daqui: abre o app no aviso, com as notas, e a confirmação é lá
            updateItem = new MenuItem("Atualizar", delegate { Shell.Open(app.UpdateScreen ?? app.Url); }) { Visible = false };
            // o companheiro (ADR-0054): escondido até o app responder à primeira consulta
            companionSeparator = new MenuItem("-") { Visible = false };
            companionHeader = new MenuItem("") { Enabled = false, Visible = false };
            companionStart = new MenuItem("", delegate { LaunchCompanion(true); Refresh(); }) { Visible = false };
            var items = new List<MenuItem> { header, new MenuItem("-"), open, phone };
            foreach (var shortcut in app.Shortcuts)
            {
                var script = shortcut.Value;
                items.Add(new MenuItem(shortcut.Key, delegate { Shell.RunScript(script); }));
            }
            items.AddRange(new[] { updateItem, companionSeparator, companionHeader, companionStart, new MenuItem("-"), startStop, quit });
            menu = new ContextMenu(items.ToArray());
            menu.Popup += delegate { Refresh(); };

            LoadIcons();
            icon = new NotifyIcon { Icon = iconOff, Text = app.Name, ContextMenu = menu, Visible = true };
            icon.MouseClick += delegate (object sender, MouseEventArgs e)
            {
                if (e.Button == MouseButtons.Left) Shell.Open(app.Url);
            };

            timer = new System.Windows.Forms.Timer { Interval = RefreshMs };
            timer.Tick += delegate { Refresh(); };
            timer.Start();
            Refresh();
        }

        // --- estado ------------------------------------------------------------------

        /// <summary>Consulta fora da tela (o health pode demorar) e aplica de volta nela.</summary>
        private void Refresh()
        {
            if (Interlocked.Exchange(ref checking, 1) == 1) return;
            bool launching = Launching;
            ThreadPool.QueueUserWorkItem(delegate
            {
                Status current = new Status();
                AppInfo info = app;
                UpdateInfo latest = update;
                CompanionStatus answered = null;
                try
                {
                    info = AppInfo.Read(registry);
                    current = Check(info);
                    if (current.Running && UpdateDue(info, latest)) latest = CheckUpdate(info) ?? latest;
                    if (current.Running && info.Companion != null) answered = ReportCompanion(info.Companion, launching);
                }
                catch (Exception) { }
                finally
                {
                    ui.Post(delegate
                    {
                        Interlocked.Exchange(ref checking, 0);
                        app = info;
                        update = latest;
                        Apply(current);
                        ApplyCompanion(answered);
                    }, null);
                }
            });
        }

        private static Status Check(AppInfo info)
        {
            var current = new Status { Service = ServiceStatus(info.Service) };
            if (current.Service == "Running") current.Version = HealthVersion(info);
            return current;
        }

        /// <summary>A cada 30 min (o app guarda a resposta do GitHub); durante uma atualização, a cada ciclo.</summary>
        private static bool UpdateDue(AppInfo info, UpdateInfo latest)
        {
            if (info.UpdateApi == null) return false;
            return latest == null || latest.Updating || DateTime.UtcNow - latest.CheckedAt >= UpdateEvery;
        }

        private static UpdateInfo CheckUpdate(AppInfo info)
        {
            try
            {
                var request = (HttpWebRequest)WebRequest.Create(info.UpdateApi);
                request.Timeout = HealthTimeoutMs * 4;
                request.ReadWriteTimeout = HealthTimeoutMs * 4;
                request.Proxy = null;
                using (var response = request.GetResponse())
                using (var reader = new StreamReader(response.GetResponseStream(), Encoding.UTF8))
                {
                    var data = new JavaScriptSerializer().DeserializeObject(reader.ReadToEnd()) as Dictionary<string, object>;
                    if (data == null) return null;
                    object available, state;
                    data.TryGetValue("available", out available);
                    data.TryGetValue("state", out state);
                    return new UpdateInfo
                    {
                        Available = available == null ? null : available.ToString(),
                        Updating = state != null && state.ToString() == "RUNNING",
                        CheckedAt = DateTime.UtcNow
                    };
                }
            }
            catch (WebException) { return null; }
            catch (IOException) { return null; }
            catch (UriFormatException) { return null; }
            catch (ArgumentException) { return null; }
            catch (InvalidOperationException) { return null; }
        }

        private void Apply(Status current)
        {
            try
            {
                status = current;
                if (Icons.TrayDpi() != iconDpi) LoadIcons();
                // a atualização para e sobe o serviço: até ela terminar, "atualizando…" e cinza
                bool updating = update != null && update.Updating && DateTime.UtcNow - update.CheckedAt < UpdateEvery;
                string text = updating ? "atualizando…" : current.Text;
                header.Text = app.Name + " · " + text;
                icon.Text = Truncate(app.Name + " · " + text, 63);
                icon.Icon = current.Running && !updating ? iconOn : iconOff;
                bool offer = !updating && update != null && update.Available != null && app.UpdateScreen != null;
                updateItem.Visible = offer;
                if (offer) updateItem.Text = "Atualizar para v" + update.Available + "…";
                startStop.Text = (current.CanStop ? "Parar o " : "Iniciar o ") + app.Name;
                startStop.Enabled = current.Service != null && !busy && current.Service != "StopPending";
            }
            catch (Exception) { }
        }

        // --- companheiro (ADR-0054) ----------------------------------------------------

        /// <summary>A bandeja subiu o companheiro há pouco e ele ainda pode estar subindo.</summary>
        private bool Launching { get { return (DateTime.UtcNow - launchedAt).TotalSeconds < LaunchWindowSec; } }

        /// <summary>Conta ao app se achou o programa e se está subindo o servidor; recebe o que fazer. null: o app não respondeu.</summary>
        private static CompanionStatus ReportCompanion(CompanionInfo companion, bool launching)
        {
            bool installed = companion.FindExecutable() != null;
            try
            {
                var request = (HttpWebRequest)WebRequest.Create(companion.Api);
                request.Method = "POST";
                request.ContentType = "application/json";
                request.ServicePoint.Expect100Continue = false;
                request.Timeout = HealthTimeoutMs * 4;
                request.ReadWriteTimeout = HealthTimeoutMs * 4;
                request.Proxy = null;
                byte[] body = Encoding.UTF8.GetBytes("{\"installed\":" + (installed ? "true" : "false")
                    + ",\"launching\":" + (launching ? "true" : "false") + "}");
                request.ContentLength = body.Length;
                using (Stream stream = request.GetRequestStream())
                {
                    stream.Write(body, 0, body.Length);
                }
                using (var response = request.GetResponse())
                using (var reader = new StreamReader(response.GetResponseStream(), Encoding.UTF8))
                {
                    var data = new JavaScriptSerializer().DeserializeObject(reader.ReadToEnd()) as Dictionary<string, object>;
                    if (data == null) return null;
                    return new CompanionStatus
                    {
                        Installed = installed,
                        Running = Flag(data, "running"),
                        StartRequested = Flag(data, "startRequested"),
                        StartOnLogin = Flag(data, "startOnLogin"),
                        Address = CompanionInfo.LocalAddress(Text(data, "address"))
                    };
                }
            }
            catch (WebException) { return null; }
            catch (IOException) { return null; }
            catch (UriFormatException) { return null; }
            catch (ArgumentException) { return null; }
            catch (InvalidOperationException) { return null; }
        }

        private static string Text(Dictionary<string, object> data, string key)
        {
            object value;
            return data.TryGetValue(key, out value) && value is string ? (string)value : null;
        }

        private static bool Flag(Dictionary<string, object> data, string key)
        {
            object value;
            return data.TryGetValue(key, out value) && value is bool && (bool)value;
        }

        private static string CompanionText(CompanionStatus status, bool launching)
        {
            if (status.Running) return "no ar";
            if (!status.Installed) return "não instalado";
            return launching ? "ligando…" : "fora do ar";
        }

        /// <summary>Mostra o estado do companheiro no menu e liga o servidor quando o app pede ou a opção manda.</summary>
        private void ApplyCompanion(CompanionStatus status)
        {
            try
            {
                CompanionInfo info = app.Companion;
                bool shown = info != null && status != null;
                if (shown) companionAddress = status.Address;
                companionSeparator.Visible = shown;
                companionHeader.Visible = shown;
                companionStart.Visible = shown;
                if (!shown) return;
                bool launching = Launching && !status.Running;
                companionHeader.Text = info.Name + " · " + CompanionText(status, launching);
                companionStart.Text = "Ligar o " + info.Name;
                companionStart.Enabled = status.Installed && !status.Running && !launching;
                // ligar: a pedido da pessoa (o app repete o pedido até a bandeja contar que subiu) ou ao entrar no Windows (a opção do app)
                bool grace = (DateTime.UtcNow - startedAt).TotalSeconds >= LoginGraceSec;
                if (status.Installed && !status.Running && !launching)
                {
                    if (status.StartRequested) LaunchCompanion(false);
                    else if (status.StartOnLogin && !loginHandled && grace) LaunchCompanion(false);
                }
                // ao entrar no Windows vale uma vez por bandeja, na primeira resposta depois da espera: se o servidor já
                // estava no ar, ou se a pessoa o desligou depois, a bandeja não o liga de novo (isso é o item do menu)
                if (grace) loginHandled = true;
            }
            catch (Exception) { }
        }

        /// <summary>
        /// Sobe o servidor do companheiro escondido (sem janela, sem ícone) na conta de quem entrou no Windows. O app
        /// repete o pedido de ligar até a bandeja contar que subiu: sem o item do menu (<paramref name="manual"/>), uma
        /// tentativa que falhou só se repete depois de RetrySec, para não encher a tela de avisos.
        /// </summary>
        private void LaunchCompanion(bool manual)
        {
            CompanionInfo info = app.Companion;
            if (info == null || Launching) return;
            if (!manual && (DateTime.UtcNow - attemptedAt).TotalSeconds < RetrySec) return;
            attemptedAt = DateTime.UtcNow;
            // a pedido da pessoa, confere o endereço na hora: o da última rodada pode ser anterior a uma mudança no app
            if (manual)
            {
                CompanionStatus fresh = ReportCompanion(info, false);
                companionAddress = fresh != null ? fresh.Address : null;
            }
            string path = info.FindExecutable();
            if (path == null)
            {
                Balloon(info.Name + " não encontrado", "O programa não está nos lugares esperados; instale o " + info.Name + ".", ToolTipIcon.Warning);
                return;
            }
            try
            {
                var start = new ProcessStartInfo(path, info.Arguments ?? "")
                {
                    UseShellExecute = false,
                    CreateNoWindow = true,
                    WorkingDirectory = Path.GetDirectoryName(path)
                };
                // o servidor escuta onde o app o procura: o host:porta da última resposta, na variável que o registro declara
                if (info.Variable != null && companionAddress != null) start.EnvironmentVariables[info.Variable] = companionAddress;
                using (Process started = Process.Start(start))
                {
                    launchedAt = DateTime.UtcNow;
                }
                companionStart.Enabled = false;
            }
            catch (System.ComponentModel.Win32Exception e)
            {
                Balloon("Não foi possível ligar o " + info.Name, e.Message, ToolTipIcon.Error);
            }
            catch (InvalidOperationException e)
            {
                Balloon("Não foi possível ligar o " + info.Name, e.Message, ToolTipIcon.Error);
            }
        }

        private static string ServiceStatus(string service)
        {
            if (service == null) return null;
            try
            {
                using (var controller = new ServiceController(service))
                {
                    return controller.Status.ToString();
                }
            }
            catch (InvalidOperationException) { return null; }
        }

        private static string HealthVersion(AppInfo info)
        {
            if (info.Health == null) return null;
            try
            {
                var request = (HttpWebRequest)WebRequest.Create(info.Health);
                request.Timeout = HealthTimeoutMs;
                request.ReadWriteTimeout = HealthTimeoutMs;
                request.Proxy = null;
                using (var response = request.GetResponse())
                using (var reader = new StreamReader(response.GetResponseStream()))
                {
                    Match match = Regex.Match(reader.ReadToEnd(), "\"version\"\\s*:\\s*\"([^\"]+)\"");
                    return match.Success ? match.Groups[1].Value : null;
                }
            }
            catch (WebException) { return null; }
            catch (IOException) { return null; }
            catch (UriFormatException) { return null; }
        }

        // --- ações -------------------------------------------------------------------

        /// <summary>
        /// Parar e iniciar direto pelo Windows, sem pedir administrador: o instalador deu aos usuários
        /// interativos só esse direito. Parar não muda o início automático (volta no próximo boot).
        /// </summary>
        private void ToggleService()
        {
            if (busy || app.Service == null) return;
            bool stop = status.CanStop;
            busy = true;
            startStop.Enabled = false;
            AppInfo info = app;
            ThreadPool.QueueUserWorkItem(delegate
            {
                string error = null;
                bool ok = true;
                try
                {
                    using (var controller = new ServiceController(info.Service))
                    {
                        if (stop)
                        {
                            controller.Stop();
                            controller.WaitForStatus(ServiceControllerStatus.Stopped, TimeSpan.FromSeconds(60));
                        }
                        else
                        {
                            controller.Start();
                            ok = WaitHealth(info);
                        }
                    }
                }
                catch (InvalidOperationException e) { error = Reason(e); }
                catch (System.ServiceProcess.TimeoutException) { error = "o Windows não respondeu a tempo"; }
                ui.Post(delegate
                {
                    busy = false;
                    if (error != null)
                    {
                        Balloon((stop ? "Não foi possível parar o " : "Não foi possível iniciar o ") + info.Name, error, ToolTipIcon.Error);
                    }
                    else if (!ok)
                    {
                        Balloon(info.Name + " não respondeu", "O serviço subiu, mas não respondeu em " + StartTimeoutSec + " s.", ToolTipIcon.Warning);
                    }
                    else
                    {
                        Balloon(info.Name + (stop ? " parado" : " no ar"),
                            stop ? "Ele volta sozinho no próximo início do Windows." : "Clique no ícone para abrir.", ToolTipIcon.Info);
                    }
                    Refresh();
                }, null);
            });
        }

        private static bool WaitHealth(AppInfo info)
        {
            DateTime deadline = DateTime.UtcNow.AddSeconds(StartTimeoutSec);
            while (DateTime.UtcNow < deadline)
            {
                if (HealthVersion(info) != null) return true;
                Thread.Sleep(1000);
            }
            return false;
        }

        private static string Reason(InvalidOperationException e)
        {
            var win32 = e.InnerException as System.ComponentModel.Win32Exception;
            if (win32 != null && win32.NativeErrorCode == 5) return "sem permissão; rode o instalador de novo para corrigir";
            return win32 != null ? win32.Message : e.Message;
        }

        private void Balloon(string title, string text, ToolTipIcon kind)
        {
            try { icon.ShowBalloonTip(5000, title, text, kind); }
            catch (Exception) { }
        }

        private void Quit()
        {
            timer.Stop();
            icon.Visible = false;
            icon.Dispose();
            ExitThread();
        }

        // --- ícone -------------------------------------------------------------------

        private void LoadIcons()
        {
            Icon previousOn = iconOn;
            Icon previousOff = iconOff;
            iconDpi = Icons.TrayDpi();
            iconOn = Icons.Load(Icons.SmallIconSize(iconDpi));
            iconOff = Icons.Gray(iconOn);
            if (icon != null) icon.Icon = status.Running ? iconOn : iconOff;
            if (previousOn != null) previousOn.Dispose();
            if (previousOff != null) previousOff.Dispose();
        }

        private static string Truncate(string text, int max)
        {
            return text.Length <= max ? text : text.Substring(0, max);
        }
    }
}
