package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.definitions.interactions.CommandSession;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import io.github.kaktushose.jdac.exceptions.ConfigurationException;
import io.github.kaktushose.jdac.exceptions.InvalidDeclarationException;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

import java.util.Map;
import java.util.Set;

/// The [CommandSession] writing to the [CommandRegistryImpl] with its own [CommandLog].
public final class CommandSessionImpl implements CommandSession {

    private final CommandRegistryImpl registry;
    private final CommandLog changes = new CommandLog();
    private volatile boolean closed;

    CommandSessionImpl(CommandRegistryImpl registry) {
        this.registry = registry;
    }

    /// {@inheritDoc}
    ///
    /// @throws IllegalArgumentException {@inheritDoc}
    /// @throws InvalidDeclarationException {@inheritDoc}
    /// @throws ConfigurationException {@inheritDoc}
    /// @throws IllegalStateException if this session is closed
    @Override
    public void register(Set<Long> guilds, CommandSpec... specs) {
        open();
        registry.register(changes, guilds, specs);
    }

    /// {@inheritDoc}
    ///
    /// @throws InvalidDeclarationException {@inheritDoc}
    /// @throws ConfigurationException {@inheritDoc}
    /// @throws IllegalStateException if this session is closed
    @Override
    public void register(Set<Long> guilds, CommandData data, CommandTarget target) {
        open();
        registry.register(changes, guilds, data, target);
    }

    /// {@inheritDoc}
    ///
    /// @throws InvalidDeclarationException {@inheritDoc}
    /// @throws ConfigurationException {@inheritDoc}
    /// @throws IllegalStateException if this session is closed
    @Override
    public void register(Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets) {
        open();
        registry.register(changes, guilds, data, targets);
    }

    /// {@inheritDoc}
    ///
    /// @throws IllegalStateException if this session is closed
    @Override
    public boolean unregister(String root) {
        open();
        return registry.unregister(changes, null, root);
    }

    /// {@inheritDoc}
    ///
    /// @throws IllegalStateException if this session is closed
    @Override
    public boolean unregister(long guild, String root) {
        open();
        return registry.unregister(changes, guild, root);
    }

    @Override
    public void flush() {
        open();
        registry.flush(changes);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        registry.flush(changes);
    }

    private void open() {
        if (closed) {
            throw new IllegalStateException("The session is closed");
        }
    }
}
