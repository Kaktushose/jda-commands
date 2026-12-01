package io.github.kaktushose.jdac.dispatching.handling.command;

import io.github.kaktushose.jdac.definitions.interactions.InteractionDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.OptionDataDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.dispatching.Runtime;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.dispatching.handling.EventHandler;
import io.github.kaktushose.jdac.exceptions.InternalException;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
import io.github.kaktushose.proteus.conversion.ConversionResult;
import io.github.kaktushose.proteus.type.Type;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

@ApiStatus.Internal
public final class SlashCommandHandler extends EventHandler<SlashCommandInteractionEvent> {

    private static final Map<Class<?>, Object> DEFAULT_MAPPINGS = Map.of(
            byte.class, ((byte) 0),
            short.class, ((short) 0),
            int.class, 0,
            long.class, 0L,
            double.class, 0.0d,
            float.class, 0.0f,
            boolean.class, false,
            char.class, '\u0000',
            Optional.class, Optional.empty()
    );

    public SlashCommandHandler(JDACIntrospectionImpl introspection) {
        super(introspection);
    }

    @Override
    @Nullable protected PreparationResult prepare(SlashCommandInteractionEvent event, Runtime runtime) {
        String name = event.getFullCommandName();
        Long guild = event.getGuild() == null ? null : event.getGuild().getIdLong();
        SlashCommandDefinition command = commandRegistry.find(guild, Command.Type.SLASH, name)
                .map(entry -> (SlashCommandDefinition) entry.definition())
                .orElse(null);
        if (command == null) {
            log.warn("Received unknown slash command \"{}\", it was probably unregistered without updating the commands", name);
            event.deferReply(true).queue();
            Helpers.sendTimedOutMessage(event, event.getHook(), errorMessageFactory, runtimeIntrospection.get(JDACProperty.GLOBAL_REPLY_CONFIG));
            return null;
        }

        // Scope values needed for user locale in proteus mapper, see type adapter
        return parseArguments(command, event).map(args -> new PreparationResult(command, args)).orElse(null);

    }

    private Optional<List<@Nullable Object>> parseArguments(SlashCommandDefinition command, SlashCommandInteractionEvent event) {
        List<@Nullable OptionMapping> optionMappings = command
                .commandOptions()
                .stream()
                .map(it -> event.getOption(it.name()))
                .toList();
        InteractionDefinition.ReplyConfig replyConfig = Helpers.replyConfig(command, runtimeIntrospection.get(JDACProperty.GLOBAL_REPLY_CONFIG));
        List<@Nullable Object> parsedArguments = new ArrayList<>();

        log.debug("Type adapting arguments...");
        var optionDataDefinitions = List.copyOf(command.commandOptions());
        parsedArguments.addFirst(new CommandEvent());

        if (optionMappings.size() != optionDataDefinitions.size()) {
            throw new InternalException("command-input-mismatch");
        }

        for (int i = 0; i < optionDataDefinitions.size(); i++) {
            OptionDataDefinition optionData = optionDataDefinitions.get(i);
            OptionMapping optionMapping = optionMappings.get(i);
            if (optionMapping == null) {
                parsedArguments.add(DEFAULT_MAPPINGS.getOrDefault(optionData.declaredType(), null));
                continue;
            }
            log.debug("Trying to adapt input '{}' to type '{}'", optionMapping, optionData.resolvedType());
            ConversionResult<?> result = OptionConverter.convert(optionMapping, optionData.resolvedType());

            switch (result) {
                case ConversionResult.Success<?>(Object success, boolean _) -> {
                    if (optionData.declaredType().equals(Optional.class)) {
                        parsedArguments.add(Optional.of(success));
                    } else {
                        parsedArguments.add(success);
                    }
                }
                case ConversionResult.Failure<?> failure -> {
                    switch (failure.errorType()) {
                        case MAPPING_FAILED -> {
                            log.debug("Type adapting failed!");
                            event.replyComponents(errorMessageFactory.getTypeAdaptingFailedMessage(Helpers.errorContext(event, command), failure))
                                    .useComponentsV2()
                                    .setEphemeral(replyConfig.ephemeral())
                                    .setSuppressedNotifications(replyConfig.silent())
                                    .setAllowedMentions(replyConfig.allowedMentions())
                                    .complete();
                            return Optional.empty();
                        }
                        case NO_PATH_FOUND, NO_LOSSLESS_CONVERSION -> throw new InternalException(
                                "proteus-error", entry("message", failure.detailedMessage())
                        );
                    }
                }
            }
        }
        return Optional.of(parsedArguments);
    }
}
