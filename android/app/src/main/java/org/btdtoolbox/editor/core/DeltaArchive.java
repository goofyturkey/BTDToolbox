package org.btdtoolbox.editor.core;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.CompressionMethod;
import net.lingala.zip4j.model.enums.EncryptionMethod;
import net.lingala.zip4j.io.outputstream.ZipOutputStream;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Builds ZIP/Jet overlays containing only files that differ from a reference. */
public final class DeltaArchive {
    private DeltaArchive() {}

    public static Map<String, String> hashArchive(File archive, char[] password) throws IOException {
        if (archive.length() > JetArchive.MAX_ARCHIVE) throw new IOException("Reference archive exceeds 256 MiB.");
        Map<String, String> hashes = new LinkedHashMap<>();
        long total = 0;
        try (ZipFile zip = new ZipFile(archive, password)) {
            if (zip.isSplitArchive()) throw new IOException("Split reference archives are not supported.");
            if (zip.getFileHeaders().size() > JetArchive.MAX_ENTRIES) {
                throw new IOException("Reference archive contains too many entries.");
            }
            for (FileHeader header : zip.getFileHeaders()) {
                if (header.isDirectory()) continue;
                String path = JetArchive.path(header.getFileName());
                if (header.isEncrypted() && header.getEncryptionMethod() != EncryptionMethod.ZIP_STANDARD) {
                    throw new IOException("Only standard PKZIP encryption is supported for reference archives.");
                }
                long size = header.getUncompressedSize();
                if (size < 0 || size > JetArchive.MAX_EXPANDED - total) {
                    throw new IOException("Reference archive expands beyond 512 MiB.");
                }
                String key = path.toLowerCase(Locale.ROOT);
                if (hashes.containsKey(key)) throw new IOException("Duplicate reference path: " + path);
                try (InputStream in = zip.getInputStream(header)) {
                    HashValue value = hash(in, size);
                    if (value.bytes != size) throw new IOException("Truncated reference file: " + path);
                    hashes.put(key, value.hex);
                    total += value.bytes;
                }
                // Zip4j keeps closed entry streams registered until close() clears its list.
                zip.close();
            }
        }
        return hashes;
    }

    public static int write(Project project, Map<String, String> reference, OutputStream destination,
                            boolean encrypt, String password) throws IOException {
        if (encrypt && password.isEmpty() && (project.info.customPassword || project.info.game == Game.BTDB)) {
            throw new IOException("Enter the password to use for this asset bundle.");
        }
        char[] key = encrypt ? project.info.game.password(password) : new char[0];
        int count = 0;
        long total = 0;
        try (ZipOutputStream zip = new ZipOutputStream(destination, key)) {
            for (String path : project.paths) {
                if (path.endsWith("/") || project.status(path) == Project.Status.DELETED) continue;
                File file = project.file(path, false);
                long size = file.length();
                if (size < 0 || size > JetArchive.MAX_EXPANDED - total) {
                    throw new IOException("Project assets exceed the 512 MiB export limit.");
                }
                String keyPath = path.toLowerCase(Locale.ROOT);
                String existing = reference.get(keyPath);
                try (InputStream in = new FileInputStream(file)) {
                    HashValue value = hash(in, JetArchive.MAX_EXPANDED - total);
                    if (value.bytes != size) throw new IOException("Project file changed while exporting: " + path);
                    total += value.bytes;
                    if (existing != null && existing.equals(value.hex)) continue;
                }
                ZipParameters params = new ZipParameters();
                params.setFileNameInZip(path);
                params.setCompressionMethod(CompressionMethod.DEFLATE);
                if (key.length > 0) {
                    params.setEncryptFiles(true);
                    params.setEncryptionMethod(EncryptionMethod.ZIP_STANDARD);
                }
                zip.putNextEntry(params);
                try (InputStream in = new FileInputStream(file)) {
                    if (JetArchive.copy(in, zip, size) != size) throw new IOException("Truncated project file: " + path);
                }
                zip.closeEntry();
                if (++count > JetArchive.MAX_ENTRIES) throw new IOException("Too many changed files to export.");
            }
            if (count == 0) throw new IOException("No changed or added files were found against the selected reference.");
        } finally {
            Arrays.fill(key, '\0');
        }
        return count;
    }

    public static String hashStream(InputStream in, long limit) throws IOException {
        return hash(in, limit).hex;
    }

    public static HashResult hashStreamResult(InputStream in, long limit) throws IOException {
        HashValue value = hash(in, limit);
        return new HashResult(value.bytes, value.hex);
    }

    public static final class HashResult {
        public final long bytes;
        public final String hash;
        private HashResult(long bytes, String hash) { this.bytes = bytes; this.hash = hash; }
    }

    private static HashValue hash(InputStream in, long limit) throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 is unavailable.", e);
        }
        byte[] buffer = new byte[32768];
        long bytes = 0;
        for (int n; (n = in.read(buffer)) != -1; ) {
            bytes += n;
            if (bytes > limit) throw new IOException("Reference file exceeds the size limit.");
            digest.update(buffer, 0, n);
        }
        StringBuilder hex = new StringBuilder(64);
        for (byte value : digest.digest()) hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
        return new HashValue(bytes, hex.toString());
    }

    private static final class HashValue {
        final long bytes;
        final String hex;
        HashValue(long bytes, String hex) { this.bytes = bytes; this.hex = hex; }
    }
}
