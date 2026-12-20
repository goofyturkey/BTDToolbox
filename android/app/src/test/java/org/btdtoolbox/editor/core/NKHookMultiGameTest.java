package org.btdtoolbox.editor.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NKHookMultiGameTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void exportsAssetModsFromBattlesAndMonkeyCityProjects() throws IOException {
        for (Game game : new Game[]{Game.BTDB, Game.BMC}) {
            ProjectStore store = new ProjectStore(temp.newFolder(game.name()));
            Project project = store.importJet(Sample.archive(), "Practice", game, "")
                    .add("Assets/Textures/extra.png", new ByteArrayInputStream(new byte[]{1, 2, 3}));
            ByteArrayOutputStream output = new ByteArrayOutputStream();

            assertEquals(game.name(), 1, NKHookMod.write(project, output, game.name() + " asset mod", "1.0.0", "", ""));
            Set<String> entries = new LinkedHashSet<>();
            try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(output.toByteArray()))) {
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) entries.add(entry.getName());
            }
            assertTrue(game.name(), entries.contains("modinfo.json"));
            assertTrue(game.name(), entries.contains("Assets/Textures/extra.png"));
            assertEquals(game.name(), 2, entries.size());
        }
    }
}
