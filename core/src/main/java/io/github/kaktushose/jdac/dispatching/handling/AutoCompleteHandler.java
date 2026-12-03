package io.github.kaktushose.jdac.dispatching.handling;

import io.github.kaktushose.jdac.definitions.interactions.AutoCompleteDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandEntry;
import io.github.kaktushose.jdac.definitions.interactions.command.OptionDataDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.SlashCommandDefinition;
import io.github.kaktushose.jdac.dispatching.Runtime;
import io.github.kaktushose.jdac.dispatching.events.interactions.AutoCompleteEvent;
import io.github.kaktushose.jdac.internal.Helpers;
import io.github.kaktushose.jdac.property.internal.JDACIntrospectionImpl;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.CommandAutoCompleteInteraction;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.List;

@ApiStatus.Internal
public final class AutoCompleteHandler extends EventHandler<CommandAutoCompleteInteractionEvent> {

    public AutoCompleteHandler(JDACIntrospectionImpl introspection) {
        super(introspection);
    }

    @Nullable @Override
    protected PreparationResult prepare(CommandAutoCompleteInteractionEvent event, Runtime runtime) {
        CommandAutoCompleteInteraction interaction = event.getInteraction();
        String name = interaction.getFullCommandName();
        Long guild = event.getGuild() == null ? null : event.getGuild().getIdLong();

        String option = event.getFocusedOption().getName();

        CommandEntry entry = commandRegistry.find(guild, Command.Type.SLASH, name).orElse(null);
        if (entry == null) {
            log.debug("Received unknown command \"/{}\"", name);
            return null;
        }
        SlashCommandDefinition command = (SlashCommandDefinition) entry.definition();
        AutoCompleteDefinition autoComplete = command.commandOptions().stream()
                .filter(it -> it.name().equals(option))
                .findFirst()
                .map(OptionDataDefinition::autoComplete)
                .orElseGet(() -> Helpers.findAutoComplete(
                        interactionRegistry.find(AutoCompleteDefinition.class, _ -> true),
                        name,
                        command.methodDescription().name(),
                        option,
                        entry.displayName()
                ));
        if (autoComplete == null) {
            log.debug("No auto complete handler found for command \"/{}\"", name);
            return null;
        }
        return new PreparationResult(autoComplete, List.of(new AutoCompleteEvent()));
    }
}
