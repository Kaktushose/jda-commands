package io.github.kaktushose.jdac.definitions.interactions.command;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import io.github.kaktushose.jdac.definitions.description.ClassDescription;
import io.github.kaktushose.jdac.definitions.description.MethodDescription;
import io.github.kaktushose.jdac.definitions.interactions.MethodBuildContext;
import io.github.kaktushose.jdac.dispatching.events.interactions.CommandEvent;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import io.github.kaktushose.jdac.internal.Helpers;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.interactions.InteractionContextType;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/// Representation of a context command.
///
/// @param classDescription  the [ClassDescription] of the declaring class of the [#methodDescription()]
/// @param methodDescription the [MethodDescription] of the method this definition is bound to
/// @param permissions       a [Collection] of permissions for this command
/// @param signature         the [ContextSignature] or `null` if the command is
///                          [dynamic][io.github.kaktushose.jdac.annotations.interactions.Command#dynamic()]
/// @param commandType       the [Command.Type] of this command
/// @param commandConfig     the [CommandConfig] to use
@UnstableApi
public record ContextCommandDefinition(
        ClassDescription classDescription,
        MethodDescription methodDescription,
        Collection<String> permissions,
        @Nullable ContextSignature signature,
        Command.Type commandType,
        CommandConfig commandConfig
) implements CommandDefinition {

    /// Builds a new [ContextCommandDefinition] from the given [MethodBuildContext].
    ///
    /// @return an [Optional] holding the [ContextCommandDefinition]
    public static ContextCommandDefinition build(MethodBuildContext context) {
        var method = context.method();
        var command = method.annotation(io.github.kaktushose.jdac.annotations.interactions.Command.class);
        Helpers.checkDynamic(context.clazz(), method, command);

        switch (command.type()) {
            case USER -> Helpers.checkSignatureUserContext(method);
            case MESSAGE -> Helpers.checkSignature(method, List.of(CommandEvent.class, Message.class));
            default -> throw new InvalidDeclarationException("invalid-context-command-type");
        }

        CommandConfig commandConfig = Helpers.commandConfig(context);
        // enforce guild context if user context command has member
        if (method.parameters().getLast().type().equals(Member.class) && isInvalidContext(commandConfig.context())) {
            throw new InvalidDeclarationException("member-context-guild");
        }

        return new ContextCommandDefinition(
                context.clazz(),
                method,
                Helpers.permissions(context),
                command.dynamic() ? null : new ContextSignature(command.value()),
                command.type(),
                commandConfig
        );
    }

    private static boolean isInvalidContext(InteractionContextType[] types) {
        if (types.length != 1) {
            return true;
        }
        return types[0] != InteractionContextType.GUILD;
    }

    /// Transforms this definition into [CommandData] using its [ContextSignature].
    ///
    /// @return the [CommandData]
    /// @throws IllegalStateException if the command is dynamic and thus has no [ContextSignature]
    /// @see #toJDAEntity(ContextSignature)
    @Override
    public CommandData toJDAEntity() {
        if (signature == null) {
            throw Helpers.missingSignature(this);
        }
        return toJDAEntity(signature);
    }

    /// Transforms this definition into [CommandData] with the name of the given [ContextSignature].
    ///
    /// This does not call [CommandData#setLocalizationFunction(LocalizationFunction)]!
    ///
    /// @param signature the [ContextSignature] to use
    /// @return the [CommandData]
    public CommandData toJDAEntity(ContextSignature signature) {
        try {
            var command = Commands.context(commandType, signature.name());
            command.setContexts(commandConfig.context());
            command.setIntegrationTypes(commandConfig.integration())
                    .setNSFW(commandConfig.isNSFW())
                    .setDefaultPermissions(DefaultMemberPermissions.enabledFor(commandConfig.enabledPermissions()));
            return command;
        } catch (IllegalArgumentException e) {
            throw Helpers.jdaException(e, this);
        }
    }

    @Override
    public String displayName() {
        return signature == null
                ? Helpers.methodName(classDescription, methodDescription)
                : signature.name();
    }
}
