package io.github.kaktushose.jdac.guice.internal.guice.modules;

import io.github.kaktushose.jdac.JDACommands;
import io.github.kaktushose.jdac.definitions.interactions.CommandRegistry;
import io.github.kaktushose.jdac.property.Definitions;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.JDACProperty;
import com.google.inject.Provides;

public class InitializedScopeModule extends ConfigurationScopeModule {
    public InitializedScopeModule(JDACIntrospection introspection) {
        super(introspection);
    }

    @Provides
    public JDACommands jdaCommands() {
        return introspection.get(JDACProperty.JDA_COMMANDS);
    }

    @Provides
    public Definitions definition() {
        return introspection.get(JDACProperty.DEFINITIONS);
    }

    @Provides
    public CommandRegistry commandRegistry() {
        return introspection.get(JDACProperty.COMMAND_REGISTRY);
    }
}
