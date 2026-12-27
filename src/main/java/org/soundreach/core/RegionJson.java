package org.soundreach.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Explicit schema-versioned JSON. Unknown fields are ignored; invalid values reject the whole file. */
public final class RegionJson {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private RegionJson() {
    }

    public static String encode(RegionConfig config) {
        JsonObject root = new JsonObject();
        root.addProperty("schemaVersion", RegionConfig.SCHEMA_VERSION);
        JsonObject regions = new JsonObject();
        for (Region region : config.regions().values()) {
            JsonObject out = new JsonObject();
            out.addProperty("dimension", region.dimension());
            if (region.bounds() != null) {
                JsonObject bounds = new JsonObject();
                bounds.add("min", xyz(region.bounds().minX(), region.bounds().minY(), region.bounds().minZ()));
                bounds.add("max", xyz(region.bounds().maxX(), region.bounds().maxY(), region.bounds().maxZ()));
                out.add("bounds", bounds);
            } else {
                out.add("bounds", null);
            }
            out.addProperty("priority", region.priority());
            out.add("notes", region.notes() == null ? null : encodePolicy(region.notes()));
            out.add("jukebox", region.jukebox() == null ? null : encodePolicy(region.jukebox()));
            regions.add(region.id(), out);
        }
        root.add("regions", regions);
        return GSON.toJson(root);
    }

    private static JsonArray xyz(int x, int y, int z) {
        JsonArray values = new JsonArray();
        values.add(x);
        values.add(y);
        values.add(z);
        return values;
    }

    private static JsonObject encodePolicy(Policy policy) {
        JsonObject out = new JsonObject();
        out.addProperty("sendRadius", policy.sendRadius());
        out.addProperty("audibleRadius", policy.audibleRadius());
        out.addProperty("volume", policy.volume());
        out.addProperty("vanillaMode", policy.vanillaMode().wireName());
        return out;
    }

    public static RegionConfig decode(String json) {
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {
                throw new ConfigException("config root must be an object");
            }
            JsonObject root = parsed.getAsJsonObject();
            int version = integer(root, "schemaVersion");
            if (version != RegionConfig.SCHEMA_VERSION) {
                throw new ConfigException("unsupported config schemaVersion " + version + " (expected " + RegionConfig.SCHEMA_VERSION + ")");
            }
            JsonObject regions = object(root, "regions");
            List<Region> decoded = new ArrayList<>();
            for (var entry : regions.entrySet()) {
                String id = entry.getKey();
                Region.validateId(id);
                if (!entry.getValue().isJsonObject()) {
                    throw new ConfigException(id + ": region must be an object");
                }
                JsonObject obj = entry.getValue().getAsJsonObject();
                String dimension = string(obj, "dimension");
                Bounds bounds = null;
                JsonElement boundsElement = obj.get("bounds");
                if (boundsElement != null && !boundsElement.isJsonNull()) {
                    if (!boundsElement.isJsonObject()) {
                        throw new ConfigException(id + ": bounds must be an object or null");
                    }
                    JsonObject box = boundsElement.getAsJsonObject();
                    int[] min = xyz(box, "min", id);
                    int[] max = xyz(box, "max", id);
                    bounds = new Bounds(min[0], min[1], min[2], max[0], max[1], max[2]);
                }
                int priority = integer(obj, "priority");
                Policy notes = decodePolicy(obj.get("notes"), id + ".notes");
                Policy jukebox = decodePolicy(obj.get("jukebox"), id + ".jukebox");
                decoded.add(new Region(id, dimension, bounds, priority, notes, jukebox));
            }
            return RegionConfig.of(decoded);
        } catch (ConfigException e) {
            throw e;
        } catch (JsonParseException | NumberFormatException | NullPointerException | IllegalStateException e) {
            throw new ConfigException("invalid JSON config: " + e.getMessage());
        }
    }

    private static Policy decodePolicy(JsonElement element, String label) {
        if (element == null || element.isJsonNull()) {
            return null;
        }
        if (!element.isJsonObject()) {
            throw new ConfigException(label + " must be an object or null");
        }
        JsonObject obj = element.getAsJsonObject();
        int send = integer(obj, "sendRadius");
        int audible = integer(obj, "audibleRadius");
        JsonElement volumeElement = obj.get("volume");
        if (volumeElement == null || !volumeElement.isJsonPrimitive() || !volumeElement.getAsJsonPrimitive().isNumber()) {
            throw new ConfigException(label + ".volume must be a number");
        }
        float volume = volumeElement.getAsFloat();
        String rawMode = string(obj, "vanillaMode");
        return new Policy(send, audible, volume, VanillaMode.parse(rawMode));
    }

    private static JsonObject object(JsonObject parent, String key) {
        JsonElement element = parent.get(key);
        if (element == null || !element.isJsonObject()) {
            throw new ConfigException("missing or non-object field: " + key);
        }
        return element.getAsJsonObject();
    }

    private static String string(JsonObject parent, String key) {
        JsonElement element = parent.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
            throw new ConfigException("missing or non-string field: " + key);
        }
        return element.getAsString();
    }

    private static int integer(JsonObject parent, String key) {
        JsonElement element = parent.get(key);
        if (element == null || !element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
            throw new ConfigException("missing or non-numeric integer field: " + key);
        }
        try {
            return new BigDecimal(element.getAsString()).intValueExact();
        } catch (ArithmeticException | NumberFormatException e) {
            throw new ConfigException("field " + key + " must be an integer in 32-bit range");
        }
    }

    private static int[] xyz(JsonObject parent, String key, String id) {
        JsonElement element = parent.get(key);
        if (element == null || !element.isJsonArray() || element.getAsJsonArray().size() != 3) {
            throw new ConfigException(id + ": " + key + " must be [x, y, z]");
        }
        int[] result = new int[3];
        for (int i = 0; i < 3; i++) {
            JsonElement coordinate = element.getAsJsonArray().get(i);
            if (!coordinate.isJsonPrimitive() || !coordinate.getAsJsonPrimitive().isNumber()) {
                throw new ConfigException(id + ": " + key + " coordinates must be integers");
            }
            try {
                result[i] = new BigDecimal(coordinate.getAsString()).intValueExact();
            } catch (ArithmeticException | NumberFormatException e) {
                throw new ConfigException(id + ": " + key + " coordinates must be 32-bit integers");
            }
        }
        return result;
    }
}
