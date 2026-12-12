package org.btdtoolbox.editor.core;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.google.gson.stream.JsonWriter;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Streaming JSON validation, formatting and the mobile version of the EZ editors. */
public final class JsonTools {
    // Common scalar properties in Tower_Class, Bloon_Class and Card_Class. Leave all
    // other properties, including unknown fields in newer game versions, untouched.
    private static final Pattern EZ_FIELD = Pattern.compile(
            "TypeName|BaseCost|RankToUnlock|Placement[HW]|PlacementRadius|UseRadiusPlacement|"
            + "CanBePlaced(OnLand|InWater|OnPath)|CanTargetCamo|RotatesToTarget|TargetingMode|"
            + "UpgradePrices(\\[\\d+]){2}|Type|InitialHealth|Scale|BaseSpeed|SpeedMultiplier|RBE|"
            + "CanGoUnderground|RotateToPathDirection|Radius|HitAddon|ChildEffectScale|"
            + "Name|Description|DiscardCost|StartingCard|Visible|CardSet|"
            + "(Tower|Power|Bloon)\\.(Cost|Type|IncomeChange|Interval|NumBloons|UnlockRound)");

    public static boolean isJson(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.endsWith(".json") || lower.endsWith(".tower") || lower.endsWith(".bloon")
                || lower.endsWith(".upgrades") || lower.endsWith(".weapon");
    }

    public static final class Field {
        public final int index;
        public final String name;
        public final JsonToken type;
        public final String value;

        private Field(int index, String name, JsonToken type, String value) {
            this.index = index;
            this.name = name;
            this.type = type;
            this.value = value;
        }
    }

    public static void validate(String text) throws IOException {
        validate(new StringReader(text));
    }

    static void validate(Reader source) throws IOException {
        visit(source, null, null, Collections.emptyMap());
    }

    public static List<Field> fields(String text) throws IOException {
        List<Field> fields = new ArrayList<>();
        visit(new StringReader(text), null, fields, Collections.emptyMap());
        return fields;
    }

    /** Edits refer to scalar token positions, not a global string replacement. */
    public static String format(String text, Map<Integer, String> edits) throws IOException {
        StringWriter result = new StringWriter();
        visit(new StringReader(text), result, null, edits);
        return result.toString();
    }

    private static JsonReader strict(Reader source) {
        JsonReader reader = new JsonReader(source);
        reader.setStrictness(Strictness.STRICT);
        reader.setNestingLimit(128);
        return reader;
    }

    // Do not deserialize game files into POJOs or doubles: both lose data. Reading
    // every token also gives the editor a path, line and column for syntax errors.
    private static void visit(Reader source, StringWriter result, List<Field> fields,
                              Map<Integer, String> edits) throws IOException {
        JsonReader reader = strict(source);
        JsonWriter out = result == null ? null : new JsonWriter(result);
        if (out != null) out.setIndent("  ");
        int index = 0;
        while (true) {
            if (result != null && result.getBuffer().length() > Project.MAX_TEXT) {
                throw new IOException("Formatted file would be too large to edit.");
            }
            JsonToken type = reader.peek();
            switch (type) {
                case BEGIN_ARRAY:
                    reader.beginArray();
                    if (out != null) out.beginArray();
                    break;
                case END_ARRAY:
                    reader.endArray();
                    if (out != null) out.endArray();
                    break;
                case BEGIN_OBJECT:
                    reader.beginObject();
                    if (out != null) out.beginObject();
                    break;
                case END_OBJECT:
                    reader.endObject();
                    if (out != null) out.endObject();
                    break;
                case NAME:
                    String name = reader.nextName();
                    if (out != null) out.name(name);
                    break;
                case NULL:
                    reader.nextNull();
                    if (out != null) out.nullValue();
                    break;
                case END_DOCUMENT:
                    return;
                default: // String, number or boolean
                    String field = fields != null && fields.size() < 48 ? reader.getPath() : "";
                    String value = type == JsonToken.BOOLEAN ? Boolean.toString(reader.nextBoolean()) : reader.nextString();
                    if (value.length() <= 4096 && field.startsWith("$.") && EZ_FIELD.matcher(field.substring(2)).matches()) {
                        fields.add(new Field(index, field.substring(2), type, value));
                    }
                    if (edits.containsKey(index)) value = checked(type, edits.get(index));
                    if (out != null) {
                        if (type == JsonToken.STRING) out.value(value);
                        else out.jsonValue(value);
                    }
                    index++;
            }
        }
    }

    private static String checked(JsonToken type, String value) throws IOException {
        if (type == JsonToken.STRING) return value;
        if (type == JsonToken.BOOLEAN && (value.equals("true") || value.equals("false"))) return value;
        if (type == JsonToken.NUMBER) {
            JsonReader number = strict(new StringReader(value));
            if (number.peek() == JsonToken.NUMBER) {
                String parsed = number.nextString();
                if (number.peek() == JsonToken.END_DOCUMENT) return parsed;
            }
        }
        throw new IOException("Enter a valid " + type.name().toLowerCase(Locale.ROOT) + ".");
    }
}
