package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.annotations.interactions.Command;
import io.github.kaktushose.jdac.definitions.description.ClassDescription;
import io.github.kaktushose.jdac.definitions.description.MethodDescription;
import io.github.kaktushose.jdac.definitions.description.ParameterDescription;
import io.github.kaktushose.jdac.definitions.interactions.AutoCompleteDefinition;
import io.github.kaktushose.jdac.definitions.interactions.AutoCompleteDefinition.AutoCompleteRule;
import io.github.kaktushose.jdac.definitions.interactions.MethodBuildContext;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.exceptions.internal.JDACException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.property.JDACProperty;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.interactions.commands.build.SubcommandData;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jspecify.annotations.Nullable;

import java.util.*;
import java.util.stream.Collectors;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Representation of a slash command.
///
/// @param classDescription  the [ClassDescription] of the declaring class of the [#methodDescription()]
/// @param methodDescription the [MethodDescription] of the method this definition is bound to
/// @param permissions       a [Collection] of permissions for this command
/// @param commandConfig     the [CommandConfig] to use
/// @param signature         the [SlashSignature] or `null` if the command is
///                          [dynamic][io.github.kaktushose.jdac.annotations.interactions.Command#dynamic()]
/// @param commandOptions    a [SequencedCollection] of [OptionDataDefinition]s
@UnstableApi
public record SlashCommandDefinition(
        ClassDescription classDescription,
        MethodDescription methodDescription,
        Collection<String> permissions,
        CommandConfig commandConfig,
        @Nullable SlashSignature signature,
        SequencedCollection<OptionDataDefinition> commandOptions
) implements CommandDefinition {

    /// Builds a new [SlashCommandDefinition] from the given [MethodBuildContext].
    ///
    /// @return an [Optional] holding the [SlashCommandDefinition]
    public static SlashCommandDefinition build(MethodBuildContext context) {
        var method = context.method();
        var command = method.annotation(Command.class);
        Helpers.checkDynamic(context.clazz(), method, command);
        SlashSignature signature = command.dynamic() ? null : signature(context, command);
        String name = signature == null ? "" : signature.name();
        String displayName = signature == null ? Helpers.methodName(context.clazz(), method) : signature.name();

        var autoCompletes = context.autoCompleteDefinitions().stream()
                .filter(definition -> definition.rules().stream()
                        .map(AutoCompleteRule::command)
                        .anyMatch(it -> name.startsWith(it) || it.equals(method.name()))
                ).toList();

        // build option data definitions
        List<OptionDataDefinition> commandOptions = method.parameters().stream()
                .filter(it -> !(CommandEvent.class.isAssignableFrom(it.type())))
                .map(parameter ->
                        OptionDataDefinition.build(parameter, context.clazz(), findAutoComplete(autoCompletes, parameter, displayName), context.messageResolver(), context.validators())
                )
                .toList();

        List<Class<?>> parameters = new ArrayList<>();
        parameters.add(CommandEvent.class);
        commandOptions.forEach(it -> parameters.add(it.declaredType()));
        Helpers.checkSignature(method, parameters);

        return new SlashCommandDefinition(
                context.clazz(),
                method,
                Helpers.permissions(context),
                Helpers.commandConfig(context),
                signature,
                commandOptions
        );
    }

    private static SlashSignature signature(MethodBuildContext context, Command command) {
        var interaction = context.interaction();
        String description = command.desc().equals("N/A")
                ? context.messageResolver().resolve("jdac$no-description", Locale.ENGLISH)
                : command.desc();

        String name = String.join(" ", interaction == null ? "" : interaction.value(), command.value())
                .replaceAll(" +", " ")
                .trim();
        Helpers.checkCommandName(name, Helpers.methodName(context.clazz(), context.method()));
        return new SlashSignature(name, description);
    }

    @Nullable private static AutoCompleteDefinition findAutoComplete(List<AutoCompleteDefinition> autoCompletes, ParameterDescription parameter, String command) {
        var possibleAutoCompletes = autoCompletes.stream()
                .filter(definition -> definition.rules().stream()
                        .flatMap(rule -> rule.options().stream())
                        .anyMatch(it -> it.equals(parameter.name()))
                ).toList();
        if (possibleAutoCompletes.size() > 1) {
            log.error(JDACException.errorMessage("multiple-autocomplete",
                    entry("name", parameter.name()),
                    entry("command", command),
                    entry("possibleAutoCompletes", possibleAutoCompletes.stream().map(AutoCompleteDefinition::displayName).collect(Collectors.joining("\n     -> "))
                    )));
            return null;
        }
        if (possibleAutoCompletes.isEmpty()) {
            return autoCompletes.stream()
                    .filter(definition -> definition.rules().stream()
                            .anyMatch(rule -> rule.options().isEmpty())
                    ).findFirst().orElse(null);
        }
        return possibleAutoCompletes.getFirst();
    }

    /// Transforms this definition into [SlashCommandData] using its [SlashSignature].
    ///
    /// @return the [SlashCommandData]
    /// @throws IllegalStateException if the command is dynamic and thus has no [SlashSignature]
    /// @see #toJDAEntity(SlashSignature)
    @Override
    public SlashCommandData toJDAEntity() {
        if (signature == null) {
            throw Helpers.missingSignature(this);
        }
        return toJDAEntity(signature);
    }

    /// Transforms this definition into [SlashCommandData] with the name and description of the given [SlashSignature].
    ///
    /// This does not set [CommandData#setLocalizationFunction(LocalizationFunction)]! However, if no description is
    /// provided, will set all available locales with the default message (`jdac$no-description`) from the `jdac` bundle.
    ///
    /// @param signature the [SlashSignature] to use
    /// @return the [SlashCommandData]
    public SlashCommandData toJDAEntity(SlashSignature signature) {
        String description = signature.description();
        try {
            SlashCommandData command = Commands.slash(
                    signature.name(),
                    description
            );

            command.setIntegrationTypes(commandConfig.integration())
                    .setContexts(commandConfig.context())
                    .setNSFW(commandConfig.isNSFW())
                    .setDefaultPermissions(DefaultMemberPermissions.enabledFor(commandConfig.enabledPermissions()))
                    .addOptions(commandOptions.stream()
                            .filter(it -> !CommandEvent.class.isAssignableFrom(it.declaredType()))
                            .map(OptionDataDefinition::toJDAEntity)
                            .toList()
                    );

            if (description.isBlank()) {
                Map<DiscordLocale, String> localizations = new HashMap<>();
                for (DiscordLocale locale : DiscordLocale.values()) {
                    if (locale == DiscordLocale.UNKNOWN) {
                        continue;
                    }
                    String result = JDACProperty.MESSAGE_RESOLVER.scopedGet().resolve("jdac$no-description", locale);
                    localizations.put(locale, result);
                }
                command.setDescriptionLocalizations(localizations);
            }

            return command;
        } catch (IllegalArgumentException e) {
            throw Helpers.jdaException(e, this);
        }
    }

    /// Transforms this definition into [SubcommandData].
    ///
    /// @param name        the name of the sub command
    /// @param description the description of the sub command
    /// @return the [SubcommandData]
    public SubcommandData toSubcommandData(String name, String description) {
        try {
            return new SubcommandData(name, description)
                    .addOptions(commandOptions.stream()
                            .filter(it -> !CommandEvent.class.isAssignableFrom(it.declaredType()))
                            .map(OptionDataDefinition::toJDAEntity)
                            .toList()
                    );
        } catch (IllegalArgumentException e) {
            throw Helpers.jdaException(e, this);
        }
    }

    @Override
    public String displayName() {
        return signature == null
                ? Helpers.methodName(classDescription, methodDescription)
                : "/%s".formatted(signature.name());
    }

    @Override
    public net.dv8tion.jda.api.interactions.commands.Command.Type commandType() {
        return net.dv8tion.jda.api.interactions.commands.Command.Type.SLASH;
    }
}
