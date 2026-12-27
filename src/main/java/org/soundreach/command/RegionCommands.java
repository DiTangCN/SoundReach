package org.soundreach.command;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import org.soundreach.core.Bounds;
import org.soundreach.core.ConfigException;
import org.soundreach.core.Policy;
import org.soundreach.core.Region;
import org.soundreach.core.RegionConfig;
import org.soundreach.core.SoundKind;
import org.soundreach.core.VanillaMode;
import org.soundreach.persist.RegionService;

/** /soundreach region ...; permission (gamemasters) is attached to the root in ServerBootstrap. */
public final class RegionCommands {
    private static final Set<String> RESERVED = Set.of("create", "remove", "list", "info");
    private RegionCommands() {}

    public static ArgumentBuilder<CommandSourceStack, ?> build() {
        return Commands.literal("region")
                .then(Commands.literal("create").then(Commands.argument("id", StringArgumentType.word()).executes(RegionCommands::create)))
                .then(Commands.literal("remove").then(Commands.argument("id", StringArgumentType.word()).executes(RegionCommands::remove)))
                .then(Commands.literal("list").executes(RegionCommands::list))
                .then(Commands.literal("info").then(Commands.argument("id", StringArgumentType.word()).executes(RegionCommands::info)))
                .then(forRegion());
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> forRegion() {
        return Commands.argument("id", StringArgumentType.word())
                .then(Commands.literal("bounds")
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos()).executes(RegionCommands::bounds))))
                .then(Commands.literal("priority").then(Commands.argument("value", IntegerArgumentType.integer(Region.MIN_PRIORITY, Region.MAX_PRIORITY)).executes(RegionCommands::priority)))
                .then(policyNode("notes", SoundKind.NOTES))
                .then(policyNode("jukebox", SoundKind.JUKEBOX));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> policyNode(String name, SoundKind kind) {
        return Commands.literal(name)
                .then(Commands.literal("enable")
                        .then(Commands.argument("sendRadius", IntegerArgumentType.integer(0, Policy.MAX_RADIUS))
                                .then(Commands.argument("audibleRadius", IntegerArgumentType.integer(0, Policy.MAX_RADIUS))
                                        .then(Commands.argument("volume", FloatArgumentType.floatArg(0.0f, Policy.MAX_VOLUME))
                                                .then(enableMode("keep-original", VanillaMode.KEEP_ORIGINAL, kind))
                                                .then(enableMode("follow-range", VanillaMode.FOLLOW_RANGE, kind))))))
                .then(Commands.literal("radius").then(Commands.argument("value", IntegerArgumentType.integer(0, Policy.MAX_RADIUS)).executes(ctx -> {
                    String id = StringArgumentType.getString(ctx, "id");
                    int value = IntegerArgumentType.getInteger(ctx, "value");
                    return commit(ctx, c -> c.updatePolicy(id, kind, p -> p.withRadius(value)), id + " " + kind.commandName() + ": sendRadius=" + value + ", audibleRadius=" + value);
                })))
                .then(Commands.literal("audible").then(Commands.argument("value", IntegerArgumentType.integer(0, Policy.MAX_RADIUS)).executes(ctx -> {
                    String id = StringArgumentType.getString(ctx, "id");
                    int value = IntegerArgumentType.getInteger(ctx, "value");
                    return commit(ctx, c -> c.updatePolicy(id, kind, p -> p.withAudibleRadius(value)), id + " " + kind.commandName() + ": audibleRadius=" + value);
                })))
                .then(Commands.literal("volume").then(Commands.argument("value", FloatArgumentType.floatArg(0.0f, Policy.MAX_VOLUME)).executes(ctx -> {
                    String id = StringArgumentType.getString(ctx, "id");
                    float value = FloatArgumentType.getFloat(ctx, "value");
                    return commit(ctx, c -> c.updatePolicy(id, kind, p -> p.withVolume(value)), id + " " + kind.commandName() + ": volume=" + value);
                })))
                .then(Commands.literal("vanilla-mode")
                        .then(modeChange("keep-original", VanillaMode.KEEP_ORIGINAL, kind))
                        .then(modeChange("follow-range", VanillaMode.FOLLOW_RANGE, kind)))
                .then(Commands.literal("disable").executes(ctx -> {
                    String id = StringArgumentType.getString(ctx, "id");
                    return commit(ctx, c -> c.setPolicy(id, kind, null), id + " " + kind.commandName() + ": disabled");
                }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> enableMode(String label, VanillaMode mode, SoundKind kind) {
        return Commands.literal(label).executes(ctx -> {
            String id = StringArgumentType.getString(ctx, "id");
            int send = IntegerArgumentType.getInteger(ctx, "sendRadius");
            int audible = IntegerArgumentType.getInteger(ctx, "audibleRadius");
            float volume = FloatArgumentType.getFloat(ctx, "volume");
            // Construct inside the transaction so validation errors never escape or partially mutate config.
            return commit(ctx, c -> c.setPolicy(id, kind, new Policy(send, audible, volume, mode)),
                    id + " " + kind.commandName() + ": enabled (sendRadius=" + send + ", audibleRadius=" + audible + ", volume=" + volume + ", vanillaMode=" + mode.wireName() + ")");
        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> modeChange(String label, VanillaMode mode, SoundKind kind) {
        return Commands.literal(label).executes(ctx -> {
            String id = StringArgumentType.getString(ctx, "id");
            return commit(ctx, c -> c.updatePolicy(id, kind, p -> p.withVanillaMode(mode)), id + " " + kind.commandName() + ": vanillaMode=" + mode.wireName());
        });
    }

    private static int create(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        String dimension = RegionService.dimension(ctx.getSource().getLevel());
        return commit(ctx, c -> {
            if (RESERVED.contains(id)) throw new ConfigException("region id is reserved: " + id);
            return c.create(id, dimension);
        }, "Created region '" + id + "' in " + dimension + ". Set bounds and enable notes/jukebox policies next.");
    }

    private static int remove(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        return commit(ctx, c -> c.remove(id), "Removed region '" + id + "'.");
    }

    private static int bounds(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        BlockPos from = BlockPosArgument.getBlockPos(ctx, "from");
        BlockPos to = BlockPosArgument.getBlockPos(ctx, "to");
        Bounds value = Bounds.corners(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
        return commit(ctx, c -> c.setBounds(id, value), id + ": bounds=" + formatBounds(value) + " (inclusive block coordinates)");
    }

    private static int priority(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        int value = IntegerArgumentType.getInteger(ctx, "value");
        return commit(ctx, c -> c.setPriority(id, value), id + ": priority=" + value);
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        RegionConfig config = RegionService.config(ctx.getSource().getServer());
        StringBuilder message = new StringBuilder("SoundReach regions (" + config.regions().size() + "):");
        for (Region region : config.regions().values()) message.append('\n').append(format(region));
        if (config.regions().isEmpty()) message.append(" none");
        ctx.getSource().sendSuccess(() -> Component.literal(message.toString()), false);
        return config.regions().size();
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        String id = StringArgumentType.getString(ctx, "id");
        return RegionService.config(ctx.getSource().getServer()).find(id).map(region -> {
            ctx.getSource().sendSuccess(() -> Component.literal(format(region)), false);
            return 1;
        }).orElseGet(() -> {
            ctx.getSource().sendFailure(Component.literal("SoundReach: unknown region: " + id));
            return 0;
        });
    }

    private static int commit(CommandContext<CommandSourceStack> ctx, UnaryOperator<RegionConfig> operation, String success) {
        try {
            RegionService.update(ctx.getSource().getServer(), operation);
            ctx.getSource().sendSuccess(() -> Component.literal("SoundReach: " + success), true);
            return 1;
        } catch (ConfigException error) {
            ctx.getSource().sendFailure(Component.literal("SoundReach: rejected: " + error.getMessage()));
            return 0;
        }
    }

    private static String format(Region r) {
        return r.id() + " | " + r.dimension() + " | priority=" + r.priority() + " | bounds=" + formatBounds(r.bounds())
                + "\n  notes: " + format(r.notes()) + "\n  jukebox: " + format(r.jukebox());
    }

    private static String formatBounds(Bounds b) {
        if (b == null) return "unset";
        return "[" + b.minX() + "," + b.minY() + "," + b.minZ() + "]..[" + b.maxX() + "," + b.maxY() + "," + b.maxZ() + "]";
    }

    private static String format(Policy p) {
        if (p == null) return "disabled";
        return "sendRadius=" + p.sendRadius() + " audibleRadius=" + p.audibleRadius() + " volume=" + p.volume()
                + " vanillaMode=" + p.vanillaMode().wireName();
    }
}
