package org.soundreach.persist;

import com.mojang.serialization.Codec;
import java.util.function.UnaryOperator;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.soundreach.SoundReach;
import org.soundreach.core.RegionConfig;
import org.soundreach.core.RegionJson;

/** One schema-versioned record in the overworld's data/soundreach/regions.dat. */
public final class RegionSavedData extends SavedData {
    // A string Codec keeps ownership of the explicit schema, validation and diagnostics in RegionJson.
    public static final Codec<RegionSavedData> CODEC = Codec.STRING.xmap(RegionSavedData::fromJson, RegionSavedData::toJson);
    public static final SavedDataType<RegionSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(SoundReach.MOD_ID, "regions"),
            RegionSavedData::new, CODEC, DataFixTypes.SAVED_DATA_STOPWATCHES);

    private volatile RegionConfig config = RegionConfig.EMPTY;
    private transient boolean loadFailed;

    public RegionSavedData() {
    }

    private static RegionSavedData fromJson(String raw) {
        RegionSavedData data = new RegionSavedData();
        try {
            data.config = RegionJson.decode(raw);
        } catch (RuntimeException error) {
            data.config = RegionConfig.EMPTY;
            data.loadFailed = true;
            SoundReach.LOGGER.error("SoundReach: saved region config is invalid; all regions are disabled and vanilla behavior is used. {}", error.getMessage());
        }
        return data;
    }

    private String toJson() {
        return RegionJson.encode(config);
    }

    public RegionConfig config() {
        return config;
    }

    public boolean loadFailed() {
        return loadFailed;
    }

    /** Called on the server thread. Rejected updates throw before the field is assigned. */
    public RegionConfig update(UnaryOperator<RegionConfig> operation) {
        RegionConfig next = operation.apply(config);
        if (next == null) {
            throw new IllegalStateException("update returned null config");
        }
        config = next;
        loadFailed = false;
        setDirty();
        return next;
    }
}
