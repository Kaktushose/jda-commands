package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.definitions.interactions.CommandRegistry;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.definitions.interactions.command.ContextCommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.ContextSignature;
import io.github.kaktushose.jdac.internal.JDAContext;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import io.github.kaktushose.jdac.scope.GuildScopeProvider;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/// Class that sends the [CommandData] to Discord.
///
/// @implNote Uses a [CommandTree] to properly transpile the [CommandEntry]s of all slash commands to [SlashCommandData].
/// @see CommandTree
@ApiStatus.Internal
public final class CommandUpdater {

    private static final Logger log = JDACLogger.getLogger(CommandUpdater.class);
    private final JDAContext jdaContext;
    private final GuildScopeProvider guildScopeProvider;
    private final CommandRegistry commandRegistry;
    private final LocalizationFunction localizationFunction;

    /// Constructs a new CommandUpdater.
    public CommandUpdater(JDAContext jdaContext,
                          GuildScopeProvider guildScopeProvider,
                          CommandRegistry commandRegistry,
                          LocalizationFunction localizationFunction) {
        this.jdaContext = jdaContext;
        this.guildScopeProvider = guildScopeProvider;
        this.commandRegistry = commandRegistry;
        this.localizationFunction = localizationFunction;
    }

    /// Sends the [SlashCommandData] to Discord. This is equivalent to calling [#updateGlobalCommands()] and
    /// [#updateGuildCommands(Collection)()] each.
    public void updateAllCommands() {
        updateGuildCommands(null);
        updateGlobalCommands();
    }

    /// Transforms the given [CommandEntry]s to [CommandData]. Slash commands are merged into a [CommandTree].
    ///
    /// @param entries              the [CommandEntry]s to transform
    /// @param localizationFunction the [LocalizationFunction] to set
    /// @return the [CommandData]
    public static Set<CommandData> commandData(Collection<CommandEntry> entries, LocalizationFunction localizationFunction) {
        var tree = new CommandTree(entries.stream()
                .filter(entry -> entry.type() == Command.Type.SLASH)
                .toList()
        );
        Set<CommandData> commands = new HashSet<>(tree.getSlashCommandData(localizationFunction));
        log.debug("Generated slash command tree:\n{}", tree);
        entries.stream()
                .filter(entry -> entry.definition() instanceof ContextCommandDefinition)
                .map(entry -> ((ContextCommandDefinition) entry.definition()).toJDAEntity(new ContextSignature(entry.name())))
                .forEach(commands::add);

        for (CommandData command : commands) {
            command.setLocalizationFunction(localizationFunction);
        }

        return commands;
    }

    /// Sends all global commands to Discord.
    public void updateGlobalCommands() {
        log.debug("Updating global commands...");
        var commands = commandData(commandRegistry.global(), localizationFunction);
        commands.addAll(commandRegistry.runtimeGlobal(localizationFunction));
        jdaContext.performTask(jda -> jda.updateCommands().addCommands(commands).queue(), false);
        log.debug("Registered global command(s): {}", commands.stream().map(CommandData::getName).collect(Collectors.toSet()));
    }

    /// Sends the guild commands to Discord.
    public void updateGuildCommands(@Nullable Collection<Guild> guilds) {
        log.debug("Updating guild commands...");
        var guildMapping = getGuildMapping();

        Stream<Guild> update;
        if (guilds == null) {
            update = jdaContext.getGuildCache().stream();
        } else {
            update = guilds.stream();
        }

        update.forEach(guild -> {
            log.debug("Updating guild commands for guild: {}", guild);
            var commands = guildMapping.getOrDefault(guild.getIdLong(), Collections.emptySet());

            guild.updateCommands().addCommands(commands).queue();
            log.debug("Registered guild command(s) {} for {}", commands.stream().map(CommandData::getName).collect(Collectors.toSet()), guild);
        });
    }

    /// Sends the guild commands of the guilds with the given ids to Discord. Ids of guilds that aren't in the guild
    /// cache are skipped, the next update of all guilds covers them.
    ///
    /// @param ids the ids of the guilds to update
    public void updateGuildCommandsById(Set<Long> ids) {
        List<Guild> guilds = new ArrayList<>();
        for (long id : ids) {
            Guild guild = jdaContext.getGuildCache().getElementById(id);
            if (guild == null) {
                log.debug("Skipping command update for guild {}, it isn't cached", id);
            } else {
                guilds.add(guild);
            }
        }
        if (!guilds.isEmpty()) {
            updateGuildCommands(guilds);
        }
    }

    private Map<Long, Set<CommandData>> getGuildMapping() {
        var commands = commandData(commandRegistry.scoped(), localizationFunction);
        log.debug("Interactions eligible for registration: {}", commands.stream().map(CommandData::getName).collect(Collectors.toSet()));

        Map<Long, Set<CommandData>> guildMapping = new HashMap<>();
        for (var command : commands) {
            // create a copy so that a user doesn't modify the command data used for registration
            var guildIds = guildScopeProvider.apply(CommandData.fromData(command.toData()));
            if (guildIds.isEmpty()) {
                log.debug("No guilds provided for command \"{}\"", command.getName());
            } else {
                log.debug("Using guild(s) {} for command \"{}\"", guildIds, command.getName());
            }
            guildIds.forEach(id -> {
                guildMapping.putIfAbsent(id, new HashSet<>());
                guildMapping.get(id).add(command);
            });
        }
        commandRegistry.runtimeByGuild(localizationFunction).forEach((id, runtime) ->
                guildMapping.computeIfAbsent(id, _ -> new HashSet<>()).addAll(runtime));
        return guildMapping;
    }
}
