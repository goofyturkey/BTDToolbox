package org.btdtoolbox.editor.core;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;

/** A snapshot of the imported index plus a copy-on-write overlay. Edits return a new snapshot. */
public final class Project {
    public static final int MAX_TEXT = 2 << 20;
    public enum Status { ORIGINAL, EDITED, ADDED, DELETED }

    public static final class Info {
        public final UUID id;
        public final String name;
        public final Game game;
        public final boolean encrypted;
        public final boolean customPassword;
        public final int fileCount;
        long updated = System.currentTimeMillis();
        private final Map<String, UUID> changes;

        // Gson needs a constructor on Android; don't depend on sun.misc.Unsafe.
        @SuppressWarnings("unused")
        private Info() {
            this(null, null, null, false, false, 0, null);
        }

        Info(UUID id, String name, Game game, boolean encrypted, boolean customPassword,
             int fileCount, Map<String, UUID> changes) {
            this.id = id;
            this.name = name;
            this.game = game;
            this.encrypted = encrypted;
            this.customPassword = customPassword;
            this.fileCount = fileCount;
            this.changes = changes;
        }

        public int changedCount() {
            return changes.size();
        }
    }

    public final Info info;
    final Set<String> paths;
    private final File directory;
    private final Map<String, UUID> originals;

    Project(File directory, Map<String, UUID> originals, Info info) {
        this.directory = directory;
        this.originals = originals;
        this.info = info;
        paths = new LinkedHashSet<>(originals.keySet());
        paths.addAll(info.changes.keySet());
    }

    public boolean contains(String path) {
        return paths.contains(path);
    }

    public Status status(String path) {
        if (!info.changes.containsKey(path)) return Status.ORIGINAL;
        if (info.changes.get(path) == null) return Status.DELETED;
        return originals.containsKey(path) ? Status.EDITED : Status.ADDED;
    }

    /** Empty filter lists one folder. Search and the changes view work across the entire project. */
    public List<String> browse(String folder, String filter, boolean changedOnly) {
        String query = filter.trim().toLowerCase(Locale.ROOT);
        Set<String> found = new HashSet<>();
        for (String path : paths) {
            if (changedOnly && status(path) == Status.ORIGINAL) continue;
            if (!changedOnly && status(path) == Status.DELETED) continue;
            if (changedOnly || !query.isEmpty()) {
                if (!path.endsWith("/") && path.toLowerCase(Locale.ROOT).contains(query)) found.add(path);
            } else if (path.startsWith(folder) && !path.equals(folder)) {
                int slash = path.indexOf('/', folder.length());
                found.add(slash == -1 ? path : path.substring(0, slash + 1));
            }
        }
        List<String> sorted = new ArrayList<>(found);
        Collections.sort(sorted, (a, b) -> {
            int group = Boolean.compare(b.endsWith("/"), a.endsWith("/"));
            return group != 0 ? group : a.compareToIgnoreCase(b);
        });
        return sorted;
    }

    private UUID current(String path) {
        return info.changes.containsKey(path) ? info.changes.get(path) : originals.get(path);
    }

    File file(String path, boolean original) throws IOException {
        UUID id = original ? originals.get(path) : current(path);
        if (id == null) throw new IOException("File not found in this project: " + path);
        return new File(directory, id.toString());
    }

    public String readText(String path, boolean original) throws IOException {
        File data = file(path, original);
        if (data.length() > MAX_TEXT) throw new IOException("Files over 2 MiB are preserved but cannot be edited.");
        try (DataInputStream in = new DataInputStream(new FileInputStream(data))) {
            byte[] bytes = new byte[(int) data.length()];
            in.readFully(bytes);
            String text = UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (text.indexOf('\0') >= 0) throw new CharacterCodingException();
            return text.startsWith("\ufeff") ? text.substring(1) : text;
        } catch (CharacterCodingException e) {
            throw new IOException("Binary or non-UTF-8 file. Its bytes will be preserved on export.", e);
        }
    }

    /** Apply a validated NKHook asset batch as one project revision. */
    public Project importModFiles(Map<String, File> files) throws IOException {
        if (files.isEmpty() || files.size() > JetArchive.MAX_ENTRIES) {
            throw new IOException("No supported game assets to import.");
        }
        Map<String, UUID> changes = new LinkedHashMap<>(info.changes);
        List<UUID> created = new ArrayList<>();
        long total = 0;
        try {
            for (Map.Entry<String, File> entry : files.entrySet()) {
                String path = JetArchive.path(entry.getKey());
                File staged = entry.getValue();
                if (!path.startsWith("Assets/") || path.equals("Assets/") || path.endsWith("/")) {
                    throw new IOException("Not a game asset path: " + path);
                }
                long size = staged.length();
                long perFileLimit = JsonTools.isJson(path) ? MAX_TEXT : (64L << 20);
                if (size > perFileLimit || (total += size) > JetArchive.MAX_EXPANDED) {
                    throw new IOException("Mod assets exceed the per-file or total import size limit.");
                }
                if (JsonTools.isJson(path)) {
                    byte[] data = new byte[(int) size];
                    try (DataInputStream in = new DataInputStream(new FileInputStream(staged))) {
                        in.readFully(data);
                    }
                    String text;
                    try {
                        text = UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
                    } catch (CharacterCodingException e) {
                        throw new IOException("NKHook JSON is not valid UTF-8: " + path, e);
                    }
                    if (text.indexOf('\0') >= 0) throw new IOException("Invalid text in NKHook JSON: " + path);
                    JsonTools.validate(text.startsWith("\ufeff") ? text.substring(1) : text);
                }
                JetArchive.checkParents(path, originals);
                JetArchive.checkParents(path, changes);
                for (String existing : paths) {
                    if (status(existing) == Status.DELETED || existing.equals(path)) continue;
                    boolean existingFileIsParent = !existing.endsWith("/") && path.startsWith(existing + "/");
                    boolean incomingFileIsParent = existing.equals(path + "/")
                            || (!existing.endsWith("/") && existing.startsWith(path + "/"));
                    if (existingFileIsParent || incomingFileIsParent) {
                        throw new IOException("An existing file or folder conflicts with this asset path: " + path);
                    }
                }
                UUID blob = UUID.randomUUID();
                File dataFile = new File(directory, blob.toString());
                created.add(blob);
                try (InputStream in = new FileInputStream(staged); FileOutputStream out = new FileOutputStream(dataFile)) {
                    if (JetArchive.copy(in, out, perFileLimit) != size) throw new IOException("Truncated asset: " + path);
                    out.getFD().sync();
                }
                changes.put(path, blob);
            }
            return commit(info.name, changes);
        } catch (IOException | RuntimeException e) {
            for (UUID id : created) new File(directory, id.toString()).delete();
            throw e;
        }
    }

    public Project saveText(String path, String text) throws IOException {
        if (text.indexOf('\0') >= 0 || !UTF_8.newEncoder().canEncode(text)) {
            throw new IOException("The editor only supports UTF-8 text.");
        }
        if (JsonTools.isJson(path)) JsonTools.validate(text);
        if (originals.containsKey(path) && text.equals(readText(path, true))) return restore(path);
        try (InputStream in = new FileInputStream(file(path, false))) {
            if (in.read() == 0xef && in.read() == 0xbb && in.read() == 0xbf) text = "\ufeff" + text;
        }
        return write(path, new ByteArrayInputStream(text.getBytes(UTF_8)), MAX_TEXT);
    }

    public Project add(String path, InputStream input) throws IOException {
        return write(newPath(path), input, JetArchive.MAX_ARCHIVE);
    }

    private Project write(String path, InputStream input, long limit) throws IOException {
        UUID id = UUID.randomUUID();
        File data = new File(directory, id.toString());
        try {
            try (FileOutputStream out = new FileOutputStream(data)) {
                JetArchive.copy(input, out, limit);
                out.getFD().sync();
            }
            Map<String, UUID> changes = new LinkedHashMap<>(info.changes);
            changes.put(path, id);
            return commit(info.name, changes);
        } catch (IOException e) {
            data.delete();
            throw e;
        }
    }

    private String newPath(String raw) throws IOException {
        String path = JetArchive.path(raw.trim());
        if (path.endsWith("/") || paths.contains(path)) throw new IOException("Choose a new file name.");
        if (paths.size() >= JetArchive.MAX_ENTRIES) throw new IOException("Too many files in the project.");
        JetArchive.checkParents(path, originals);
        JetArchive.checkParents(path, info.changes);
        for (String existing : paths) {
            if (existing.startsWith(path + "/")) throw new IOException("A folder already uses that name.");
        }
        return path;
    }

    public Project copy(String source, String destination, boolean move) throws IOException {
        UUID blob = current(source);
        if (blob == null) throw new IOException("No file to copy.");
        Map<String, UUID> changes = new LinkedHashMap<>(info.changes);
        changes.put(newPath(destination), blob);
        if (move) markDeleted(changes, source);
        return commit(info.name, changes);
    }

    public Project delete(String path) throws IOException {
        if (current(path) == null) throw new IOException("No file to delete.");
        Map<String, UUID> changes = new LinkedHashMap<>(info.changes);
        markDeleted(changes, path);
        return commit(info.name, changes);
    }

    private void markDeleted(Map<String, UUID> changes, String path) {
        if (originals.containsKey(path)) changes.put(path, null);
        else changes.remove(path);
    }

    public Project restore(String path) throws IOException {
        Map<String, UUID> changes = new LinkedHashMap<>(info.changes);
        changes.remove(path);
        return commit(info.name, changes);
    }

    public Project rename(String name) throws IOException {
        return commit(ProjectStore.projectName(name), info.changes);
    }

    private Project commit(String name, Map<String, UUID> changes) throws IOException {
        int count = 0;
        for (String path : originals.keySet()) if (!path.endsWith("/")) count++;
        for (Map.Entry<String, UUID> edit : changes.entrySet()) {
            if (edit.getValue() == null) count--;
            else if (!originals.containsKey(edit.getKey())) count++;
        }
        Info next = new Info(info.id, name, info.game, info.encrypted, info.customPassword, count, changes);
        ProjectStore.save(directory, info, next);
        // Copies can share a blob. Collect superseded revisions only after the metadata swap.
        Set<UUID> unused = new HashSet<>(info.changes.values());
        unused.remove(null);
        for (UUID id : changes.values()) unused.remove(id);
        for (UUID id : originals.values()) unused.remove(id);
        for (UUID id : unused) new File(directory, id.toString()).delete();
        return new Project(directory, originals, next);
    }

    public Map<String, String> validateAll() throws IOException {
        Map<String, String> errors = new LinkedHashMap<>();
        for (String path : paths) {
            if (status(path) == Status.DELETED || !JsonTools.isJson(path)) continue;
            File data = file(path, false);
            if (data.length() > MAX_TEXT) {
                errors.put(path, "Over 2 MiB; validation skipped.");
                continue;
            }
            try (Reader reader = new InputStreamReader(new FileInputStream(data), UTF_8.newDecoder())) {
                JsonTools.validate(reader);
            } catch (IOException e) {
                String reason = e.getMessage() == null ? "Cannot read file" : e.getMessage().split("\n", 2)[0];
                errors.put(path, reason.substring(0, Math.min(reason.length(), 300)));
            }
        }
        return errors;
    }

    public void export(OutputStream destination, boolean encrypt, String password) throws IOException {
        if (encrypt && password.isEmpty() && (info.customPassword || info.game == Game.BTDB)) {
            throw new IOException("Enter the password to use for export.");
        }
        char[] key = encrypt ? info.game.password(password) : new char[0];
        try {
            JetArchive.pack(this, destination, key);
        } finally {
            Arrays.fill(key, '\0');
        }
    }
}
