using Ionic.Zip;
using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;

namespace BTDToolbox.Classes
{
    /// <summary>Exports the files that differ from a reference folder or ZIP/.jet archive.</summary>
    internal static class ProjectDeltaExporter
    {
        private const int MaxEntries = 16000;

        public static int Export(string projectRoot, string referencePath, string destination,
            string password, bool assetBundle)
        {
            string root = Path.GetFullPath(projectRoot).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                + Path.DirectorySeparatorChar;
            if (!Directory.Exists(root)) throw new DirectoryNotFoundException("Project folder not found: " + root);
            if (string.IsNullOrWhiteSpace(referencePath)) throw new InvalidDataException("Choose a reference ZIP, .jet, or folder.");

            Dictionary<string, string> reference = ReadReference(referencePath, password);
            var changed = new List<KeyValuePair<string, string>>();
            foreach (string file in Directory.GetFiles(root, "*", SearchOption.AllDirectories))
            {
                string fullPath = Path.GetFullPath(file);
                if (!fullPath.StartsWith(root, StringComparison.OrdinalIgnoreCase)) continue;
                string relative = NormalizePath(fullPath.Substring(root.Length).Replace('\\', '/'));
                string baselineHash;
                if (!reference.TryGetValue(relative, out baselineHash) ||
                    !string.Equals(baselineHash, HashFile(fullPath), StringComparison.Ordinal))
                {
                    changed.Add(new KeyValuePair<string, string>(relative, fullPath));
                    if (changed.Count > MaxEntries) throw new InvalidDataException("The export contains too many files.");
                }
            }
            if (changed.Count == 0) throw new InvalidDataException("No changed or added files were found against the selected reference.");

            using (var archive = new ZipFile())
            {
                if (assetBundle && !string.IsNullOrEmpty(password))
                {
                    archive.Password = password;
                    archive.Encryption = EncryptionAlgorithm.PkzipWeak;
                }
                archive.CompressionLevel = Ionic.Zlib.CompressionLevel.Level6;
                foreach (KeyValuePair<string, string> item in changed)
                {
                    int separator = item.Key.LastIndexOf('/');
                    string archiveFolder = separator < 0 ? "" : item.Key.Substring(0, separator);
                    archive.AddFile(item.Value, archiveFolder);
                }
                archive.Save(destination);
            }
            return changed.Count;
        }

        private static Dictionary<string, string> ReadReference(string path, string password)
        {
            var files = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
            if (Directory.Exists(path))
            {
                string root = Path.GetFullPath(path).TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar)
                    + Path.DirectorySeparatorChar;
                foreach (string file in Directory.GetFiles(root, "*", SearchOption.AllDirectories))
                {
                    string relative = NormalizePath(Path.GetFullPath(file).Substring(root.Length).Replace('\\', '/'));
                    AddReference(files, relative, HashFile(file));
                }
            }
            else if (File.Exists(path))
            {
                using (ZipFile archive = ZipFile.Read(path))
                {
                    archive.Password = password;
                    if (archive.Count > MaxEntries) throw new InvalidDataException("The reference archive has too many entries.");
                    foreach (ZipEntry entry in archive)
                    {
                        if (entry.IsDirectory) continue;
                        string relative = NormalizePath(entry.FileName);
                        using (Stream input = entry.UsesEncryption
                            ? entry.OpenReader(password ?? "") : entry.OpenReader())
                        using (SHA256 sha = SHA256.Create())
                            AddReference(files, relative, Hex(sha.ComputeHash(input)));
                    }
                }
            }
            else
            {
                throw new FileNotFoundException("The selected reference file or folder no longer exists.", path);
            }
            return files;
        }

        private static void AddReference(Dictionary<string, string> files, string path, string hash)
        {
            if (files.Count >= MaxEntries) throw new InvalidDataException("The reference contains too many files.");
            if (files.ContainsKey(path)) throw new InvalidDataException("Duplicate path in reference: " + path);
            files.Add(path, hash);
        }

        private static string NormalizePath(string raw)
        {
            string path = (raw ?? "").Replace('\\', '/');
            if (path.Length == 0 || path.StartsWith("/") || path.Contains(":") || path.Contains("//") || path.Length > 512)
                throw new InvalidDataException("Unsafe archive path: " + path);
            foreach (string segment in path.Split('/'))
                if (segment.Length == 0 || segment.Trim() == "." || segment.Trim() == "..")
                    throw new InvalidDataException("Unsafe archive path: " + path);
            return path;
        }

        private static string HashFile(string path)
        {
            using (Stream input = File.OpenRead(path))
            using (SHA256 sha = SHA256.Create()) return Hex(sha.ComputeHash(input));
        }

        private static string Hex(byte[] bytes)
        {
            return BitConverter.ToString(bytes).Replace("-", "");
        }
    }
}
