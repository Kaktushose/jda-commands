package io.github.kaktushose.jdac;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.CommandScope;
import io.github.kaktushose.jdac.annotations.interactions.EntityMenu;
import io.github.kaktushose.jdac.annotations.interactions.Interaction;
import io.github.kaktushose.jdac.annotations.interactions.RuntimeInteraction;
import io.github.kaktushose.jdac.annotations.interactions.StringMenu;
import io.github.kaktushose.jdac.definitions.description.ClassFinder;
import io.github.kaktushose.jdac.definitions.interactions.CommandRegistry;
import io.github.kaktushose.jdac.definitions.interactions.CustomId;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeCommand;
import io.github.kaktushose.jdac.definitions.interactions.command.RuntimeContextCommand;
import io.github.kaktushose.jdac.definitions.interactions.component.ButtonDefinition;
import io.github.kaktushose.jdac.definitions.interactions.component.menu.SelectMenuDefinition;
import io.github.kaktushose.jdac.dispatching.JDAEventListener;
import io.github.kaktushose.jdac.embeds.Embed;
import io.github.kaktushose.jdac.embeds.EmbedConfig;
import io.github.kaktushose.jdac.embeds.EmbedDataSource;
import io.github.kaktushose.jdac.embeds.internal.Embeds;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.exceptions.internal.JDACException;
import io.github.kaktushose.jdac.internal.JDAContext;
import io.github.kaktushose.jdac.internal.logging.JDACLogger;
import io.github.kaktushose.jdac.internal.register.CommandUpdater;
import io.github.kaktushose.jdac.internal.register.RuntimeCommands;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.property.JDACScope;
import io.github.kaktushose.jdac.property.events.FrameworkShutdownEvent;
import io.github.kaktushose.jdac.property.events.FrameworkStartEvent;
import io.github.kaktushose.jdac.property.internal.IntrospectionEventManager;
import io.github.kaktushose.jdac.property.internal.JDACInternalProperties;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
import io.github.kaktushose.jdac.property.internal.extension.Extensions;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.selections.SelectMenu;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.sharding.ShardManager;
import org.slf4j.Logger;

import java.util.*;

import static io.github.kaktushose.jdac.property.JDACProperty.LOCALIZATION_FUNCTION;
import static io.github.kaktushose.jdac.property.JDACProperty.LOCALIZE_COMMANDS;

/// The main entry point of the JDA-Commands framework. This class includes methods to manage the overall framework
/// while running.
///
/// Instances of this class can be created by using one of the "start" or "builder" methods.
public final class JDACommands {
    private static final Logger log = JDACLogger.getLogger(JDACommands.class);

    private final JDAEventListener jdaEventListener;
    private final CommandUpdater updater;
    private final JDACIntrospectionImpl introspection;
    private final RuntimeCommands runtimeCommands;

    JDACommands(JDACIntrospectionImpl.Builder builder) {
        this.introspection = builder
                .addFallback(JDACProperty.JDA_COMMANDS, _ -> this)
                .build();

        var jdaContext = introspection.get(JDACInternalProperties.JDA_CONTEXT);

        jdaContext.performTask(jda -> jda.setEventManager(new IntrospectionEventManager(jda.getEventManager(), introspection)), false);

        this.updater = new CommandUpdater(
                jdaContext,
                introspection.get(JDACProperty.GUILD_SCOPE_PROVIDER),
                introspection.get(JDACProperty.COMMAND_REGISTRY),
                introspection.get(LOCALIZE_COMMANDS) ? introspection.get(LOCALIZATION_FUNCTION) : (_) -> Map.of()
        );
        this.runtimeCommands = new RuntimeCommands(introspection.get(JDACInternalProperties.INTERACTION_REGISTRY));

        this.jdaEventListener = new JDAEventListener();
    }

    /// Creates a new JDACommands instance and starts the frameworks, including scanning the classpath for annotated classes.
    /// This uses reflections for some functionality.
    ///
    /// If any exception while configuration/start of JDA-Commands is thrown, the JDA instance if shutdown per default.
    /// This can be configured by setting [JDACBuilder#shutdownJDA(boolean)] to `false`.
    ///
    /// @param jda the corresponding [JDA] instance
    /// @return a new JDACommands instance
    public static JDACommands start(JDA jda) {
        return builder(jda).start();
    }

    /// Creates a new JDACommands instance and starts the frameworks, including scanning the classpath for annotated classes.
    /// This uses reflections for some functionality.
    ///
    /// If any exception while configuration/start of JDA-Commands is thrown, the JDA instance if shutdown per default.
    /// This can be configured by setting [JDACBuilder#shutdownJDA(boolean)] to `false`.
    ///
    /// @param shardManager the corresponding [ShardManager] instance
    /// @return a new JDACommands instance
    public static JDACommands start(ShardManager shardManager) {
        return builder(shardManager).start();
    }

    /// Create a new builder.
    ///
    /// @param jda the corresponding [JDA] instance
    /// @return a new [JDACBuilder]
    public static JDACBuilder builder(JDA jda) {
        return new JDACBuilder(new JDAContext(jda));
    }

    /// Create a new builder.
    ///
    /// @param shardManager the corresponding [ShardManager] instance
    /// @return a new [JDACBuilder]
    public static JDACBuilder builder(ShardManager shardManager) {
        return new JDACBuilder(new JDAContext(shardManager));
    }

    void start(Extensions extensions) {
        ScopedValue.where(JDACIntrospectionImpl.INTROSPECTION, introspection).run(() -> {
            ClassFinder classFinder = introspection.get(JDACProperty.MERGED_CLASS_FINDER);

            introspection.get(JDACInternalProperties.INTERACTION_REGISTRY).index(classFinder.search(Interaction.class), introspection.get(JDACProperty.GLOBAL_COMMAND_CONFIG));
            commands().index();
            updater.updateAllCommands();

            introspection.get(JDACInternalProperties.JDA_CONTEXT).performTask(it -> it.addEventListener(jdaEventListener), false);

            log.debug("Run Extension#onStart()");
            extensions.callOnStart(this);

            System.out.printf("\n%s\n\n", JDACException.errorMessage("starting-message"));

            introspection.publish(new FrameworkStartEvent());
        });
    }

    /// Shuts down this JDACommands instance, making it unable to receive any events from Discord.
    /// This will **not** unregister any slash commands.
    ///
    /// If [JDACBuilder#shutdownJDA(boolean)] is set to `true``, the underlying [JDA] or [ShardManager] instance will
    /// be shutdown too.
    public void shutdown() {
        introspection.publish(new FrameworkShutdownEvent());

        JDAContext jdaContext = introspection.get(JDACInternalProperties.JDA_CONTEXT);

        jdaContext.performTask(jda -> jda.removeEventListener(jdaEventListener), false);

        if (introspection.get(JDACProperty.SHUTDOWN_JDA)) {
            jdaContext.shutdown();
        }
    }

    /// Registers a runtime command that consists of the given [RuntimeCommand]s. The commands must share the same root
    /// name and can be executed right after registration. The components and modals of the handler classes get
    /// registered once, when a handler class is registered for the first time.
    ///
    /// The command gets registered as a guild command for the given guilds or as a global command if no guilds are
    /// given. Each guild can have its own command with the same name.
    ///
    /// This doesn't update the commands at Discord. You have to call [#updateGuildCommands(Collection)] or
    /// [#updateGlobalCommands()] afterwards.
    ///
    /// @param guilds   the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param commands the [RuntimeCommand]s to register
    /// @throws InvalidDeclarationException if the commands don't share the same root name, if an option type doesn't
    ///                                     support its minimum or maximum, if a component or modal method of a handler
    ///                                     class is declared incorrectly or if Discord doesn't accept them
    /// @throws ConfigurationException      if no type adapter exists for one of the option types, if an annotated slash
    ///                                     command with the same name exists or if a runtime command with the same name
    ///                                     is already registered for one of the guilds or in the other [CommandScope]
    @UnstableApi
    public void register(Set<Long> guilds, RuntimeCommand... commands) {
        var definitions = Arrays.stream(commands)
                .map(command -> command.toDefinition(
                        introspection.get(JDACProperty.GLOBAL_COMMAND_CONFIG),
                        introspection.get(JDACProperty.MESSAGE_RESOLVER),
                        introspection.get(JDACInternalProperties.INTERACTION_REGISTRY).validators()
                ))
                .toList();
        Arrays.stream(commands).map(RuntimeCommand::handler).distinct().forEach(this::registerComponents);
        register(Objects.requireNonNull(definitions.getFirst().signature()).name().split(" ")[0], definitions, guilds);
    }

    /// Registers a [RuntimeContextCommand]. The command can be executed right after registration. The components and
    /// modals of the handler class get registered once, when the handler class is registered for the first time.
    ///
    /// The command gets registered as a guild command for the given guilds or as a global command if no guilds are
    /// given. Each guild can have its own command with the same name.
    ///
    /// This doesn't update the commands at Discord. You have to call [#updateGuildCommands(Collection)] or
    /// [#updateGlobalCommands()] afterwards.
    ///
    /// @param guilds  the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @param command the [RuntimeContextCommand] to register
    /// @throws InvalidDeclarationException if Discord doesn't accept the command, if a user context command can be
    ///                                     used outside of guilds or if a component or modal method of the handler
    ///                                     class is declared incorrectly
    /// @throws ConfigurationException      if an annotated context command or a runtime command with the same name is
    ///                                     already registered for one of the guilds or in the other [CommandScope]
    @UnstableApi
    public void register(Set<Long> guilds, RuntimeContextCommand<?> command) {
        var definition = command.toDefinition(introspection.get(JDACProperty.GLOBAL_COMMAND_CONFIG));
        registerComponents(command.handler());
        register(command.name(), List.of(definition), guilds);
    }

    private void registerComponents(Class<?> handler) {
        runtimeCommands.components(handler, introspection.get(JDACProperty.GLOBAL_COMMAND_CONFIG));
    }

    /// Registers a runtime command that is defined by a class annotated with [RuntimeInteraction]. Its methods are
    /// declared like the ones of an [Interaction] class and the given name is used like the value of [Interaction], thus
    /// the methods can define sub commands and sub command groups. User and message context commands can be defined
    /// as well, their names aren't affected by the given name. The components and modals of the class get
    /// registered once, when the class is registered for the first time. The command can be executed right after
    /// registration.
    ///
    /// This doesn't update the commands at Discord. You have to call [#updateGuildCommands(Collection)] or
    /// [#updateGlobalCommands()] afterwards.
    ///
    /// @param controller  the class annotated with [RuntimeInteraction]
    /// @param name        the root name of the command
    /// @param description the description of the method without a sub command name or a blank [String] to use the one
    ///                    of the annotation
    /// @param guilds      the ids of the guilds to register the command for or an empty [Set] for a global command
    /// @throws InvalidDeclarationException if the class isn't annotated with [RuntimeInteraction], a method is declared
    ///                                     incorrectly or if Discord doesn't accept the command
    /// @throws ConfigurationException      if no type adapter exists for one of the option types, if an annotated slash
    ///                                     command with the same name exists or if a runtime command with the same name
    ///                                     is already registered for one of the guilds or in the other [CommandScope]
    @UnstableApi
    public void register(Class<?> controller, String name, String description, Set<Long> guilds) {
        var definitions = runtimeCommands
                .definitions(controller, name, description, introspection.get(JDACProperty.GLOBAL_COMMAND_CONFIG));
        register(name, definitions, guilds);
    }

    private void register(String name, List<? extends CommandDefinition> definitions, Set<Long> guilds) {
        commands().add(name, definitions.stream().map(CommandEntry::of).toList(), guilds);
        log.debug("Registered runtime command(s) {} for guild(s) {}", definitions.stream().map(CommandDefinition::displayName).toList(),
                guilds.isEmpty()
                        ? "GLOBAL"
                        : guilds);
    }

    /// Unregisters a global runtime command. Annotated commands can't be unregistered.
    ///
    /// This doesn't update the commands at Discord. You have to call [#updateGlobalCommands()] afterwards.
    ///
    /// @param name the root name of the command
    /// @return `true` if a global runtime command with the given name was registered
    @UnstableApi
    public boolean unregister(String name) {
        return commands().remove(null, name);
    }

    /// Unregisters a runtime command for the given guild. The command stays registered for its other guilds.
    /// Annotated commands can't be unregistered.
    ///
    /// This doesn't update the commands at Discord. You have to call [#updateGuildCommands(Collection)] afterwards.
    ///
    /// @param guildId the id of the guild
    /// @param name    the root name of the command
    /// @return `true` if a runtime command with the given name was registered for the guild
    @UnstableApi
    public boolean unregister(long guildId, String name) {
        return commands().remove(guildId, name);
    }

    /// Gets the [CommandRegistry] mapping the commands known to Discord to their definitions.
    ///
    /// @return the [CommandRegistry]
    @UnstableApi
    public CommandRegistry commands() {
        return introspection.get(JDACProperty.COMMAND_REGISTRY);
    }

    /// Updates all slash commands that are registered with [CommandScope#GLOBAL].
    public void updateGlobalCommands() {
        updater.updateGlobalCommands();
    }

    /// Updates all slash commands that are registered with [CommandScope#GUILD]
    public void updateGuildCommands() {
        updater.updateGuildCommands(null);
    }

    /// Updates all slash commands that are registered with [CommandScope#GUILD] for the given [Guild]s.
    ///
    /// @param guilds a [Collection] of guilds to update.
    public void updateGuildCommands(Collection<Guild> guilds) {
        updater.updateGuildCommands(Objects.requireNonNull(guilds));
    }

    /// Gets a [`Button`][io.github.kaktushose.jdac.annotations.interactions.Button] based on the method name
    /// and the given class and transforms it into a JDA [Button].
    ///
    /// The button will be [`Runtime`]({@docRoot}/index.html#runtime-concept-heading) independent.
    /// This may be useful if you want to send a message without using the framework.
    ///
    /// @param button the name of the button in the format `FullClassNameWithPackage.method``
    /// @return the JDA [Button]
    public Button getButton(Class<?> origin, String button) {
        var id = String.valueOf((origin.getName() + button).hashCode());
        var definition = introspection.get(JDACInternalProperties.INTERACTION_REGISTRY).find(ButtonDefinition.class, false, it -> it.definitionId().equals(id));
        return definition.toJDAEntity(CustomId.independent(definition.definitionId()));
    }

    /// Gets a [StringMenu] or [EntityMenu] based on the method name and the given class and transforms it
    /// into a JDA [SelectMenu].
    ///
    /// The select menu will be [`Runtime`]({@docRoot}/index.html#runtime-concept-heading) independent.
    /// This may be useful if you want to send a component without using the framework.
    ///
    /// @param origin the [Class] of the method
    /// @param menu   the name of the button in the format `FullClassNameWithPackage.method``
    /// @return the JDA [SelectMenu]
    public SelectMenu getSelectMenu(Class<?> origin, String menu) {
        var id = String.valueOf((origin.getName() + menu).hashCode());
        var definition = introspection.get(JDACInternalProperties.INTERACTION_REGISTRY).find(SelectMenuDefinition.class, false, it -> it.definitionId().equals(id));
        return (SelectMenu) definition.toJDAEntity(CustomId.independent(definition.definitionId()));
    }

    /// Gets an [Embed] based on the given name.
    ///
    /// Use [#findEmbed(String)] if you cannot ensure that the [Embed] exists.
    ///
    /// @param name the name of the [Embed]
    /// @return the [Embed]
    /// @throws IllegalArgumentException if no [Embed] with the given name exists in the configured [data sources][EmbedConfig#sources(EmbedDataSource...)]
    public Embed embed(String name) {
        return introspection.get(JDACInternalProperties.EMBEDS).get(name);
    }

    /// Gets an [Embed] based on the given name and wraps it in an [Optional].
    ///
    /// Use this instead of [#embed(String)] if you cannot ensure that the [Embed] exists.
    ///
    /// @param name the name of the [Embed]
    /// @return an [Optional] holding the [Embed] or an empty [Optional] if an [Embed] with the given name doesn't exist
    public Optional<Embed> findEmbed(String name) {
        Embeds embeds = introspection.get(JDACInternalProperties.EMBEDS);

        if (!embeds.exists(name)) {
            return Optional.empty();
        }
        return Optional.of(embeds.get(name));
    }

    /// Gets the [JDACIntrospection] instance with scope [JDACScope#INITIALIZED].
    ///
    /// @return the [JDACIntrospection] instance
    public JDACIntrospection introspection() {
        return introspection;
    }

    /// Gets the value of a property.
    ///
    /// This is a shortcut for `JDACommands#introscpection#get`
    ///
    /// @param property the [JDACProperty] description
    /// @param <T>      the type of property
    /// @return T
    public <T> T property(JDACProperty<T> property) {
        return introspection.get(property);
    }
}
