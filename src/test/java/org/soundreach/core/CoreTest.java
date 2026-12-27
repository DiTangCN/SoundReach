package org.soundreach.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CoreTest {
    private static final VanillaMode KEEP = VanillaMode.KEEP_ORIGINAL;
    private static final VanillaMode FOLLOW = VanillaMode.FOLLOW_RANGE;
    private static final Bounds BOX = Bounds.corners(0, 64, 0, 10, 70, 10);

    @Test void policyValidatesEveryRangeAndHasNoImplicitMode() {
        Policy p = new Policy(160, 160, 1.0f, KEEP);
        assertEquals(160, p.sendRadius());
        assertThrows(ConfigException.class, () -> new Policy(-1, 0, 1, KEEP));
        assertThrows(ConfigException.class, () -> new Policy(1025, 0, 1, KEEP));
        assertThrows(ConfigException.class, () -> new Policy(10, 11, 1, FOLLOW));
        assertThrows(ConfigException.class, () -> new Policy(10, -1, 1, FOLLOW));
        assertThrows(ConfigException.class, () -> new Policy(10, 10, -0.01f, KEEP));
        assertThrows(ConfigException.class, () -> new Policy(10, 10, 4.01f, KEEP));
        assertThrows(ConfigException.class, () -> new Policy(10, 10, Float.NaN, KEEP));
        assertThrows(ConfigException.class, () -> new Policy(10, 10, Float.POSITIVE_INFINITY, KEEP));
        assertThrows(ConfigException.class, () -> new Policy(10, 10, 1, null));
        assertEquals(0.0f, new Policy(0, 0, -0.0f, KEEP).volume());
        assertDoesNotThrow(() -> new Policy(0, 0, 0, FOLLOW));
        assertDoesNotThrow(() -> new Policy(1024, 1024, 4, KEEP));
        assertThrows(ConfigException.class, () -> VanillaMode.parse("keep"));
    }

    @Test void targetFormulaKeepsOriginalOnShrinkOnlyWhenRequested() {
        Policy expanded = new Policy(160, 160, 1.0f, KEEP);
        assertTrue(expanded.allowsOriginalPacket(47.9, 48));
        assertTrue(expanded.allowsOriginalPacket(127.9, 48));
        assertTrue(expanded.allowsCompanion(159.99));
        assertFalse(expanded.allowsOriginalPacket(160, 48));
        assertFalse(expanded.allowsCompanion(160));

        Policy shrinkKeep = new Policy(24, 24, 1.0f, KEEP);
        assertTrue(shrinkKeep.allowsOriginalPacket(0, 48));
        assertTrue(shrinkKeep.allowsOriginalPacket(24, 48));
        assertTrue(shrinkKeep.allowsOriginalPacket(47.999, 48));
        assertFalse(shrinkKeep.allowsOriginalPacket(48, 48));
        // KEEP_ORIGINAL never shrinks the vanilla packet audience, even for a sound with a 64-block baseline.
        assertTrue(shrinkKeep.allowsOriginalPacket(63.999, 64));
        assertFalse(shrinkKeep.allowsOriginalPacket(64, 64));
        assertTrue(shrinkKeep.allowsCompanion(23.999));
        assertFalse(shrinkKeep.allowsCompanion(24));

        Policy shrinkFollow = new Policy(24, 24, 1.0f, FOLLOW);
        assertTrue(shrinkFollow.allowsOriginalPacket(23.999, 48));
        assertFalse(shrinkFollow.allowsOriginalPacket(24, 48));
        assertTrue(shrinkFollow.allowsCompanion(23.999));
        assertFalse(shrinkFollow.allowsCompanion(24));

        Policy zero = new Policy(0, 0, 1.0f, KEEP);
        assertTrue(zero.allowsOriginalPacket(47.9, 48));
        assertFalse(zero.allowsCompanion(0));
        assertFalse(zero.allowsOriginalPacket(-1, 48));
    }

    @Test void companionGainIsLinearFadeTimesBaseAndVolume() {
        Policy p = new Policy(160, 160, 1.0f, KEEP);
        assertEquals(1.0, p.companionGain(1.0, 0.0), 1e-9);
        assertEquals(0.5, p.companionGain(1.0, 80.0), 1e-9);
        assertEquals(0.25, p.companionGain(0.5, 80.0), 1e-9);
        assertEquals(0.6875, p.companionGain(1.0, 50.0), 1e-9);
        assertEquals(0.0, p.companionGain(1.0, 160.0), 0.0);
        assertEquals(0.0, p.companionGain(1.0, 500.0), 0.0);
        assertEquals(0.5, p.withVolume(2.0f).companionGain(1.0, 120.0), 1e-9);
        assertEquals(0.0, p.withVolume(0.0f).companionGain(1.0, 0.0), 0.0);
        assertEquals(0.0, p.withAudibleRadius(0).companionGain(1.0, 0.0), 0.0);
        Policy shorter = new Policy(160, 40, 1.0f, KEEP);
        assertEquals(0.0, shorter.companionGain(1.0, 40.0), 0.0);
        assertEquals(0.5, shorter.companionGain(1.0, 20.0), 1e-9);
        assertTrue(shorter.allowsCompanion(100), "audibleRadius must not stop packet delivery");
    }

    @Test void boundsAreInclusiveAndNormalisedByCorners() {
        Bounds b = Bounds.corners(10, 70, -5, 0, 64, 10);
        assertEquals(new Bounds(0, 64, -5, 10, 70, 10), b);
        assertTrue(b.contains(0, 64, -5));
        assertTrue(b.contains(10, 70, 10));
        assertFalse(b.contains(11, 70, 10));
        assertFalse(b.contains(0, 63, -5));
        assertThrows(ConfigException.class, () -> new Bounds(1, 0, 0, 0, 0, 0));
    }

    @Test void mutationsValidateAndNeverPartiallyChangePreviousSnapshot() {
        RegionConfig empty = RegionConfig.EMPTY;
        RegionConfig one = empty.create("home", "minecraft:overworld");
        assertTrue(empty.regions().isEmpty());
        assertNull(one.find("home").orElseThrow().bounds());
        assertTrue(one.resolve("minecraft:overworld", 1, 65, 1, SoundKind.NOTES).isEmpty());
        Policy p = new Policy(160, 160, 1.0f, KEEP);
        RegionConfig configured = one.setBounds("home", BOX).setPolicy("home", SoundKind.NOTES, p);
        assertEquals(p, configured.find("home").orElseThrow().notes());
        assertNull(one.find("home").orElseThrow().notes());
        assertThrows(ConfigException.class, () -> one.setBounds("missing", BOX));
        assertThrows(ConfigException.class, () -> one.create("home", "minecraft:the_nether"));
        assertTrue(one.regions().containsKey("home"));
        assertFalse(one.regions().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> configured.regions().clear());
        assertThrows(ConfigException.class, () -> configured.updatePolicy("home", SoundKind.JUKEBOX, x -> x));
        assertThrows(ConfigException.class, () -> configured.setPolicy("home", SoundKind.NOTES, new Policy(24, 25, 1, KEEP)));
        assertEquals(configured, configured.setPolicy("home", SoundKind.JUKEBOX, null));
        assertEquals(configured.find("home").orElseThrow().notes(), p);
    }

    @Test void overlappingRegionsUsePriorityThenSmallestIdAndCanFallBackOnDisable() {
        Policy high = new Policy(160, 120, 2.0f, KEEP);
        Policy low = new Policy(24, 24, 1.0f, FOLLOW);
        RegionConfig cfg = RegionConfig.EMPTY
                .create("zeta", "minecraft:overworld").setBounds("zeta", BOX).setPriority("zeta", 5).setPolicy("zeta", SoundKind.NOTES, high)
                .create("alpha", "minecraft:overworld").setBounds("alpha", BOX).setPriority("alpha", 5).setPolicy("alpha", SoundKind.NOTES, high)
                .create("other-dim", "minecraft:the_nether").setBounds("other-dim", BOX).setPriority("other-dim", 99).setPolicy("other-dim", SoundKind.NOTES, high)
                .create("low", "minecraft:overworld").setBounds("low", Bounds.corners(1, 1, 1, 3, 3, 3)).setPriority("low", 1).setPolicy("low", SoundKind.NOTES, low);
        assertEquals("alpha", cfg.resolve("minecraft:overworld", 2, 65, 2, SoundKind.NOTES).orElseThrow().region().id());
        assertEquals("alpha", cfg.resolve("minecraft:overworld", 0, 64, 0, SoundKind.NOTES).orElseThrow().region().id());
        assertTrue(cfg.resolve("minecraft:overworld", 11, 65, 2, SoundKind.NOTES).isEmpty());
        assertEquals("other-dim", cfg.resolve("minecraft:the_nether", 2, 65, 2, SoundKind.NOTES).orElseThrow().region().id());
        assertTrue(cfg.resolve("minecraft:overworld", 2, 65, 2, SoundKind.JUKEBOX).isEmpty());
        assertEquals(List.of("alpha", "low", "other-dim", "zeta"), List.copyOf(cfg.regions().keySet()));
        RegionConfig disabled = cfg.setPolicy("alpha", SoundKind.NOTES, null).setPolicy("zeta", SoundKind.NOTES, null);
        assertTrue(disabled.resolve("minecraft:overworld", 2, 65, 2, SoundKind.NOTES).isEmpty());
        assertEquals("low", disabled.resolve("minecraft:overworld", 2, 2, 2, SoundKind.NOTES).orElseThrow().region().id());
        assertTrue(disabled.resolve("minecraft:overworld", 8, 65, 2, SoundKind.NOTES).isEmpty());
        assertEquals("alpha", cfg.resolve("minecraft:overworld", 2, 65, 2, SoundKind.NOTES).orElseThrow().region().id());
        RegionConfig removed = cfg.remove("alpha").remove("zeta").setPriority("low", 100);
        assertTrue(removed.resolve("minecraft:overworld", 8, 65, 2, SoundKind.NOTES).isEmpty());
        assertEquals(low, removed.resolve("minecraft:overworld", 2, 2, 2, SoundKind.NOTES).orElseThrow().policy());
    }

    @Test void independentKindsAndUpdatesPreserveOtherFields() {
        Policy notes = new Policy(160, 160, 1.0f, KEEP);
        Policy juke = new Policy(24, 24, 1.0f, FOLLOW);
        RegionConfig cfg = RegionConfig.EMPTY.create("area", "minecraft:overworld").setBounds("area", BOX).setPriority("area", 7)
                .setPolicy("area", SoundKind.NOTES, notes).setPolicy("area", SoundKind.JUKEBOX, juke);
        RegionConfig updated = cfg.updatePolicy("area", SoundKind.NOTES, p -> p.withSendRadius(80).withAudibleRadius(40).withVolume(0.5f).withVanillaMode(FOLLOW));
        Region region = updated.find("area").orElseThrow();
        assertEquals(new Policy(80, 40, 0.5f, FOLLOW), region.notes());
        assertEquals(juke, region.jukebox());
        assertEquals(BOX, region.bounds());
        assertEquals(7, region.priority());
        assertEquals(notes, cfg.find("area").orElseThrow().notes());
        assertEquals(Optional.of(juke), Optional.ofNullable(region.policy(SoundKind.JUKEBOX)));
    }

    @Test void jsonRoundTripIsLosslessStableAndRejectsBadSchemas() {
        Policy notes = new Policy(160, 160, 1.25f, KEEP);
        Policy juke = new Policy(24, 16, 0.0f, FOLLOW);
        RegionConfig cfg = RegionConfig.EMPTY.create("empty", "minecraft:the_end")
                .create("stage", "minecraft:overworld").setBounds("stage", Bounds.corners(1, 2, 3, 4, 5, 6)).setPriority("stage", 12)
                .setPolicy("stage", SoundKind.NOTES, notes).setPolicy("stage", SoundKind.JUKEBOX, juke);
        String encoded = RegionJson.encode(cfg);
        assertEquals(cfg, RegionJson.decode(encoded));
        assertEquals(encoded, RegionJson.encode(RegionJson.decode(encoded)));
        assertTrue(encoded.contains("\"schemaVersion\": 1"));
        assertNull(RegionJson.decode(encoded).find("empty").orElseThrow().bounds());
        assertThrows(ConfigException.class, () -> RegionJson.decode("{"));
        assertThrows(ConfigException.class, () -> RegionJson.decode("{}"));
        assertThrows(ConfigException.class, () -> RegionJson.decode(encoded.replace("\"schemaVersion\": 1", "\"schemaVersion\": 2")));
        assertThrows(ConfigException.class, () -> RegionJson.decode(encoded.replace("keep-original", "keep")));
        assertThrows(ConfigException.class, () -> RegionJson.decode(encoded.replace("\"volume\": 1.25", "\"volume\": \"loud\"")));
        assertThrows(ConfigException.class, () -> RegionJson.decode(encoded.replace("\"sendRadius\": 160", "\"sendRadius\": 160.5")));
        assertThrows(ConfigException.class, () -> RegionJson.decode(encoded.replace("\"sendRadius\": 160", "\"sendRadius\": 9999")));
        assertThrows(ConfigException.class, () -> RegionJson.decode(encoded.replace("minecraft:the_end", " ")));
        assertThrows(ConfigException.class, () -> RegionJson.decode("[]"));
        RegionConfig forward = RegionJson.decode(encoded.replace("\"priority\": 12", "\"priority\": 12, \"futureField\": true"));
        assertEquals(cfg, forward);
    }

    // Live jukebox reconciliation: one recipient at a time after a successful configuration edit.
    private static Policy juke(int send, int audible, float volume, VanillaMode mode) {
        return new Policy(send, audible, volume, mode);
    }

    @Test void radiusCommandRestoresWholeEnvelopeAfterShrink() {
        Policy original = new Policy(160, 160, 1.0f, KEEP);
        Policy small = original.withRadius(24);
        assertEquals(new Policy(24, 24, 1.0f, KEEP), small);
        assertEquals(original, small.withRadius(160), "expanding radius also restores the audible slope");
        Policy custom = new Policy(160, 80, 0.5f, FOLLOW);
        assertEquals(new Policy(40, 40, 0.5f, FOLLOW), custom.withRadius(40));
        assertEquals(new Policy(160, 160, 0.5f, FOLLOW), custom.withRadius(40).withRadius(160));
        assertEquals(new Policy(40, 40, 0.5f, FOLLOW), custom.withSendRadius(40));
    }

    @Test void playingCompanionKeepsItsChannelWhenPolicyBecomesSilentAndResumesOnExpand() {
        Policy original = juke(160, 160, 1.0f, KEEP);
        Policy quieter = juke(160, 160, 0.25f, KEEP);
        Policy shorter = juke(80, 60, 0.25f, KEEP);
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(true, original, true, original, 50, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, quieter, 50, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, shorter, 50, 64));
        // A listener beyond the new send radius is faded to zero on its existing channel, never stopped.
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, shorter, 80, 64));
        Policy radius40 = original.withRadius(40);
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, radius40, 100, 64));
        // The receipt still carries the last applied policy; re-expanding mid-track is an UPDATE, not a restart.
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(true, radius40, true, radius40, 100, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, radius40, true, original.withRadius(160), 100, 64));
        // Changing only vanillaMode never strips a companion's channel.
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, juke(160, 40, 1, FOLLOW), true, juke(160, 40, 1, KEEP), 40, 64));
        // Volume/audible zero are UPDATEs too, so unmuting can resume this stream.
        Policy muted = juke(160, 160, 0, KEEP);
        Policy zeroSlope = juke(160, 0, 1, KEEP);
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, muted, 20, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, zeroSlope, 20, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, zeroSlope, true, original, 20, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, muted, true, original, 20, 64));
    }

    @Test void vanillaClientIsHaltedOnceAndCanRestartOnlyWhileAlreadyTracked() {
        Policy expanded = juke(160, 160, 0.5f, FOLLOW);
        // An original client ignores V/A; beyond R it is stopped now but its receipt survives for a later expansion.
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, expanded, 50, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, expanded, 70, 64), "still inside the configured send radius");
        assertEquals(JukeboxReconcile.Action.HALT, JukeboxReconcile.decide(false, null, true, expanded, 160, 64), "strict send boundary");
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, false, expanded, 160, 64), "no repeated 1011");
        assertEquals(JukeboxReconcile.Action.RESTART, JukeboxReconcile.decide(false, null, false, expanded.withRadius(160), 70, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, expanded.withRadius(160), 70, 64));
        Policy shortFollow = juke(24, 24, 1, FOLLOW);
        assertEquals(JukeboxReconcile.Action.HALT, JukeboxReconcile.decide(false, null, true, shortFollow, 24, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, false, shortFollow, 24, 64));
        assertEquals(JukeboxReconcile.Action.RESTART, JukeboxReconcile.decide(false, null, false, shortFollow, 23.9, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, shortFollow, 23.9, 64));
        // keep-original protects the full native audience on shrink, but expansion still uses R as its upper bound.
        Policy shortKeep = juke(24, 24, 1, KEEP);
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, shortKeep, 40, 64));
        assertEquals(JukeboxReconcile.Action.HALT, JukeboxReconcile.decide(false, null, true, shortKeep, 64, 64));
        assertEquals(JukeboxReconcile.Action.RESTART, JukeboxReconcile.decide(false, null, false, shortKeep, 63.999, 64));
        // Removing a custom policy leaves a live vanilla client alone; vanilla handles its own natural falloff.
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, null, 50, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, true, null, 70, 64));
        assertEquals(JukeboxReconcile.Action.RESTART, JukeboxReconcile.decide(false, null, false, null, 63.999, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(false, null, false, null, 64, 64));
        // Defensive: a vanilla-only connection must never keep a channel that still has a private multiplier.
        assertEquals(JukeboxReconcile.Action.STOP, JukeboxReconcile.decide(false, originalForGuard(), true, shortKeep, 10, 64));
    }

    private static Policy originalForGuard() {
        return juke(160, 160, 1, KEEP);
    }

    @Test void jukeboxReconcileUsesStrictBoundariesAndDisableStillStopsOutsideVanillaRange() {
        Policy original = juke(160, 160, 1, KEEP);
        // Same already-muted policy at the far edge is a no-op; a new policy still gets delivered for muting.
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(true, original, true, original, 160, 64));
        assertEquals(JukeboxReconcile.Action.ATTACH, JukeboxReconcile.decide(true, original, true, original.withVolume(0.5f), 500, 64));
        assertEquals(JukeboxReconcile.Action.STOP, JukeboxReconcile.decide(true, original, true, null, 64, 64));
        assertEquals(JukeboxReconcile.Action.RESTORE, JukeboxReconcile.decide(true, original, true, null, 63.999, 64));
        assertEquals(JukeboxReconcile.Action.KEEP, JukeboxReconcile.decide(true, null, true, null, 50, 64));
        assertEquals(JukeboxReconcile.Action.RESTORE, JukeboxReconcile.decide(true, juke(24, 24, 1, FOLLOW), true, null, 20, 64));
        for (double invalid : new double[] { Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.001 }) {
            assertEquals(JukeboxReconcile.Action.STOP, JukeboxReconcile.decide(true, original, true, original, invalid, 64));
            assertEquals(JukeboxReconcile.Action.STOP, JukeboxReconcile.decide(false, null, true, original, invalid, 64));
        }
    }
}
