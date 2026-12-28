package io.github.kaktushose.jdac.exceptions.internal;

import static io.github.kaktushose.jdac.message.placeholder.Entry.entry;

/// Ends the execution of a command after the value of an option couldn't be adapted and the user was informed.
/// The [io.github.kaktushose.jdac.dispatching.handling.EventHandler] doesn't send an error message for it.
public final class AdaptingFailedException extends JDACException {

    /// Constructs a new AdaptingFailedException.
    ///
    /// @param option the name of the option
    public AdaptingFailedException(String option) {
        super("adapting-failed", entry("option", option));
    }
}
