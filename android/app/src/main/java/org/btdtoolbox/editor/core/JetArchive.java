package org.btdtoolbox.editor.core;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.exception.ZipException;
import net.lingala.zip4j.io.outputstream.ZipOutputStream;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.CompressionMethod;
import net.lingala.zip4j.model.enums.EncryptionMethod;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The ZipForm equivalent. Archive paths are keys, never local filesystem paths. */
final class JetArchive {
    static final int MAX_ENTRIES = 16000;
    static final long MAX_ARCHIVE = 256L << 20;
    static final long MAX_EXPANDED = 512L << 20;

    static final class Contents {
        // An explicit empty directory has a trailing slash and no data blob.
        final Map<String, UUID> entries = new LinkedHashMap<>();
        boolean encrypted;
        int files;
    }

    static String path(String raw) throws IOException {
        String path = raw.replace('\\', '/');
        if (path.trim().isEmpty() || path.startsWith("/") || path.length() > 512
                || path.contains(":") || path.contains("//")) {
            throw new IOException("Invalid archive path: " + path);
        }
        for (int i = 0; i < path.length(); i++) {
            if (Character.isISOControl(path.charAt(i))) throw new IOException("Invalid file name.");
        }
        for (String part : path.split("/")) {
            if (part.trim().equals(".") || part.trim().equals("..") || part.trim().isEmpty()) {
                throw new IOException("Unsafe archive path: " + path);
            }
        }
        return path;
    }

    static void checkParents(String path, Map<String, UUID> entries) throws IOException {
        for (int i = path.indexOf('/'); i >= 0; i = path.indexOf('/', i + 1)) {
            if (entries.containsKey(path.substring(0, i))) {
                throw new IOException("A file is also used as a folder: " + path.substring(0, i));
            }
        }
    }

    static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buffer = new byte[16384];
        long written = 0;
        for (int n; (n = in.read(buffer)) != -1; ) {
            written += n;
            if (written > limit) throw new IOException("File or archive exceeds the size limit.");
            out.write(buffer, 0, n);
        }
        return written;
    }

    static Contents unpack(InputStream source, File staging, char[] password) throws IOException {
        // A document provider may give us a pipe. Stage a seekable copy so that we can
        // check the central directory, including archives with data descriptors.
        File archive = new File(staging, "source.jet");
        try (OutputStream out = new FileOutputStream(archive)) {
            copy(source, out, MAX_ARCHIVE);
        }
        Contents contents = new Contents();
        try (ZipFile zip = new ZipFile(archive, password)) {
            List<FileHeader> headers = zip.getFileHeaders();
            if (zip.isSplitArchive() || headers.size() > MAX_ENTRIES) {
                throw new IOException("Select a single .jet with at most " + MAX_ENTRIES + " entries.");
            }
            long remaining = MAX_EXPANDED;
            for (FileHeader header : headers) {
                String key = path(header.getFileName());
                if (header.isDirectory() && !key.endsWith("/")) key += "/";
                if (contents.entries.containsKey(key)) throw new IOException("Duplicate entry: " + key);
                long size = header.getUncompressedSize();
                if (size < 0 || size > remaining) throw new IOException("Expanded project exceeds 512 MiB.");
                if (header.isDirectory()) {
                    if (size != 0) throw new IOException("Invalid folder entry: " + key);
                    contents.entries.put(key, null);
                    continue;
                }
                if (header.isEncrypted()) {
                    if (header.getEncryptionMethod() != EncryptionMethod.ZIP_STANDARD) {
                        throw new IOException("Only standard PKZIP encryption is supported for .jet files.");
                    }
                    if (password.length == 0) throw new IOException("Enter this archive’s password.");
                    contents.encrypted = true;
                }
                UUID blob = UUID.randomUUID();
                try (InputStream in = zip.getInputStream(header);
                     OutputStream out = new FileOutputStream(new File(staging, blob.toString()))) {
                    if (copy(in, out, size) != size) throw new IOException("Truncated file: " + key);
                }
                // Zip4j retains even closed entry streams until close() clears its list.
                // The cached central directory remains usable for the next entry.
                zip.close();
                remaining -= size;
                contents.entries.put(key, blob);
                contents.files++;
            }
            if (contents.files == 0) throw new IOException("No files found in this .jet.");
            for (String key : contents.entries.keySet()) checkParents(key, contents.entries);
        } catch (ZipException e) {
            if (e.getType() == ZipException.Type.WRONG_PASSWORD) {
                throw new IOException("Check the game and archive password, or try an undamaged copy.", e);
            }
            throw new IOException("Could not read this .jet: " + e.getMessage(), e);
        }
        if (!archive.delete()) throw new IOException("Could not remove the temporary archive.");
        return contents;
    }

    static void pack(Project project, OutputStream destination, char[] password) throws IOException {
        if (project.info.fileCount == 0) throw new IOException("The project has no files to export.");
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(destination), password)) {
            long remaining = MAX_EXPANDED;
            for (String path : project.paths) {
                if (project.status(path) == Project.Status.DELETED) continue;
                ZipParameters params = new ZipParameters();
                params.setFileNameInZip(path);
                params.setCompressionMethod(CompressionMethod.DEFLATE);
                if (password.length > 0 && !path.endsWith("/")) {
                    // DotNetZip EncryptionAlgorithm.PkzipWeak, not AES.
                    params.setEncryptFiles(true);
                    params.setEncryptionMethod(EncryptionMethod.ZIP_STANDARD);
                }
                zip.putNextEntry(params);
                if (!path.endsWith("/")) {
                    try (InputStream in = new FileInputStream(project.file(path, false))) {
                        remaining -= copy(in, zip, remaining);
                    }
                }
                zip.closeEntry();
            }
        }
    }
}
