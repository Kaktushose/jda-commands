package io.github.kaktushose.jdac.annotations.interactions;

import io.github.kaktushose.jdac.annotations.UnstableApi;
import jakarta.inject.Scope;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/// Classes annotated with [RuntimeInteraction] define commands that get registered at runtime.
///
/// A class annotated with [RuntimeInteraction] defines its commands and components just like a class annotated with
/// [Interaction], but it isn't registered at startup. Instead, it gets registered with
/// [io.github.kaktushose.jdac.JDACommands#register(Class, String, String, java.util.Set)], which also sets the base
/// name of its slash commands.
///
/// ## Example:
/// ```
/// @RuntimeInteraction
/// public class TagCommand {
///
///     @Command
///     public void onCommand(CommandEvent event) {
///         event.reply("Hello World!");
///     }
/// }
/// ```
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Scope
@UnstableApi
public @interface RuntimeInteraction {
}
