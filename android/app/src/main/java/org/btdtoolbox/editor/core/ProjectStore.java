package org.btdtoolbox.editor.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.nio.charset.StandardCharsets.UTF_8;

/** App-private projects. Call from the serial I/O worker, not the UI thread. */
public final class ProjectStore {
    private static final String INDEX = "index.json";
    private static final String INFO = "project.json";
    private static final Type INDEX_TYPE = new TypeToken<LinkedHashMap<String, UUID>>() {}.getType();
    // Nulls are meaningful: directories in the index, deleted files in the change set.
    private static final Gson JSON = new GsonBuilder().disableJdkUnsafe().serializeNulls().create();
    private final File root;

    public ProjectStore(File filesDir) {
        root = new File(filesDir, "projects");
    }

    public List<Project.Info> list() throws IOException {
        List<Project.Info> projects = new ArrayList<>();
        if (!root.exists()) return projects;
        File[] folders = root.listFiles();
        if (folders == null) throw new IOException("Cannot list projects.");
        for (File folder : folders) {
            if (folder.getName().startsWith(".pending-")) {
                remove(folder); // Interrupted import or delete.
            } else if (new File(folder, INFO).isFile()) {
                projects.add(read(folder, INFO, Project.Info.class));
            }
        }
        projects.sort((a, b) -> Long.compare(b.updated, a.updated));
        return projects;
    }

    public Project open(UUID id) throws IOException {
        File dir = new File(root, id.toString());
        Project.Info info = read(dir, INFO, Project.Info.class);
        Map<String, UUID> index = read(dir, INDEX, INDEX_TYPE);
        return new Project(dir, index, info);
    }

    public Project importJet(InputStream input, String name, Game game, String password) throws IOException {
        name = projectName(name);
        UUID id = UUID.randomUUID();
        File staging = new File(root, ".pending-" + id);
        File dir = new File(root, id.toString());
        if (!staging.mkdirs()) throw new IOException("Could not create project folder.");
        char[] key = game.password(password);
        try {
            JetArchive.Contents archive = JetArchive.unpack(input, staging, key);
            Project.Info info = new Project.Info(id, name, game, archive.encrypted,
                    archive.encrypted && !password.isEmpty(), archive.files, new LinkedHashMap<>());
            write(staging, INDEX, archive.entries);
            write(staging, INFO, info);
            if (!staging.renameTo(dir)) throw new IOException("Could not finish importing the project.");
            return new Project(dir, archive.entries, info);
        } finally {
            Arrays.fill(key, '\0');
            if (staging.exists()) remove(staging);
        }
    }

    public void delete(UUID id) throws IOException {
        File dir = new File(root, id.toString());
        File trash = new File(root, ".pending-" + id);
        if (!dir.renameTo(trash)) throw new IOException("Could not delete this project.");
        remove(trash);
    }

    static String projectName(String name) throws IOException {
        String trimmed = name.trim();
        if (trimmed.isEmpty() || trimmed.length() > 80) {
            throw new IOException("Use a project name between 1 and 80 characters.");
        }
        return trimmed;
    }

    static void save(File dir, Project.Info previous, Project.Info next) throws IOException {
        Project.Info disk = read(dir, INFO, Project.Info.class);
        if (disk.updated != previous.updated) throw new IOException("Project has changed. Reopen it to continue.");
        next.updated = Math.max(previous.updated + 1, next.updated);
        write(dir, INFO, next);
    }

    private static void write(File dir, String name, Object data) throws IOException {
        File temp = new File(dir, name + ".tmp");
        try (FileOutputStream stream = new FileOutputStream(temp);
             Writer writer = new OutputStreamWriter(stream, UTF_8)) {
            JSON.toJson(data, writer);
            writer.flush();
            stream.getFD().sync();
        } catch (JsonParseException e) {
            throw new IOException("Could not write project metadata.", e);
        }
        // Same-directory rename is atomic on Android. Never truncate the live change set.
        if (!temp.renameTo(new File(dir, name))) throw new IOException("Could not save project metadata.");
    }

    private static <T> T read(File dir, String name, Type type) throws IOException {
        try (Reader reader = new InputStreamReader(new FileInputStream(new File(dir, name)), UTF_8)) {
            T result = JSON.fromJson(reader, type);
            if (result == null) throw new IOException("Missing project metadata.");
            return result;
        } catch (JsonParseException e) {
            throw new IOException("Invalid project metadata.", e);
        }
    }

    private static void remove(File dir) throws IOException {
        // A project directory contains only our own flat UUID blobs and metadata.
        File[] files = dir.listFiles();
        if (files == null) throw new IOException("Cannot access the project folder.");
        for (File file : files) {
            if (!file.delete()) throw new IOException("Could not remove a project file.");
        }
        if (!dir.delete()) throw new IOException("Could not remove the project folder.");
    }
}
