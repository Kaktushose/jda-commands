package io.github.kaktushose.jdac.dispatching.reply;

import io.github.kaktushose.jdac.annotations.interactions.Button;
import io.github.kaktushose.jdac.annotations.interactions.EntityMenu;
import io.github.kaktushose.jdac.annotations.interactions.StringMenu;
import io.github.kaktushose.jdac.definitions.interactions.CustomId;
import io.github.kaktushose.jdac.definitions.interactions.component.ComponentDefinition;
import io.github.kaktushose.jdac.dispatching.events.interactions.ComponentEvent;
import io.github.kaktushose.jdac.dispatching.reply.dynamic.ButtonComponent;
import io.github.kaktushose.jdac.dispatching.reply.dynamic.internal.UnspecificComponent;
import io.github.kaktushose.jdac.dispatching.reply.dynamic.menu.EntitySelectMenuComponent;
import io.github.kaktushose.jdac.dispatching.reply.dynamic.menu.SelectMenuComponent;
import io.github.kaktushose.jdac.dispatching.reply.dynamic.menu.StringSelectComponent;
import io.github.kaktushose.jdac.message.placeholder.Entry;
import io.github.kaktushose.jdac.message.resolver.MessageResolver;
import net.dv8tion.jda.api.components.ActionComponent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.actionrow.ActionRowChildComponentUnion;
import net.dv8tion.jda.api.components.section.SectionAccessoryComponentUnion;
import net.dv8tion.jda.api.components.thumbnail.Thumbnail;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.Optional;
import java.util.function.Function;

/// Represents a component, namely [Button], [StringMenu] or [EntityMenu], that should be added to a reply.
///
/// Also holds the following two settings:
/// ### enabled:
///
/// to enable or disable the component
/// ### independent:
///
/// whether the component should be executed in the same [`Runtime`]({@docRoot}/index.html#runtime-concept-heading) as the command it is bound to or not. If `true`,
/// every component interaction will create a new [`Runtime`]({@docRoot}/index.html#runtime-concept-heading). Furthermore, the component cannot expire and will always
/// get executed, even after a bot restart.
///
/// ## Example:
/// ```java
/// @SlashCommand("example command")
/// public void onCommand(CommandEvent event) {
///     event.with().components(Components.of(true, false, "onButton")).reply();
/// }
/// ```
///
/// ## Component type specific implementations
/// If using one of:
/// - [Component#button(Class, String, Entry...)]
/// - [Component#entitySelect(Class, String, Entry...)]
/// - [Component#stringSelect(Class, String, Entry...)]
///
/// a specific implementation is returned which allows for further modification.
///
/// ### Example without localization
/// This example overrides the buttons label with "Modified Label"
/// ```java
/// @Command("example command")
/// public void onCommand(CommandEvent event) {
///     event.with().components(Components.button("onButton")
///                     .label("Modified Label"))
///                 .reply();
/// }
/// ```
///
/// ### Example with localization
/// ```java
/// @Bundle("example")
/// @Command("example command")
/// public void onCommand(CommandEvent event, User user) {
///     event.with().components(Components.button("onButton")
///                     .label("label", I18n.entry("name", user.getName())))
///                 .reply();
/// }
/// ```
///
/// @param <S> the concrete subtype of [Component]
/// @param <T> the type of [ActionComponent] the [ComponentDefinition] represents
/// @param <B> the type of builder the [ActionComponent] uses
/// @param <D> the type of [ComponentDefinition] this [Component] represents
/// @see ButtonComponent
/// @see StringSelectComponent
/// @see EntitySelectMenuComponent
public abstract sealed class Component<S extends Component<S, T, B, D>, T extends ActionComponent, B, D extends ComponentDefinition<T>>
        implements ActionComponent, ActionRowChildComponentUnion, SectionAccessoryComponentUnion
        permits ButtonComponent, UnspecificComponent, SelectMenuComponent {

    private final Entry[] placeholder;
    private final String method;
    private @Nullable Class<?> origin;
    protected @Nullable Integer uniqueId;
    private boolean enabled = true;
    private boolean independent = false;
    private Function<B, B> callback = Function.identity();
    private String payload = "";

    protected Component(String method, @Nullable Class<?> origin, Entry[] placeholder) {
        this.method = method;
        this.origin = origin;
        this.placeholder = placeholder;
    }

    /// Adds an enabled, runtime-bound [Component] to the reply.
    ///
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> enabled(String component, Entry... placeholder) {
        return of(true, false, component, placeholder);
    }

    /// Adds disabled, runtime-bound [Component]s to the reply.
    ///
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> disabled(String component, Entry... placeholder) {
        return of(false, false, component, placeholder);
    }

    /// Adds an enabled, runtime-independent [Component] to the reply.
    ///
    /// Every component interaction will create a new [`Runtime`]({@docRoot}/index.html#runtime-concept-heading).
    /// Furthermore, the component cannot expire and will always get executed, even after a bot restart.
    ///
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> independent(String component, Entry... placeholder) {
        return of(true, true, component, placeholder);
    }

    /// Adds an enabled [Component] to the reply that is defined in a different class. This [Component] will always be
    /// runtime-independent.
    ///
    /// @param origin      the [Class] the `component` is defined in
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> enabled(Class<?> origin, String component, Entry... placeholder) {
        return of(true, origin, component, placeholder);
    }

    /// Adds a disabled [Component] to the reply that is defined in a different class. This [Component] will always be
    /// runtime-independent.
    ///
    /// @param origin      the [Class] the `component` is defined in
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> disabled(Class<?> origin, String component, Entry... placeholder) {
        return of(false, origin, component, placeholder);
    }

    /// Adds a [Component] with the passed configuration to the reply.
    ///
    /// @param enabled     whether the [Component] should be enabled or disabled
    /// @param independent whether the [Component] should be runtime-bound or independent
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> of(boolean enabled, boolean independent, String component, Entry... placeholder) {
        return new UnspecificComponent(enabled, independent, component, null, placeholder);
    }

    /// Adds a [Component] with the passed configuration to the reply.
    ///
    /// @param enabled     whether the [Component] should be enabled or disabled
    /// @param origin      the [Class] the `component` is defined in
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> of(boolean enabled, Class<?> origin, String component, Entry... placeholder) {
        return new UnspecificComponent(enabled, true, component, origin, placeholder);
    }

    /// Adds a [Component] with the passed configuration to the reply.
    ///
    /// @param enabled     whether the [Component] should be enabled or disabled
    /// @param independent whether the [Component] should be runtime-bound or independent
    /// @param origin      the [Class] the `component` is defined in
    /// @param component   the name of the method that represents the component
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static Component<?, ?, ?, ?> of(boolean enabled, boolean independent, Class<?> origin, String component, Entry... placeholder) {
        return new UnspecificComponent(enabled, independent, component, origin, placeholder);
    }

    /// Adds a [ButtonComponent] to the reply.
    ///
    /// @param component   the name of the method that represents the button
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static ButtonComponent button(String component, Entry... placeholder) {
        return button(null, component, placeholder);
    }

    /// Adds a [ButtonComponent] to the reply.
    ///
    /// @param origin      the [Class] the `component` is defined in
    /// @param component   the name of the method that represents the button
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static ButtonComponent button(@Nullable Class<?> origin, String component, Entry... placeholder) {
        return new ButtonComponent(component, origin, placeholder);
    }

    /// Adds an [EntitySelectMenuComponent] to the reply.
    ///
    /// @param component   the name of the method that represents the entity select menu
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static EntitySelectMenuComponent entitySelect(String component, Entry... placeholder) {
        return entitySelect(null, component, placeholder);
    }

    /// Adds an [EntitySelectMenuComponent] to the reply.
    ///
    /// @param origin      the [Class] the `menu` is defined in
    /// @param component   the name of the method that represents the entity select menu
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static EntitySelectMenuComponent entitySelect(
            @Nullable Class<?> origin, String component, Entry... placeholder) {
        return new EntitySelectMenuComponent(component, origin, placeholder);
    }

    /// Adds a [StringSelectComponent] to the reply.
    ///
    /// @param component   the name of the method that represents the string select menu
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static StringSelectComponent stringSelect(String component, Entry... placeholder) {
        return stringSelect(null, component, placeholder);
    }

    /// Adds a [StringSelectComponent] to the reply.
    ///
    /// @param origin      the [Class] the `component` is defined in
    /// @param component   the name of the method that represents the string select menu
    /// @param placeholder the placeholders to use to perform [message resolution][MessageResolver]
    public static StringSelectComponent stringSelect(
            @Nullable Class<?> origin, String component, Entry... placeholder) {
        return new StringSelectComponent(component, origin, placeholder);
    }

    /// Creates an [ActionRow] from the passed components.
    ///
    /// As with other methods of the class, the components are referenced by passing the name of the method(s) that
    /// represent the action component(s). The components will always be enabled and runtime-bound.
    ///
    /// This is equivalent to:
    /// ```
    /// ActionRow.of(Component.button("myButton"), Component.button("anotherButton"));
    /// ```
    ///
    /// @param components the name of the methods that represent the action components
    /// @return an [ActionRow] containing the provided components
    public static ActionRow row(String... components) {
        return ActionRow.of(Arrays.stream(components).map(Component::enabled).toList());
    }

    /// @param enabled whether the component should be enabled
    /// @see ActionComponent#withDisabled(boolean)
    public S enabled(boolean enabled) {
        this.enabled = enabled;
        return self();
    }

    /// @param independent whether the [Component] should be runtime-bound or independent
    public S independent(boolean independent) {
        this.independent = independent;
        return self();
    }

    /// @param callback a [Function] that allows to modify the resulting jda object.
    ///                                                 The passed function will be called after all modifications except localization are made by jda-commands,
    ///                                                 shortly before the component is localized and then registered in the message
    public S modify(Function<B, B> callback) {
        this.callback = callback;
        return self();
    }

    /// Allows to set a payload, that will be stored in the components' [CustomId].
    /// Currently, with custom id version 2.0, this supports up to 64 characters.
    ///
    /// The payload can be retrieved using [ComponentEvent#payload()].
    ///
    /// @param payload the string to set as the payload
    public S payload(String payload) {
        this.payload = payload;
        return self();
    }

    @Override
    public int getUniqueId() {
        return uniqueId == null ? -1 : uniqueId;
    }

    @Override
    public S withUniqueId(int uniqueId) {
        this.uniqueId = uniqueId;
        return self();
    }

    @Override
    public net.dv8tion.jda.api.components.buttons.Button asButton() {
        throw new UnsupportedOperationException();
    }

    @Override
    public net.dv8tion.jda.api.components.selections.StringSelectMenu asStringSelectMenu() {
        throw new UnsupportedOperationException();
    }

    @Override
    public net.dv8tion.jda.api.components.selections.EntitySelectMenu asEntitySelectMenu() {
        throw new UnsupportedOperationException();
    }

    @Override
    public Thumbnail asThumbnail() {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean isDisabled() {
        return !enabled;
    }

    @Override
    public S withDisabled(boolean disabled) {
        this.enabled = !disabled;
        return self();
    }

    /// Returns the [custom id payload][CustomId#payload()] set by [#payload(String)].
    ///
    /// Delegates to [#payload()].
    ///
    /// @return the payload
    @Override
    public String getCustomId() {
        return this.payload;
    }

    /// Returns the [custom id payload][CustomId#payload()] set by [#payload(String)].
    ///
    /// @return the payload
    public String payload() {
        return this.payload;
    }


    public S origin(Class<?> origin) {
        this.origin = origin;
        return self();
    }

    public Optional<Class<?>> origin() {
        return Optional.ofNullable(origin);
    }

    protected boolean enabled() {
        return enabled;
    }

    protected boolean independent() {
        return independent;
    }

    protected String name() {
        return method;
    }

    protected Function<B, B> callback() {
        return callback;
    }

    protected Entry[] placeholder() {
        return placeholder;
    }

    @SuppressWarnings("unchecked")
    protected S self() {
        return (S) this;
    }

    protected abstract Class<D> definitionClass();

    protected abstract D build(D definition);
}
