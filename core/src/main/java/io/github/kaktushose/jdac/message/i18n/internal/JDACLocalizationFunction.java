package io.github.kaktushose.jdac.message.i18n.internal;

import io.github.kaktushose.jdac.definitions.interactions.command.CommandDefinition;
import io.github.kaktushose.jdac.definitions.interactions.command.CommandSignature;
import io.github.kaktushose.jdac.internal.register.RuntimeCommands;
import io.github.kaktushose.jdac.message.i18n.I18n;
import io.github.kaktushose.jdac.message.resolver.MessageResolver;
import io.github.kaktushose.jdac.property.Definitions;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.events.FrameworkStartEvent;
import dev.goldmensch.propane.event.Listener;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import net.dv8tion.jda.api.interactions.commands.localization.LocalizationFunction;
import org.jetbrains.annotations.ApiStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static io.github.kaktushose.jdac.property.JDACProperty.DEFINITIONS;
import static io.github.kaktushose.jdac.property.JDACProperty.MESSAGE_RESOLVER;
import static io.github.kaktushose.jdac.property.internal.JDACInternalProperties.BUNDLE_FINDER;
import static io.github.kaktushose.jdac.property.internal.JDACInternalProperties.RUNTIME_COMMANDS;

@ApiStatus.Internal
public final class JDACLocalizationFunction implements LocalizationFunction {

    public static final ScopedValue<Boolean> JDA_LOCALIZATION = ScopedValue.newInstance();
    private static final Logger log = LoggerFactory.getLogger(JDACLocalizationFunction.class);
    private static final Pattern OPTIONS_SEPARATOR = Pattern.compile("[.]options.*([.]name|[.]description)$");
    public static Function<JDACIntrospection, LocalizationFunction> PROVIDER_FUNC = ctx -> {
        JDACLocalizationFunction func = new JDACLocalizationFunction(
                ctx.get(BUNDLE_FINDER),
                ctx.get(DEFINITIONS),
                ctx.get(RUNTIME_COMMANDS),
                ctx.get(MESSAGE_RESOLVER)
        );

        ctx.subscribe(Listener.create(FrameworkStartEvent.class, (_, _) -> func.logNotFound()));
        return func;
    };
    private final Map<String, Collection<DiscordLocale>> missingLocalizations = new HashMap<>();
    private final BundleFinder bundleFinder;
    private final Definitions definitions;
    private final RuntimeCommands runtimeCommands;
    private final MessageResolver resolver;

    private JDACLocalizationFunction(BundleFinder bundleFinder, Definitions definitions, RuntimeCommands runtimeCommands, MessageResolver resolver) {
        this.bundleFinder = bundleFinder;
        this.definitions = definitions;
        this.runtimeCommands = runtimeCommands;
        this.resolver = resolver;
    }

    private void logNotFound() {
        if (missingLocalizations.isEmpty()) {
            log.info("There are missing messages for JDA localization keys. For more information see debug logs.");
            return;
        }

        StringBuilder msg = new StringBuilder("Missing messages for JDA localization keys:");
        for (String key : missingLocalizations.keySet()) {
            Collection<DiscordLocale> missingLocales = missingLocalizations.getOrDefault(key, Set.of());
            List<DiscordLocale> foundLocales = Arrays.stream(DiscordLocale.values())
                    .filter(locale -> !missingLocales.contains(locale))
                    .toList();

            msg.append("""
                    \n%s:
                        found       -> %s
                        not found   -> %s"""
                    .formatted(key, formatLocaleList(foundLocales), formatLocaleList(missingLocales)));

        }

        log.debug(msg.toString());
    }

    private String formatLocaleList(Collection<DiscordLocale> locales) {
        return locales
                .stream()
                .filter(locale -> locale != DiscordLocale.UNKNOWN)
                .map(DiscordLocale::toLocale)
                .map(Locale::toString)
                .collect(Collectors.joining(", "));
    }

    @Override
    public Map<DiscordLocale, String> apply(String localizationKey) {
        String bundle = findBundle(localizationKey);

        HashMap<DiscordLocale, String> localizations = new HashMap<>();
        for (DiscordLocale locale : DiscordLocale.values()) {
            if (locale == DiscordLocale.UNKNOWN) {
                continue;
            }

            tryLocalize(bundle + "$" + localizationKey, locale) // with found bundle (or default)
                    .or(() -> tryLocalize(localizationKey, locale))
                    .ifPresentOrElse(s -> localizations.put(locale, s), () ->
                            missingLocalizations.computeIfAbsent(localizationKey, _ -> new HashSet<>()).add(locale)
                    );
        }

        return localizations;
    }

    private Optional<String> tryLocalize(String key, DiscordLocale locale) {
        String result = ScopedValue.where(JDA_LOCALIZATION, true).call(() -> resolver.resolve(key, locale));
        return result.equals(key)
                ? Optional.empty()
                : Optional.of(result);
    }

    private String findBundle(String key) {
        return extractCommand(key)
                .flatMap(this::findCommand)
                .map(CommandDefinition::classDescription)
                .map(bundleFinder::checkClass)
                .filter(bundle -> !bundle.isEmpty())
                .orElse(I18n.DEFAULT_BUNDLE);
    }

    private Optional<CommandDefinition> findCommand(String name) {
        SequencedCollection<CommandDefinition> found = definitions.find(CommandDefinition.class, def -> normalized(def).equals(name));
        if (found.isEmpty()) {
            found = runtimeCommand(name);
        }

        if (found.isEmpty()) {
            log.debug("Found no command for name {}, falling back to default bundle.", name);
            return Optional.empty();
        }

        if (found.size() > 1) {
            String foundNames = found.stream()
                    .map(CommandDefinition::displayName)
                    .collect(Collectors.joining(", "));

            log.warn("Found multiple commands for name {}, falling back to default bundle. Found commands: {}", name, foundNames);
            return Optional.empty();
        }

        return Optional.of(found.getFirst());
    }

    private SequencedCollection<CommandDefinition> runtimeCommand(String name) {
        List<CommandDefinition> found = runtimeCommands.all().stream()
                .filter(def -> normalized(def).equals(name))
                .toList();
        boolean sameClass = found.stream().map(def -> def.classDescription().clazz()).distinct().count() == 1;
        return sameClass ? List.of(found.getFirst()) : found;
    }

    private static String normalized(CommandDefinition definition) {
        CommandSignature signature = definition.signature();
        return signature == null ? "" : signature.name().replace(" ", ".");
    }

    private Optional<String> extractCommand(String key) {
        Matcher matcher = OPTIONS_SEPARATOR.matcher(key);
        if (matcher.find()) {
            String stripped = matcher.replaceFirst("");
            return Optional.of(stripped);
        }

        if (key.endsWith(".name")) {
            return Optional.of(key.replaceFirst("[.]name$", ""));
        }

        if (key.endsWith(".description")) {
            return Optional.of(key.replaceFirst("[.]description$", ""));
        }

        log.warn("Couldn't extract command name out of jda localization key {}. Fallback to default bundle.", key);
        return Optional.empty();
    }
}
