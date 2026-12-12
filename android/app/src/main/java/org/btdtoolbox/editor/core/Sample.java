package org.btdtoolbox.editor.core;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Small synthetic definitions for trying the real import/edit/export path without game data. */
public final class Sample {
    public static InputStream archive() throws IOException {
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        try (ZipOutputStream out = new ZipOutputStream(data)) {
            add(out, "TowerDefinitions/Beacon.tower", "{\n  \"TypeName\": \"Beacon\",\n  \"BaseCost\": 320,\n"
                    + "  \"CanBePlacedOnLand\": true,\n  \"UpgradePrices\": [[90, 240], [60, 160]]\n}");
            add(out, "BloonDefinitions/Mist.bloon", "{\n  \"Type\": \"Mist\",\n  \"InitialHealth\": 2,\n"
                    + "  \"BaseSpeed\": 1.25,\n  \"ChildBloons\": []\n}");
            add(out, "BattleCardDefinitions/0.json", "{\n  \"Name\": \"Night watch\",\n  \"DiscardCost\": 10,\n"
                    + "  \"Tower\": {\"Type\": \"Beacon\", \"Cost\": 300}\n}");
        }
        return new ByteArrayInputStream(data.toByteArray());
    }

    private static void add(ZipOutputStream out, String path, String text) throws IOException {
        out.putNextEntry(new ZipEntry("Assets/JSON/" + path));
        out.write(text.getBytes(UTF_8));
        out.closeEntry();
    }
}
