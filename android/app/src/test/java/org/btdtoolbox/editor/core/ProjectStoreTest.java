package org.btdtoolbox.editor.core;

import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.ZipParameters;
import net.lingala.zip4j.model.enums.EncryptionMethod;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

public class ProjectStoreTest {
    private static final String TOWER = "Assets/JSON/TowerDefinitions/Test.tower";
    private static final String BEFORE = "{\"BaseCost\": 50}";
    private static final String AFTER = "{\"BaseCost\": 32}";
    private static final byte[] IMAGE = {0, 1, -1, 2, 7, 0};

    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private ProjectStore store() {
        return new ProjectStore(temp.getRoot());
    }

    private static byte[] zip(String... names) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(result)) {
            for (String path : names) {
                out.putNextEntry(new ZipEntry(path));
                if (path.equals(TOWER)) out.write(("\ufeff" + BEFORE).getBytes(UTF_8));
                else if (path.endsWith(".json")) out.write("{\"wrong\":}".getBytes(UTF_8));
                else if (!path.endsWith("/")) out.write(IMAGE);
                out.closeEntry();
            }
        }
        return result.toByteArray();
    }

    private Project sample() throws IOException {
        byte[] input = zip("Assets/", TOWER, "Extras/", "image.png", "invalid.JSON");
        return store().importJet(new ByteArrayInputStream(input), "Library", Game.BTD5, "");
    }

    private Map<String, byte[]> plainExport(Project project) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        project.export(output, false, "");
        Map<String, byte[]> unpacked = new LinkedHashMap<>();
        // Independent JDK reader, not the app's importer.
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                JetArchive.copy(in, data, 1024);
                unpacked.put(e.getName(), data.toByteArray());
            }
        }
        return unpacked;
    }

    @Test public void browseEditReopenExportRestore() throws IOException {
        Project p = sample();
        assertFalse(p.info.encrypted);
        assertEquals(Arrays.asList("Assets/", "Extras/", "image.png", "invalid.JSON"), p.browse("", "", false));
        assertEquals(Collections.singletonList("Assets/JSON/"), p.browse("Assets/", "", false));
        assertEquals(Collections.singletonList(TOWER), p.browse("", "toweRDef", false));
        assertEquals(BEFORE, p.readText(TOWER, false));
        assertEquals(Collections.singleton("invalid.JSON"), p.validateAll().keySet());
        assertThrows(IOException.class, () -> p.readText("image.png", false));
        assertThrows(IOException.class, () -> p.saveText(TOWER, "{not valid}"));
        p.saveText(TOWER, AFTER);
        Project saved = store().open(p.info.id);
        assertEquals(Collections.singletonList(TOWER), saved.browse("", "", true));
        assertEquals(AFTER, saved.readText(TOWER, false));
        assertEquals(BEFORE, saved.readText(TOWER, true));
        Map<String, byte[]> files = plainExport(saved);
        assertEquals(5, files.size());
        assertArrayEquals(("\ufeff" + AFTER).getBytes(UTF_8), files.get(TOWER));
        assertArrayEquals(IMAGE, files.get("image.png"));
        assertArrayEquals(new byte[0], files.get("Extras/"));
        Project reset = saved.restore(TOWER);
        assertEquals(BEFORE, reset.readText(TOWER, false));
        assertEquals(0, reset.info.changedCount());
        assertEquals(0, reset.saveText(TOWER, AFTER).saveText(TOWER, BEFORE).info.changedCount());
    }

    @Test public void fileOperationsKeepOriginalsAndCopiesIndependent() throws IOException {
        Project p = sample().saveText(TOWER, AFTER).copy(TOWER, "other.tower", false).restore(TOWER);
        assertEquals(BEFORE, p.readText(TOWER, false));
        assertEquals(AFTER, p.readText("other.tower", false));
        assertThrows(IOException.class, () -> p.add("../bad", new ByteArrayInputStream(IMAGE)));
        assertThrows(IOException.class, () -> p.copy(TOWER, "image.png", false));
        assertThrows(IOException.class, () -> p.copy(TOWER, "Assets", false));
        assertThrows(IOException.class, () -> p.copy(TOWER, "image.png/child", false));
        Project moved = p.copy("image.png", "new/asset.bin", true).delete("other.tower")
                .add("new/notes.txt", new ByteArrayInputStream("hello".getBytes(UTF_8))).rename("Named");
        assertEquals("Named", store().list().get(0).name);
        Project reloaded = store().open(moved.info.id);
        assertEquals(4, reloaded.info.fileCount);
        assertEquals(3, reloaded.info.changedCount());
        assertEquals(Project.Status.DELETED, reloaded.status("image.png"));
        assertEquals(Project.Status.ADDED, reloaded.status("new/asset.bin"));
        assertEquals("hello", reloaded.readText("new/notes.txt", false));
        Map<String, byte[]> files = plainExport(reloaded);
        assertArrayEquals(IMAGE, files.get("new/asset.bin"));
        assertFalse(files.containsKey("image.png"));
        assertFalse(files.containsKey("other.tower"));
        Project restored = reloaded.restore("image.png").restore("new/asset.bin");
        assertArrayEquals(IMAGE, plainExport(restored).get("image.png"));
        store().delete(p.info.id);
        assertTrue(store().list().isEmpty());
    }

    @Test public void gamePasswordsAndTraditionalZipEncryption() throws IOException {
        for (Game game : Game.values()) {
            String custom = game == Game.BTDB ? "test-pass" : "";
            char[] expected = game == Game.BTDB ? custom.toCharArray() : "Q%_{6#Px]]".toCharArray();
            File fixture = temp.newFile(game.name() + ".json");
            Files.write(fixture.toPath(), BEFORE.getBytes(UTF_8));
            File source = new File(temp.getRoot(), game.jetName);
            ZipParameters params = new ZipParameters();
            params.setEncryptFiles(true);
            params.setEncryptionMethod(EncryptionMethod.ZIP_STANDARD);
            try (ZipFile zip = new ZipFile(source, expected)) {
                zip.addFile(fixture, params);
            }
            try (FileInputStream input = new FileInputStream(source)) {
                assertThrows(IOException.class, () -> store().importJet(input, "Wrong", game, "bad-pass"));
                assertTrue(store().list().isEmpty());
            }
            Project project;
            try (FileInputStream input = new FileInputStream(source)) {
                project = store().importJet(input, "Test", game, custom).saveText(fixture.getName(), AFTER);
            }
            assertTrue(project.info.encrypted);
            if (game == Game.BTDB) {
                assertThrows(IOException.class, () -> project.export(new ByteArrayOutputStream(), true, ""));
                File info = new File(temp.getRoot(), "projects/" + project.info.id + "/project.json");
                assertFalse(new String(Files.readAllBytes(info.toPath()), UTF_8).contains(custom));
            }
            File destination = temp.newFile();
            try (FileOutputStream out = new FileOutputStream(destination)) {
                project.export(out, true, custom);
            }
            try (ZipFile zip = new ZipFile(destination, expected)) {
                assertEquals(EncryptionMethod.ZIP_STANDARD, zip.getFileHeaders().get(0).getEncryptionMethod());
            }
            try (FileInputStream input = new FileInputStream(destination)) {
                Project imported = store().importJet(input, "Copy", game, custom);
                assertEquals(AFTER, imported.readText(fixture.getName(), true));
                store().delete(imported.info.id);
            }
            store().delete(project.info.id);
            assertTrue(source.delete());
        }
    }

    @Test public void badArchivesLeaveNoPartialProjects() throws IOException {
        byte[] complete = zip(TOWER);
        for (byte[] data : Arrays.asList(new byte[0], IMAGE, zip(), zip("empty/"),
                Arrays.copyOf(complete, complete.length - 15), zip("../escaped"), zip("/absolute"),
                zip("C:\\bad"), zip("a\\..\\b"), zip("a/b", "a\\b"), zip("file", "file/two"))) {
            assertThrows(IOException.class, () -> store().importJet(new ByteArrayInputStream(data), "Test", Game.BMC, ""));
            assertTrue(store().list().isEmpty());
        }
        assertFalse(new File(temp.getRoot(), "projects/escaped").exists());
        assertThrows(IOException.class, () -> JetArchive.copy(new ByteArrayInputStream(IMAGE), new ByteArrayOutputStream(), 1));
    }

    @Test public void sampleProvidesAnOfflineEditorRoundTrip() throws IOException {
        Project p = store().importJet(Sample.archive(), "Practice", Game.BTD5, "");
        assertTrue(p.validateAll().isEmpty());
        String path = p.browse("", "beacon", false).get(0);
        String text = p.readText(path, false);
        JsonTools.Field cost = JsonTools.fields(text).get(1);
        assertEquals("BaseCost", cost.name);
        Project edited = p.saveText(path, JsonTools.format(text, Collections.singletonMap(cost.index, "250")));
        ByteArrayOutputStream jet = new ByteArrayOutputStream();
        edited.export(jet, true, "custom-key");
        Project copy = store().importJet(new ByteArrayInputStream(jet.toByteArray()), "Copy", Game.BTD5, "custom-key");
        assertTrue(copy.info.customPassword);
        assertEquals("250", JsonTools.fields(copy.readText(path, false)).get(1).value);
        assertThrows(IOException.class, () -> copy.export(new ByteArrayOutputStream(), true, ""));
        assertTrue(copy.validateAll().isEmpty());
    }

    @Test public void nkhookModJsonImportsAndExportsAcrossVanillaJetPaths() throws IOException {
        Project project = store().importJet(Sample.archive(), "Practice", Game.BTD5, "");
        String beacon = "Assets/JSON/TowerDefinitions/Beacon.tower";
        String added = "Assets/JSON/TowerDefinitions/Custom.tower";
        String rxml = "Assets/Loc/English.rxml";
        String texture = "Assets/Textures/custom.png";
        String changedJson = "{\"TypeName\":\"Beacon\",\"BaseCost\":99}";
        String addedJson = "{\"TypeName\":\"Custom\",\"BaseCost\":75}";
        String localization = "<strings><entry id=\"title\">Custom</entry></strings>";
        byte[] textureBytes = {4, 0, -1, 8};
        ByteArrayOutputStream source = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(source)) {
            zip.putNextEntry(new ZipEntry("modinfo.json"));
            zip.write("{\"name\":\"Example\",\"version\":\"1.0.0\"}".getBytes(UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(beacon));
            zip.write(changedJson.getBytes(UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(added));
            zip.write(addedJson.getBytes(UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(rxml));
            zip.write(localization.getBytes(UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(texture));
            zip.write(textureBytes);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("Assets/Images/icon.png"));
            zip.write(IMAGE);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("Outside/ignored.json"));
            zip.write("{}".getBytes(UTF_8));
            zip.closeEntry();
        }

        Project imported;
        try (NKHookMod.ImportPlan plan = NKHookMod.read(new ByteArrayInputStream(source.toByteArray()), temp.getRoot())) {
            assertEquals(5, plan.files.size());
            assertFalse(project.contains(added));
            imported = project.importModFiles(plan.files);
        }
        assertEquals(Project.Status.EDITED, imported.status(beacon));
        assertEquals(Project.Status.ADDED, imported.status(added));
        assertEquals(Project.Status.ADDED, imported.status(rxml));
        assertEquals(Project.Status.ADDED, imported.status(texture));
        assertEquals(Project.Status.ADDED, imported.status("Assets/Images/icon.png"));
        assertEquals(changedJson, imported.readText(beacon, false));
        assertEquals(localization, imported.readText(rxml, false));
        assertEquals("320", JsonTools.fields(imported.readText(beacon, true)).get(1).value);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertEquals(5, NKHookMod.write(imported, output, "Converted", "2.0", "Tester", "JSON and assets"));
        Map<String, byte[]> result = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                JetArchive.copy(zip, bytes, 1 << 20);
                result.put(entry.getName(), bytes.toByteArray());
            }
        }
        assertEquals(6, result.size());
        assertTrue(new String(result.get("modinfo.json"), UTF_8).contains("\"name\":\"Converted\""));
        assertArrayEquals(changedJson.getBytes(UTF_8), result.get(beacon));
        assertArrayEquals(addedJson.getBytes(UTF_8), result.get(added));
        assertArrayEquals(localization.getBytes(UTF_8), result.get(rxml));
        assertArrayEquals(textureBytes, result.get(texture));
        assertArrayEquals(IMAGE, result.get("Assets/Images/icon.png"));
        assertFalse(result.containsKey("Assets/JSON/TowerDefinitions/Other.tower"));
        assertThrows(IOException.class, () -> NKHookMod.write(project, new ByteArrayOutputStream(), "No changes", "1", "", ""));
    }

    @Test public void invalidNkhJsonDoesNotPartiallyApply() throws IOException {
        Project project = store().importJet(Sample.archive(), "Practice", Game.BTD5, "");
        Map<String, File> files = new LinkedHashMap<>();
        File valid = temp.newFile("valid.tower");
        File invalid = temp.newFile("invalid.tower");
        Files.write(valid.toPath(), "{}".getBytes(UTF_8));
        Files.write(invalid.toPath(), "{broken}".getBytes(UTF_8));
        files.put("Assets/JSON/TowerDefinitions/New.tower", valid);
        files.put("Assets/JSON/TowerDefinitions/Bad.tower", invalid);
        assertThrows(IOException.class, () -> project.importModFiles(files));
        assertFalse(store().open(project.info.id).contains("Assets/JSON/TowerDefinitions/New.tower"));
        assertEquals(0, store().open(project.info.id).info.changedCount());
    }

    @Test public void textLimitDoesNotDiscardLargerEntries() throws IOException {
        byte[] large = new byte[Project.MAX_TEXT + 1];
        Arrays.fill(large, (byte) ' ');
        Project p = sample().add("large.json", new ByteArrayInputStream(large));
        assertThrows(IOException.class, () -> p.readText("large.json", false));
        assertTrue(p.validateAll().containsKey("large.json"));
        ByteArrayOutputStream jet = new ByteArrayOutputStream();
        p.export(jet, false, "");
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(jet.toByteArray()))) {
            ZipEntry item;
            do {
                item = in.getNextEntry();
                assertNotNull(item);
            } while (!item.getName().equals("large.json"));
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            JetArchive.copy(in, bytes, large.length);
            assertArrayEquals(large, bytes.toByteArray());
        }
    }

    @Test public void staleEditsNeverOverwriteLaterSaves() throws IOException {
        Project original = sample();
        original.saveText(TOWER, AFTER);
        assertThrows(IOException.class, () -> original.delete(TOWER));
        assertEquals(AFTER, store().open(original.info.id).readText(TOWER, false));
    }
}
