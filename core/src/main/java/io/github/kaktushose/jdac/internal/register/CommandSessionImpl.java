package io.github.kaktushose.jdac.internal.register;

import io.github.kaktushose.jdac.definitions.interactions.CommandSession;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSpec;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandTarget;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/// The [CommandSession] writing to the [CommandRegistryImpl] with its own [CommandLog].
public final class CommandSessionImpl implements CommandSession {

    private final CommandRegistryImpl registry;
    private final CommandLog changes = new CommandLog();
    private boolean closed;

    CommandSessionImpl(CommandRegistryImpl registry) {
        this.registry = registry;
    }

    @Override
    public void register(Set<Long> guilds, CommandSpec... specs) {
        open();
        registry.register(changes, guilds, specs);
    }

    @Override
    public void register(Set<Long> guilds, CommandData data, CommandTarget target) {
        open();
        registry.register(changes, guilds, data, target);
    }

    @Override
    public void register(Set<Long> guilds, SlashCommandData data, Map<String, CommandTarget> targets) {
        open();
        registry.register(changes, guilds, data, targets);
    }

    @Override
    public boolean unregister(String root) {
        open();
        return registry.unregister(changes, null, root);
    }

    @Override
    public boolean unregister(long guild, String root) {
        open();
        return registry.unregister(changes, guild, root);
    }

    @Override
    public CompletableFuture<Void> flush() {
        open();
        return registry.flush(changes);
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
