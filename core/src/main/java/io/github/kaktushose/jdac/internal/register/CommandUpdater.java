package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.definitions.interactions.command.ContextCommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.ContextSignature;
import io.github.kaktushose.jdac.internal.JDAContext;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.JDACScope;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Function;
import java.util.function.Supplier;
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
    private final CommandRegistryImpl commandRegistry;
    private final LocalizationFunction localizationFunction;
    private final JDACIntrospectionImpl introspection;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(Thread.ofVirtual().name("jdac-command-update-", 0).factory());

    /// Constructs a new CommandUpdater.
    public CommandUpdater(JDAContext jdaContext,
                          GuildScopeProvider guildScopeProvider,
                          CommandRegistryImpl commandRegistry,
                          LocalizationFunction localizationFunction,
                          JDACIntrospectionImpl introspection) {
        this.introspection = introspection;
        this.jdaContext = jdaContext;
        this.guildScopeProvider = guildScopeProvider;
        this.commandRegistry = commandRegistry;
        this.localizationFunction = localizationFunction;
    }

    /// Sends the [SlashCommandData] to Discord. This is equivalent to calling [#updateGuildCommands(Collection)] with
    /// `null` and [#updateGlobalCommands()].
    ///
    /// @return a [CompletableFuture] completing once Discord answered for every update
    public CompletableFuture<Void> updateAllCommands() {
        return run(() -> CompletableFuture.allOf(sendGuildCommands(null), sendGlobalCommands()));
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
    ///
    /// @return a [CompletableFuture] completing once Discord answered
    public CompletableFuture<Void> updateGlobalCommands() {
        return run(this::sendGlobalCommands);
    }

    /// Sends the guild commands to Discord. If JDA refuses the commands of a guild, for example because the
    /// [GuildScopeProvider] assigns more commands than Discord allows, the error is logged and the other guilds are
    /// still updated. This applies at startup as well.
    ///
    /// @param guilds the guilds to update or `null` to update every cached guild
    /// @return a [CompletableFuture] completing once Discord answered for every guild
    public CompletableFuture<Void> updateGuildCommands(@Nullable Collection<Guild> guilds) {
        return run(() -> sendGuildCommands(guilds));
    }

    /// Sends the guild commands of every guild whose update was postponed because it wasn't cached to Discord. If
    /// commands defined in code use [io.github.kaktushose.jdac.annotations.interactions.CommandScope#GUILD], every
    /// cached guild is updated, as the [GuildScopeProvider] may assign them to other guilds than before.
    ///
    /// @return a [CompletableFuture] completing once Discord answered for every guild
    public CompletableFuture<Void> updatePostponedGuildCommands() {
        return run(() -> commandRegistry.scoped().isEmpty()
                ? sendGuildCommandsById(commandRegistry.takePostponedGuilds())
                : sendGuildCommands(null));
    }

    /// Sends the guild commands of every changed guild and then the global commands if they changed to Discord. A guild
    /// whose update fails is logged and doesn't stop the others.
    ///
    /// @param changes the [CommandRegistryImpl.Changes] to send
    /// @return a [CompletableFuture] completing once Discord answered for every update
    public CompletableFuture<Void> update(CommandRegistryImpl.Changes changes) {
        return run(() -> CompletableFuture.allOf(
                sendGuildCommandsById(changes.guilds()),
                changes.global() ? sendGlobalCommands() : CompletableFuture.completedFuture(null)
        ));
    }

    /// Builds the commands defined in code without sending them, thus declaration errors such as duplicate commands
    /// are thrown on the calling thread.
    public void validate() {
        LocalizationFunction none = _ -> Map.of();
        commandData(commandRegistry.global(), none);
        commandData(commandRegistry.scoped(), none);
    }

    /// Waits until every update requested before was built and handed to JDA.
    public void awaitUpdates() {
        run(() -> CompletableFuture.completedFuture(null)).join();
    }

    /// Waits for the given update if it was requested inside a runtime (scope [JDACScope#RUNTIME] or later), for example
    /// in an interaction controller method, and throws its failure. Outside a runtime the update stays in the background
    /// and its failures are only logged.
    ///
    /// @param update the update to complete
    public static void complete(CompletableFuture<Void> update) {
        if (!insideRuntime()) {
            return;
        }
        try {
            update.join();
        } catch (CompletionException e) {
            switch (e.getCause()) {
                case RuntimeException cause -> {
                    cause.addSuppressed(e);
                    throw cause;
                }
                case Error cause -> throw cause;
                case null, default -> throw e;
            }
        }
    }

    private static boolean insideRuntime() {
        return JDACIntrospection.accessible()
                && JDACIntrospection.accessScoped().scope().priority() >= JDACScope.RUNTIME.priority();
    }

    /// Stops accepting updates. Updates already submitted still run.
    public void shutdown() {
        executor.shutdown();
    }

    /// Runs an update on the update thread, one after another, thus an update built from an older state of the
    /// [CommandRegistryImpl] is never sent after a newer one. The update runs with the introspection of
    /// [io.github.kaktushose.jdac.JDACommands] bound. An update that fails before it reaches Discord is logged. After
    /// [#shutdown()] the returned future fails with an [IllegalStateException].
    private CompletableFuture<Void> run(Supplier<CompletableFuture<Void>> update) {
        CompletableFuture<CompletableFuture<Void>> built;
        try {
            built = CompletableFuture.supplyAsync(
                    () -> ScopedValue.where(JDACIntrospectionImpl.INTROSPECTION, introspection).call(update::get), executor);
        } catch (RejectedExecutionException e) {
            log.warn("Dropping a command update, JDACommands is shut down");
            return CompletableFuture.failedFuture(new IllegalStateException("Commands can't be updated after JDACommands is shut down", e));
        }
        built.exceptionally(error -> {
            log.error("Couldn't build the command update", error);
            return null;
        });
        return built.thenCompose(Function.identity());
    }

    private CompletableFuture<Void> sendGlobalCommands() {
        log.debug("Updating global commands...");
        var commands = commandData(commandRegistry.global(), localizationFunction);
        commands.addAll(commandRegistry.runtimeGlobal(localizationFunction));
        List<CompletableFuture<?>> sent = new ArrayList<>();
        jdaContext.performTask(jda -> {
            try {
                sent.add(logFailure(jda.updateCommands().addCommands(commands).submit(), "the global commands"));
            } catch (IllegalArgumentException e) {
                log.error("Couldn't update the global commands", e);
                sent.add(CompletableFuture.failedFuture(e));
            }
        }, false);
        log.debug("Registered global command(s): {}", commands.stream().map(CommandData::getName).collect(Collectors.toSet()));
        return CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new));
    }

    private CompletableFuture<Void> sendGuildCommands(@Nullable Collection<Guild> guilds) {
        if (guilds != null && guilds.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        log.debug("Updating guild commands...");
        Set<Long> ids = null;
        if (guilds == null) {
            commandRegistry.takePostponedGuilds();
        } else {
            ids = guilds.stream().map(Guild::getIdLong).collect(Collectors.toSet());
            commandRegistry.updated(ids);
        }
        var guildMapping = getGuildMapping(ids);

        Stream<Guild> update = guilds == null ? jdaContext.getGuildCache().stream() : guilds.stream();
        List<CompletableFuture<?>> sent = new ArrayList<>();
        update.forEach(guild -> {
            log.debug("Updating guild commands for guild: {}", guild);
            var commands = guildMapping.getOrDefault(guild.getIdLong(), Collections.emptySet());

            try {
                sent.add(logFailure(guild.updateCommands().addCommands(commands).submit(), guild));
                log.debug("Registered guild command(s) {} for {}", commands.stream().map(CommandData::getName).collect(Collectors.toSet()), guild);
            } catch (IllegalArgumentException e) {
                log.error("Couldn't update the commands of {}", guild, e);
                sent.add(CompletableFuture.failedFuture(e));
            }
        });
        return CompletableFuture.allOf(sent.toArray(CompletableFuture[]::new));
    }

    /// Sends the guild commands of the guilds with the given ids to Discord. Ids of guilds that aren't in the guild
    /// cache are recorded as postponed in the [CommandRegistryImpl], the next [#updatePostponedGuildCommands()]
    /// retries them.
    private CompletableFuture<Void> sendGuildCommandsById(Set<Long> ids) {
        List<Guild> guilds = new ArrayList<>();
        List<Long> uncached = new ArrayList<>();
        for (long id : ids) {
            Guild guild = jdaContext.getGuildCache().getElementById(id);
            if (guild == null) {
                log.debug("Postponing command update for guild {}, it isn't cached", id);
                uncached.add(id);
            } else {
                guilds.add(guild);
            }
        }
        commandRegistry.postpone(uncached);
        return guilds.isEmpty() ? CompletableFuture.completedFuture(null) : sendGuildCommands(guilds);
    }

    private static <T> CompletableFuture<T> logFailure(CompletableFuture<T> request, Object target) {
        return request.whenComplete((_, error) -> {
            if (error != null) {
                log.error("Couldn't update the commands of {}", target, error);
            }
        });
    }

    private Map<Long, Set<CommandData>> getGuildMapping(@Nullable Set<Long> ids) {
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
        commandRegistry.runtimeByGuild(ids, localizationFunction).forEach((id, runtime) ->
                guildMapping.computeIfAbsent(id, _ -> new HashSet<>()).addAll(runtime));
        return guildMapping;
    }
}
