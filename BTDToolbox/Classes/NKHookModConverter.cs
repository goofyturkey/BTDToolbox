using Ionic.Zip;
using Newtonsoft.Json;
using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Text;
using BTDToolbox.Classes.NewProjects;

namespace BTDToolbox.Classes
{
    /// <summary>Bridges game assets in current NKHook .nkh ZIP mods and BTD5 .jet projects.</summary>
    internal static class NKHookModConverter
    {
        private const string AssetRoot = "Assets/";
        private const int MaxFiles = 4096;
        private const long MaxFileBytes = 2L << 20;
        private const long MaxTotalBytes = 512L << 20;
        private const long MaxArchiveBytes = 256L << 20;
        private static readonly UTF8Encoding StrictUtf8 = new UTF8Encoding(false, true);

        private sealed class Manifest
        {
            [JsonProperty("authors", NullValueHandling = NullValueHandling.Ignore)]
            public List<string> Authors { get; set; }
            [JsonProperty("description", NullValueHandling = NullValueHandling.Ignore)]
            public string Description { get; set; }
            [JsonProperty("name")]
            public string Name { get; set; }
            [JsonProperty("version")]
            public string Version { get; set; }
            [JsonProperty("load_order")]
            public string LoadOrder { get; set; }
        }

        public static Dictionary<string, byte[]> ReadAssets(string archivePath)
        {
            if (new FileInfo(archivePath).Length > MaxArchiveBytes)
                throw new InvalidDataException("NKHook archive exceeds the 256 MiB import limit.");
            var result = new Dictionary<string, byte[]>(StringComparer.OrdinalIgnoreCase);
            long total = 0;
            using (ZipFile archive = ZipFile.Read(archivePath))
            {
                if (archive.Count > 16000)
                    throw new InvalidDataException("This NKHook mod has too many archive entries.");

                foreach (ZipEntry entry in archive)
                {
                    if (entry.IsDirectory)
                        continue;

                    string path = NormalizePath(entry.FileName);
                    if (!path.StartsWith(AssetRoot, StringComparison.OrdinalIgnoreCase) || path.Equals(AssetRoot, StringComparison.OrdinalIgnoreCase))
                        continue;
                    if (entry.UsesEncryption)
                        throw new InvalidDataException("Encrypted NKHook .nkh archives are not supported.");
                    long perFileLimit = IsJsonPath(path) ? MaxFileBytes : (64L << 20);
                    if (result.Count >= MaxFiles || entry.UncompressedSize < 0 || entry.UncompressedSize > perFileLimit
                        || total + entry.UncompressedSize > MaxTotalBytes)
                        throw new InvalidDataException("NKHook asset exceeds the per-file or total import size limit.");
                    if (result.ContainsKey(path))
                        throw new InvalidDataException("Duplicate asset path in NKHook mod: " + path);

                    byte[] bytes;
                    using (Stream stream = entry.OpenReader())
                    using (var memory = new MemoryStream((int)entry.UncompressedSize))
                    {
                        CopyLimited(stream, memory, perFileLimit);
                        bytes = memory.ToArray();
                    }
                    if (bytes.LongLength != entry.UncompressedSize)
                        throw new InvalidDataException("Truncated asset file: " + path);

                    if (IsJsonPath(path))
                    {
                        string text = StrictUtf8.GetString(bytes);
                        if (text.Length > 0 && text[0] == '\ufeff') text = text.Substring(1);
                        if (!JSON_Reader.IsValidJson(text))
                            throw new InvalidDataException("Invalid JSON in NKHook mod: " + path);
                    }

                    total += bytes.LongLength;
                    result.Add(path, bytes);
                }
            }

            if (result.Count == 0)
                throw new InvalidDataException("No game assets found under Assets/ in this .nkh.");
            return result;
        }

        public static int ImportAssets(Dictionary<string, byte[]> files, string projectRoot)
        {
            if (files == null || files.Count == 0)
                throw new InvalidDataException("No game assets were selected for import.");
            if (CurrentProjectVariables.ModifiedFiles == null)
                CurrentProjectVariables.ModifiedFiles = new List<string>();

            string root = Path.GetFullPath(projectRoot).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                + Path.DirectorySeparatorChar;
            var destinations = new Dictionary<string, byte[]>(StringComparer.OrdinalIgnoreCase);
            long total = 0;
            foreach (KeyValuePair<string, byte[]> item in files)
            {
                string path = NormalizePath(item.Key);
                if (!path.StartsWith(AssetRoot, StringComparison.OrdinalIgnoreCase) || path.Equals(AssetRoot, StringComparison.OrdinalIgnoreCase))
                    throw new InvalidDataException("Unsupported game asset path: " + path);
                if (IsJsonPath(path))
                {
                    string text = StrictUtf8.GetString(item.Value);
                    if (text.Length > 0 && text[0] == '\ufeff') text = text.Substring(1);
                    if (!JSON_Reader.IsValidJson(text))
                        throw new InvalidDataException("Invalid JSON in NKHook mod: " + path);
                }
                total += item.Value.LongLength;
                long perFileLimit = IsJsonPath(path) ? MaxFileBytes : (64L << 20);
                if (item.Value.LongLength > perFileLimit || total > MaxTotalBytes)
                    throw new InvalidDataException("Mod assets exceed the per-file or total import size limit.");
                string destination = Path.GetFullPath(Path.Combine(root, path.Replace('/', Path.DirectorySeparatorChar)));
                if (!destination.StartsWith(root, StringComparison.OrdinalIgnoreCase))
                    throw new InvalidDataException("Unsafe path in NKHook mod: " + path);
                destinations.Add(destination, item.Value);
            }

            // Keep the previous contents in memory so a failed batch can be rolled back.
            var previous = new Dictionary<string, byte[]>(StringComparer.OrdinalIgnoreCase);
            var created = new List<string>();
            var oldModified = new List<string>(CurrentProjectVariables.ModifiedFiles);
            try
            {
                foreach (KeyValuePair<string, byte[]> item in destinations)
                {
                    string directory = Path.GetDirectoryName(item.Key);
                    if (!Directory.Exists(directory)) Directory.CreateDirectory(directory);
                    if (File.Exists(item.Key)) previous.Add(item.Key, File.ReadAllBytes(item.Key));
                    else created.Add(item.Key);
                    File.WriteAllBytes(item.Key, item.Value);
                }

                foreach (string path in destinations.Keys)
                {
                    if (!CurrentProjectVariables.ModifiedFiles.Contains(path))
                        CurrentProjectVariables.ModifiedFiles.Add(path);
                }
                ProjectHandler.SaveProject();
                return destinations.Count;
            }
            catch
            {
                foreach (KeyValuePair<string, byte[]> item in previous)
                {
                    try { File.WriteAllBytes(item.Key, item.Value); } catch { }
                }
                foreach (string path in created)
                {
                    try { if (File.Exists(path)) File.Delete(path); } catch { }
                }
                CurrentProjectVariables.ModifiedFiles = oldModified;
                try { ProjectHandler.SaveProject(); } catch { }
                throw;
            }
        }

        public static List<string> GetChangedAssets(string projectRoot, IEnumerable<string> modifiedFiles, string originalJet)
        {
            string root = Path.GetFullPath(projectRoot).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                + Path.DirectorySeparatorChar;
            var changed = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            if (modifiedFiles != null)
            {
                foreach (string file in modifiedFiles)
                {
                    if (string.IsNullOrWhiteSpace(file)) continue;
                    string full;
                    try { full = Path.GetFullPath(file); } catch { continue; }
                    if (full.StartsWith(root, StringComparison.OrdinalIgnoreCase) && File.Exists(full)
                        && IsAssetPath(full.Substring(root.Length).Replace('\\', '/')))
                        changed.Add(full);
                }
            }

            // New files have no matching entry in the base .jet, so include them too.
            var baseEntries = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
            bool baselineAvailable = false;
            if (File.Exists(originalJet))
            {
                try
                {
                    using (ZipFile backup = ZipFile.Read(originalJet))
                    {
                        backup.Password = CurrentProjectVariables.JetPassword;
                        foreach (ZipEntry entry in backup)
                        {
                            if (!entry.IsDirectory)
                                baseEntries.Add(NormalizePath(entry.FileName));
                        }
                    }
                    baselineAvailable = true;
                }
                catch
                {
                    // Still allow explicitly tracked edits when the optional backup is unavailable.
                }
            }

            string assetDirectory = Path.Combine(root, "Assets");
            if (Directory.Exists(assetDirectory))
            {
                foreach (string file in Directory.GetFiles(assetDirectory, "*", SearchOption.AllDirectories))
                {
                    string relative = file.Substring(root.Length).Replace('\\', '/');
                    if (baselineAvailable && IsAssetPath(relative) && !baseEntries.Contains(NormalizePath(relative)))
                        changed.Add(Path.GetFullPath(file));
                }
            }

            return changed.OrderBy(path => path, StringComparer.OrdinalIgnoreCase).ToList();
        }

        public static void WriteMod(string destination, IEnumerable<string> files, string name,
            string version, string author, string description, string projectRoot)
        {
            string root = Path.GetFullPath(projectRoot).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                + Path.DirectorySeparatorChar;
            var content = new Dictionary<string, byte[]>(StringComparer.OrdinalIgnoreCase);
            long total = 0;
            foreach (string file in files)
            {
                string full = Path.GetFullPath(file);
                if (!full.StartsWith(root, StringComparison.OrdinalIgnoreCase) || !File.Exists(full))
                    continue;
                string relative = NormalizePath(full.Substring(root.Length).Replace('\\', '/'));
                if (!IsAssetPath(relative)) continue;
                var info = new FileInfo(full);
                long perFileLimit = IsJsonPath(relative) ? MaxFileBytes : (64L << 20);
                if (info.Length > perFileLimit || (total += info.Length) > MaxTotalBytes)
                    throw new InvalidDataException("Mod assets exceed the per-file or total export size limit.");
                byte[] bytes = File.ReadAllBytes(full);
                if (IsJsonPath(relative))
                {
                    string text = StrictUtf8.GetString(bytes);
                    if (text.Length > 0 && text[0] == '\ufeff') text = text.Substring(1);
                    if (!JSON_Reader.IsValidJson(text))
                        throw new InvalidDataException("Invalid JSON: " + relative);
                }
                content.Add(relative, bytes);
            }
            if (content.Count == 0)
                throw new InvalidDataException("No changed or added game assets to export. Save an edit or import a mod first.");

            var manifest = new Manifest
            {
                Name = Clean(name, "BTD5 mod", 80),
                Version = Clean(version, "1.0.0", 40),
                LoadOrder = "ANY",
                Description = CleanOptional(description, 1000),
                Authors = string.IsNullOrWhiteSpace(author)
                    ? null : new List<string> { Clean(author, "", 80) }
            };
            string json = JsonConvert.SerializeObject(manifest, Formatting.None,
                new JsonSerializerSettings { NullValueHandling = NullValueHandling.Ignore });
            using (var archive = new ZipFile())
            {
                archive.AddEntry("modinfo.json", json);
                foreach (KeyValuePair<string, byte[]> item in content)
                    archive.AddEntry(item.Key, item.Value);
                archive.Save(destination);
            }
        }

        private static string NormalizePath(string path)
        {
            string normalized = (path ?? "").Replace('\\', '/');
            if (normalized.Length == 0 || normalized.StartsWith("/") || normalized.Contains(":")
                || normalized.Contains("//") || normalized.Length > 512)
                throw new InvalidDataException("Unsafe path in NKHook mod: " + normalized);
            string[] segments = normalized.Split('/');
            if (segments.Any(segment => segment.Length == 0 || segment == "." || segment == ".."
                || segment.Trim() == "." || segment.Trim() == ".."))
                throw new InvalidDataException("Unsafe path in NKHook mod: " + normalized);
            return normalized;
        }

        private static bool IsAssetPath(string path)
        {
            return path.StartsWith(AssetRoot, StringComparison.OrdinalIgnoreCase) && !path.Equals(AssetRoot, StringComparison.OrdinalIgnoreCase);
        }

        private static bool IsJsonPath(string path)
        {
            string value = path.ToLowerInvariant();
            return value.EndsWith(".json") || value.EndsWith(".tower") || value.EndsWith(".bloon")
                || value.EndsWith(".weapon") || value.EndsWith(".upgrades");
        }

        private static void CopyLimited(Stream input, Stream output, long limit)
        {
            byte[] buffer = new byte[16384];
            long copied = 0;
            for (int count; (count = input.Read(buffer, 0, buffer.Length)) != 0;)
            {
                copied += count;
                if (copied > limit) throw new InvalidDataException("NKHook asset exceeds the size limit.");
                output.Write(buffer, 0, count);
            }
        }

        private static string Clean(string value, string fallback, int max)
        {
            string text = string.IsNullOrWhiteSpace(value) ? fallback : value.Trim();
            return text.Length <= max ? text : text.Substring(0, max);
        }

        private static string CleanOptional(string value, int max)
        {
            if (string.IsNullOrWhiteSpace(value)) return null;
            string text = value.Trim();
            return text.Length <= max ? text : text.Substring(0, max);
        }
    }
}
