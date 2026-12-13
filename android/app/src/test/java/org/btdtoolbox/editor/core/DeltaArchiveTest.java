package org.btdtoolbox.editor.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

public class DeltaArchiveTest {
    private static final String TOWER = "Assets/JSON/TowerDefinitions/Beacon.tower";
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void exportsOnlyChangedAndAddedFilesComparedWithBaseline() throws IOException {
        Project project = new ProjectStore(temp.getRoot()).importJet(Sample.archive(), "Baseline", Game.BTD5, "");
        Map<String, String> baseline = new LinkedHashMap<>();
        for (String path : project.paths) {
            if (path.endsWith("/")) continue;
            try (InputStream in = new FileInputStream(project.file(path, true))) {
                baseline.put(path.toLowerCase(Locale.ROOT), DeltaArchive.hashStream(in, JetArchive.MAX_EXPANDED));
            }
        }

        Project changed = project.saveText(TOWER, "{\"TypeName\":\"Beacon\",\"BaseCost\":321}")
                .add("Assets/Loc/English.rxml", new java.io.ByteArrayInputStream(
                        "<strings><entry>new</entry></strings>".getBytes(UTF_8)));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertEquals(2, DeltaArchive.write(changed, baseline, output, false, ""));

        Set<String> entries = new LinkedHashSet<>();
        try (ZipInputStream zip = new ZipInputStream(new java.io.ByteArrayInputStream(output.toByteArray()))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) entries.add(entry.getName());
        }
        assertEquals(new LinkedHashSet<>(java.util.Arrays.asList(TOWER, "Assets/Loc/English.rxml")), entries);
    }

    @Test public void failsWhenComparisonContainsNoChanges() throws IOException {
        Project project = new ProjectStore(temp.getRoot()).importJet(Sample.archive(), "Same", Game.BTD5, "");
        Map<String, String> baseline = new LinkedHashMap<>();
        for (String path : project.paths) {
            if (path.endsWith("/")) continue;
            try (InputStream in = new FileInputStream(project.file(path, true))) {
                baseline.put(path.toLowerCase(Locale.ROOT), DeltaArchive.hashStream(in, JetArchive.MAX_EXPANDED));
            }
        }
        assertThrows(IOException.class, () -> DeltaArchive.write(project, baseline,
                new ByteArrayOutputStream(), false, ""));
    }
}
