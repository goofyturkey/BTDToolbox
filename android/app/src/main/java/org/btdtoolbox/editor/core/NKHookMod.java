package org.btdtoolbox.editor.core;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.io.outputstream.ZipOutputStream;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.CompressionMethod;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Converts mod assets between current NKHook .nkh archives and BTD5 .jet projects. */
public final class NKHookMod {
    private static final int MAX_FILES = JetArchive.MAX_ENTRIES;
    private static final long MAX_TOTAL_ASSETS = JetArchive.MAX_EXPANDED;
    private static final long MAX_ASSET = 64L << 20;
    private static final String ASSET_ROOT = "Assets/";
    private static final Gson GSON = new Gson();

    public static final class ImportPlan implements AutoCloseable {
        public final Map<String, File> files;
        private final File staging;

        private ImportPlan(File staging, Map<String, File> files) {
            this.staging = staging;
            this.files = files;
        }

        @Override public void close() {
            remove(staging);
        }
    }

    private NKHookMod() {}

    /** Stage game assets under Assets/ on disk; modinfo.json and unrelated files are ignored. */
    public static ImportPlan read(InputStream source, File temporaryDirectory) throws IOException {
        File staging = new File(temporaryDirectory, "nkh-import-" + UUID.randomUUID());
        if (!staging.mkdirs()) throw new IOException("Could not create temporary NKHook import folder.");
        boolean keep = false;
        try {
            File archive = new File(staging, "source.nkh");
            try (OutputStream out = new FileOutputStream(archive)) {
                JetArchive.copy(source, out, JetArchive.MAX_ARCHIVE);
            }
            Map<String, File> files = new LinkedHashMap<>();
            Set<String> normalizedPaths = new HashSet<>();
            long total = 0;
            try (ZipFile zip = new ZipFile(archive)) {
                if (zip.isSplitArchive()) throw new IOException("Split NKHook archives are not supported.");
                List<FileHeader> headers = zip.getFileHeaders();
                if (headers.size() > JetArchive.MAX_ENTRIES) {
                    throw new IOException("This NKHook mod has too many archive entries.");
                }
                for (FileHeader header : headers) {
                    if (header.isDirectory()) continue;
                    String path = JetArchive.path(header.getFileName());
                    if (!path.startsWith(ASSET_ROOT) || path.equals(ASSET_ROOT)) continue;
                    if (header.isEncrypted()) throw new IOException("Encrypted NKHook mod archives are not supported.");
                    if (!normalizedPaths.add(path.toLowerCase(Locale.ROOT))) {
                        throw new IOException("Duplicate asset path in NKHook mod: " + path);
                    }
                    if (files.size() >= MAX_FILES) throw new IOException("This NKHook mod has too many asset files.");
                    long size = header.getUncompressedSize();
                    long perFileLimit = JsonTools.isJson(path) ? Project.MAX_TEXT : MAX_ASSET;
                    if (size < 0 || size > perFileLimit || size > MAX_TOTAL_ASSETS - total) {
                        throw new IOException("A mod asset exceeds the per-file or total import size limit.");
                    }
                    File staged = new File(staging, UUID.randomUUID().toString());
                    ByteArrayOutputStream json = JsonTools.isJson(path) ? new ByteArrayOutputStream((int) size) : null;
                    try (InputStream in = zip.getInputStream(header);
                         OutputStream out = new FileOutputStream(staged)) {
                        OutputStream target = json == null ? out : new TeeOutputStream(out, json);
                        if (JetArchive.copy(in, target, perFileLimit) != size) {
                            throw new IOException("Truncated asset file: " + path);
                        }
                    }
                    if (json != null) {
                        String text = new String(json.toByteArray(), StandardCharsets.UTF_8);
                        JsonTools.validate(text.startsWith("\ufeff") ? text.substring(1) : text);
                    }
                    files.put(path, staged);
                    total += size;
                }
            }
            if (!archive.delete()) throw new IOException("Could not remove temporary NKHook archive.");
            if (files.isEmpty()) throw new IOException("No game assets found under Assets/ in this .nkh.");
            keep = true;
            return new ImportPlan(staging, files);
        } finally {
            if (!keep) remove(staging);
        }
    }

    /** Export changed/added game assets as an NKHook ZIP with the required modinfo.json. */
    public static int write(Project project, OutputStream destination,
                            String name, String version, String author, String description) throws IOException {
        JsonObject manifest = new JsonObject();
        manifest.addProperty("name", clean(name, "BTD5 mod", 80));
        manifest.addProperty("version", clean(version, "1.0.0", 40));
        String authorName = author == null ? "" : author.trim();
        if (!authorName.isEmpty()) {
            com.google.gson.JsonArray authors = new com.google.gson.JsonArray();
            authors.add(authorName.substring(0, Math.min(authorName.length(), 80)));
            manifest.add("authors", authors);
        }
        String detail = description == null ? "" : description.trim();
        if (!detail.isEmpty()) manifest.addProperty("description", detail.substring(0, Math.min(detail.length(), 1000)));
        manifest.addProperty("load_order", "ANY");

        int count = 0;
        try (ZipOutputStream zip = new ZipOutputStream(destination)) {
            put(zip, "modinfo.json", GSON.toJson(manifest).getBytes(StandardCharsets.UTF_8));
            long total = 0;
            for (String path : project.paths) {
                if (!path.startsWith(ASSET_ROOT) || path.equals(ASSET_ROOT) || path.endsWith("/")) continue;
                Project.Status status = project.status(path);
                if (status != Project.Status.EDITED && status != Project.Status.ADDED) continue;
                File file = project.file(path, false);
                long perFileLimit = JsonTools.isJson(path) ? Project.MAX_TEXT : MAX_ASSET;
                if (file.length() > perFileLimit || (total += file.length()) > MAX_TOTAL_ASSETS) {
                    throw new IOException("Mod assets exceed the per-file or total export size limit.");
                }
                ZipParameters params = new ZipParameters();
                params.setFileNameInZip(path);
                params.setCompressionMethod(CompressionMethod.DEFLATE);
                zip.putNextEntry(params);
                try (InputStream in = new FileInputStream(file)) {
                    JetArchive.copy(in, zip, perFileLimit);
                }
                zip.closeEntry();
                count++;
            }
            if (count == 0) throw new IOException("No changed or added game assets to export. Import or save a project edit first.");
        }
        return count;
    }

    private static void put(ZipOutputStream zip, String path, byte[] content) throws IOException {
        ZipParameters params = new ZipParameters();
        params.setFileNameInZip(path);
        params.setCompressionMethod(CompressionMethod.DEFLATE);
        zip.putNextEntry(params);
        zip.write(content);
        zip.closeEntry();
    }

    private static String clean(String input, String fallback, int max) {
        if (input == null || input.trim().isEmpty()) return fallback;
        String value = input.trim();
        return value.substring(0, Math.min(value.length(), max));
    }

    private static void remove(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) remove(child);
        file.delete();
    }

    private static final class TeeOutputStream extends OutputStream {
        private final OutputStream first;
        private final OutputStream second;

        TeeOutputStream(OutputStream first, OutputStream second) {
            this.first = first;
            this.second = second;
        }

        @Override public void write(int value) throws IOException {
            first.write(value);
            second.write(value);
        }

        @Override public void write(byte[] bytes, int offset, int length) throws IOException {
            first.write(bytes, offset, length);
            second.write(bytes, offset, length);
        }

        @Override public void flush() throws IOException {
            first.flush();
            second.flush();
        }
    }
}
