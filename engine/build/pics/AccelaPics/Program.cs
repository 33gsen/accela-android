// ACCELA PICS helper — anonymous Steam PICS app-info lookup (SteamKit2).
//
// Usage (normally invoked by the Python engine `accela info`, not by the app directly):
//   dotnet AccelaPics.dll <appid> [<appid> ...] [--timeout <s>] [--cache-dir <dir>]
//
// stdout: one JSON object (raw PICS subset, normalized later by accela_engine/pics.py):
//   {"ok":true,"apps":{"367520":{"change_number":N,"missing_token":false,"dlc":["1055540"],
//     "kv":{"common":{"name":..,"type":..,"oslist":..},"depots":{...raw KeyValues...}}}},
//    "unknown":["123"],"dlc":{"1055540":{...same as an app...}},"elapsed_ms":N}
// "dlc" are the DLC of the requested apps (extended/listofdlc): many keep their files in an app of
// their own, which the game's depots say nothing about.
// Failure (connect/logon/timeout): {"ok":false,"error":{"code":"E_STEAM","message":".."}} exit 5.
// Usage error: exit 2. Never logs in with credentials, never prints tokens/keys.
using System.Text;
using System.Text.Json;
using SteamKit2;
using SteamKit2.Discovery;

namespace AccelaPics;

internal static class Program
{
    private const int ExitOk = 0;
    private const int ExitUsage = 2;
    private const int ExitSteam = 5;
    private const int DlcPerRequest = 250;
    private const int MaxDlc = 4000;
    /** Steam cuts listofdlc here; a game with more has the rest only on its store page. */
    private const int ListLimit = 64;

    private static int Main(string[] args)
    {
        Console.OutputEncoding = new UTF8Encoding(false);
        var appIds = new List<uint>();
        var timeoutSeconds = 45;
        string? cacheDir = null;
        for (var i = 0; i < args.Length; i++)
        {
            var a = args[i];
            if (a == "--timeout" && i + 1 < args.Length)
            {
                if (!int.TryParse(args[++i], out timeoutSeconds) || timeoutSeconds < 5) timeoutSeconds = 45;
                continue;
            }
            if (a == "--cache-dir" && i + 1 < args.Length)
            {
                cacheDir = args[++i];
                continue;
            }
            foreach (var part in a.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
            {
                if (uint.TryParse(part, out var id) && id > 0)
                {
                    if (!appIds.Contains(id)) appIds.Add(id);
                }
                else
                {
                    return Fail("E_USAGE", $"invalid appid: {part}", ExitUsage);
                }
            }
        }
        if (appIds.Count == 0) return Fail("E_USAGE", "usage: AccelaPics <appid> [<appid> ...]", ExitUsage);
        if (appIds.Count > 200) return Fail("E_USAGE", "at most 200 appids per call", ExitUsage);

        try
        {
            var task = Task.Run(() => QueryAsync(appIds, TimeSpan.FromSeconds(timeoutSeconds), cacheDir));
            if (!task.Wait(TimeSpan.FromSeconds(timeoutSeconds + 5)))
                return Fail("E_STEAM", $"Steam PICS timed out after {timeoutSeconds}s", ExitSteam);
            var (code, json) = task.Result;
            Console.Out.Write(json);
            Console.Out.Write('\n');
            Console.Out.Flush();
            return code;
        }
        catch (AggregateException ex)
        {
            var inner = ex.InnerException ?? ex;
            return Fail("E_STEAM", $"{inner.GetType().Name}: {inner.Message}", ExitSteam);
        }
        catch (Exception ex)
        {
            return Fail("E_STEAM", $"{ex.GetType().Name}: {ex.Message}", ExitSteam);
        }
    }

    private static int Fail(string code, string message, int exit)
    {
        var obj = new Dictionary<string, object?>
        {
            ["ok"] = false,
            ["error"] = new Dictionary<string, object?> { ["code"] = code, ["message"] = message },
        };
        Console.Out.Write(JsonSerializer.Serialize(obj));
        Console.Out.Write('\n');
        Console.Out.Flush();
        return exit;
    }

    private static async Task<(int, string)> QueryAsync(List<uint> appIds, TimeSpan timeout, string? cacheDir)
    {
        var started = DateTime.UtcNow;
        var configuration = SteamConfiguration.Create(b =>
        {
            b.WithConnectionTimeout(TimeSpan.FromSeconds(Math.Min(20, timeout.TotalSeconds)));
            b.WithProtocolTypes(ProtocolTypes.Tcp | ProtocolTypes.WebSocket);
            if (!string.IsNullOrWhiteSpace(cacheDir))
            {
                try
                {
                    Directory.CreateDirectory(cacheDir);
                    b.WithServerListProvider(new FileStorageServerListProvider(Path.Combine(cacheDir, "servers.bin")));
                }
                catch
                {
                    // memory provider fallback
                }
            }
        });
        var client = new SteamClient(configuration);
        var manager = new CallbackManager(client);
        var user = client.GetHandler<SteamUser>()!;
        var apps = client.GetHandler<SteamApps>()!;

        var loggedOn = new TaskCompletionSource<EResult>(TaskCreationOptions.RunContinuationsAsynchronously);
        manager.Subscribe<SteamClient.ConnectedCallback>(_ => user.LogOnAnonymous());
        manager.Subscribe<SteamClient.DisconnectedCallback>(cb =>
            loggedOn.TrySetException(new InvalidOperationException(cb.UserInitiated ? "disconnected" : "could not connect to Steam")));
        manager.Subscribe<SteamUser.LoggedOnCallback>(cb => loggedOn.TrySetResult(cb.Result));

        using var cts = new CancellationTokenSource();
        var pump = new Thread(() =>
        {
            while (!cts.IsCancellationRequested)
            {
                try { manager.RunWaitCallbacks(TimeSpan.FromMilliseconds(250)); }
                catch { /* keep pumping */ }
            }
        }) { IsBackground = true, Name = "steam-callbacks" };
        pump.Start();

        try
        {
            client.Connect();
            var logonTask = loggedOn.Task;
            var winner = await Task.WhenAny(logonTask, Task.Delay(timeout));
            if (winner != logonTask)
                return (ExitSteam, Error("E_STEAM", $"Steam logon timed out after {(int)timeout.TotalSeconds}s"));
            EResult logon;
            try { logon = await logonTask; }
            catch (Exception ex) { return (ExitSteam, Error("E_STEAM", ex.Message)); }
            if (logon != EResult.OK)
                return (ExitSteam, Error("E_STEAM", $"anonymous logon failed: {logon}"));

            var outApps = new SortedDictionary<string, object?>(StringComparer.Ordinal);
            var unknown = new SortedSet<string>(StringComparer.Ordinal);
            var dlcOf = new Dictionary<uint, List<uint>>();
            var complete = await FetchAsync(apps, appIds, timeout, outApps, unknown, dlcOf);
            foreach (var id in appIds)
            {
                var key = id.ToString();
                if (!outApps.ContainsKey(key) && !unknown.Contains(key) && !complete)
                    unknown.Add(key);
            }

            var outDlc = new SortedDictionary<string, object?>(StringComparer.Ordinal);
            await CompleteFromStoreAsync(dlcOf);
            foreach (var (id, list) in dlcOf)
                if (outApps[id.ToString()] is Dictionary<string, object?> app) app["dlc"] = list.Select(x => x.ToString()).ToList();
            var wanted = dlcOf.Values.SelectMany(x => x).Where(id => !outApps.ContainsKey(id.ToString())).Distinct().Take(MaxDlc);
            foreach (var part in wanted.Chunk(DlcPerRequest))
                await FetchAsync(apps, part, timeout, outDlc, null, null);
            var payload = new Dictionary<string, object?>
            {
                ["ok"] = true,
                ["complete"] = complete,
                ["apps"] = outApps,
                ["unknown"] = unknown.ToList(),
                ["dlc"] = outDlc,
                ["elapsed_ms"] = (long)(DateTime.UtcNow - started).TotalMilliseconds,
            };
            return (ExitOk, JsonSerializer.Serialize(payload));
        }
        finally
        {
            try { user.LogOff(); } catch { }
            try { client.Disconnect(); } catch { }
            cts.Cancel();
        }
    }

    /** One lookup, with its access tokens. Returns whether Steam answered for everything asked. */
    private static async Task<bool> FetchAsync(
        SteamApps apps, IReadOnlyCollection<uint> ids, TimeSpan timeout,
        SortedDictionary<string, object?> found, SortedSet<string>? unknown, Dictionary<uint, List<uint>>? dlcOf)
    {
        // Access tokens (anonymous users usually get public tokens; 0 = no token needed).
        var tokens = new Dictionary<uint, ulong>();
        var denied = new HashSet<uint>();
        try
        {
            var tokenJob = apps.PICSGetAccessTokens(ids, Enumerable.Empty<uint>());
            tokenJob.Timeout = timeout;
            var tokenResult = await tokenJob.ToTask();
            foreach (var kv in tokenResult.AppTokens) tokens[kv.Key] = kv.Value;
            foreach (var id in tokenResult.AppTokensDenied) denied.Add(id);
        }
        catch
        {
            // continue without tokens
        }

        var requests = ids.Select(id => new SteamApps.PICSRequest(id, tokens.TryGetValue(id, out var t) ? t : 0UL)).ToList();
        var infoJob = apps.PICSGetProductInfo(requests, Enumerable.Empty<SteamApps.PICSRequest>());
        infoJob.Timeout = timeout;
        var resultSet = await infoJob.ToTask();
        if (resultSet.Results != null)
        {
            foreach (var cb in resultSet.Results)
            {
                foreach (var pair in cb.Apps)
                {
                    var info = pair.Value;
                    found[pair.Key.ToString()] = new Dictionary<string, object?>
                    {
                        ["change_number"] = info.ChangeNumber,
                        ["missing_token"] = info.MissingToken || denied.Contains(pair.Key),
                        ["kv"] = Subset(info.KeyValues),
                    };
                    if (dlcOf != null && ListOfDlc(info.KeyValues).ToList() is { Count: > 0 } list) dlcOf[pair.Key] = list;
                }
                if (unknown != null) foreach (var id in cb.UnknownApps) unknown.Add(id.ToString());
            }
        }
        return resultSet.Complete;
    }

    /** The store knows all the DLC of a game whose list was cut. Without an answer, what Steam listed is what there is. */
    private static async Task CompleteFromStoreAsync(Dictionary<uint, List<uint>> dlcOf)
    {
        var cut = dlcOf.Where(x => x.Value.Count >= ListLimit).Select(x => x.Key).Take(20).ToList();
        if (cut.Count == 0) return;
        using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(4) };
        var full = await Task.WhenAll(cut.Select(async id =>
        {
            try
            {
                var text = await http.GetStringAsync($"https://store.steampowered.com/api/appdetails?appids={id}&filters=basic");
                using var page = JsonDocument.Parse(text);
                if (!page.RootElement.GetProperty(id.ToString()).TryGetProperty("data", out var data) || !data.TryGetProperty("dlc", out var all)) return (id, new List<uint>());
                return (id, all.EnumerateArray().Select(x => x.GetUInt32()).ToList());
            }
            catch
            {
                return (id, new List<uint>()); // the store is a bonus here
            }
        }));
        foreach (var (id, all) in full) dlcOf[id] = dlcOf[id].Union(all).ToList();
    }

    private static IEnumerable<uint> ListOfDlc(KeyValue root)
    {
        var value = root["extended"]["listofdlc"].Value ?? "";
        foreach (var part in value.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries))
            if (uint.TryParse(part, out var id) && id > 0) yield return id;
    }

    private static string Error(string code, string message) =>
        JsonSerializer.Serialize(new Dictionary<string, object?>
        {
            ["ok"] = false,
            ["error"] = new Dictionary<string, object?> { ["code"] = code, ["message"] = message },
        });

    /** Keep only what ACCELA needs: common{name,type,oslist,releasestate} + depots (whole subtree). */
    private static Dictionary<string, object?> Subset(KeyValue root)
    {
        var result = new Dictionary<string, object?>(StringComparer.Ordinal);
        var common = root["common"];
        if (common != KeyValue.Invalid && common.Children.Count > 0)
        {
            var c = new Dictionary<string, object?>(StringComparer.Ordinal);
            foreach (var key in new[] { "name", "type", "oslist", "releasestate", "parent" })
            {
                var v = common[key];
                if (v != KeyValue.Invalid && v.Value != null) c[key] = v.Value;
            }
            result["common"] = c;
        }
        var depots = root["depots"];
        if (depots != KeyValue.Invalid && depots.Children.Count > 0) result["depots"] = ToJson(depots);
        return result;
    }

    private static object? ToJson(KeyValue kv)
    {
        if (kv.Children.Count == 0) return kv.Value;
        var obj = new Dictionary<string, object?>(StringComparer.Ordinal);
        foreach (var child in kv.Children)
        {
            if (child.Name == null) continue;
            obj[child.Name] = ToJson(child);
        }
        return obj;
    }
}
