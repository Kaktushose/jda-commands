package io.github.kaktushose.jdac.internal.register;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/// Records guild ids and whether the global commands are affected. Holds the changes of a session and the guilds whose
/// update was postponed. This class is thread safe.
final class CommandLog {

    private final Set<Long> guilds = new HashSet<>();
    private boolean global;

    /// Records a change for the given guilds or for the global commands if no guilds are given.
    ///
    /// @param guilds the ids of the changed guilds or an empty [Set] for the global commands
    synchronized void record(Set<Long> guilds) {
        if (guilds.isEmpty()) {
            global = true;
        } else {
            add(guilds);
        }
    }

    /// Records a change for the given guilds.
    ///
    /// @param guilds the ids of the changed guilds
    synchronized void add(Collection<Long> guilds) {
        this.guilds.addAll(guilds);
    }

    /// Returns the recorded guilds and clears them.
    ///
    /// @return the ids of the changed guilds
    synchronized Set<Long> takeGuilds() {
        Set<Long> taken = Set.copyOf(guilds);
        guilds.clear();
        return taken;
    }

    /// Returns whether the global commands changed and clears it.
    ///
    /// @return `true` if the global commands changed
    synchronized boolean takeGlobal() {
        boolean taken = global;
        global = false;
        return taken;
    }

    /// Removes the given guilds from the recorded changes.
    ///
    /// @param guilds the ids of the guilds to remove
    synchronized void remove(Collection<Long> guilds) {
        this.guilds.removeAll(guilds);
    }

    /// Returns the recorded changes and clears them.
    ///
    /// @return the recorded [CommandRegistryImpl.Changes]
    synchronized CommandRegistryImpl.Changes drain() {
        return new CommandRegistryImpl.Changes(takeGlobal(), takeGuilds());
    }
}
