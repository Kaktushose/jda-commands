package io.github.kaktushose.jdac.components.pagination.internal;

import io.github.kaktushose.jdac.components.pagination.Page;
import io.github.kaktushose.jdac.components.pagination.Pagination;
import io.github.kaktushose.jdac.components.pagination.PaginationLayout;
import io.github.kaktushose.jdac.components.pagination.layout.*;
import io.github.kaktushose.jdac.dispatching.Runtime;
import io.github.kaktushose.jdac.dispatching.reply.dynamic.menu.StringSelectComponent;
import io.github.kaktushose.jdac.exceptions.ReplyException;
import io.github.kaktushose.jdac.message.placeholder.Entry;
import io.github.kaktushose.jdac.message.resolver.ComponentResolver;
import io.github.kaktushose.jdac.message.resolver.Resolver;
import io.github.kaktushose.jdac.property.JDACIntrospection;
import io.github.kaktushose.jdac.property.JDACProperty;
import io.github.kaktushose.jdac.property.internal.JDACInternalProperties;
import net.dv8tion.jda.api.components.MessageTopLevelComponent;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.container.Container;
import net.dv8tion.jda.api.components.container.ContainerChildComponent;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.interactions.DiscordLocale;
import net.dv8tion.jda.internal.utils.Checks;
import org.jetbrains.annotations.ApiStatus;
import org.jspecify.annotations.Nullable;

import java.util.*;

import static io.github.kaktushose.jdac.components.pagination.layout.Control.Direction.BACKWARD;
import static io.github.kaktushose.jdac.components.pagination.layout.Control.Direction.FORWARD;

@ApiStatus.Internal
public final class PaginationImpl implements Pagination {

    private final SequencedCollection<PaginationLayout> paginationLayouts;
    private final List<Entry> entries;
    private final Resolver<String> resolver;
    private final String customId;
    private int currentPage;
    private @Nullable Integer maxPages;
    private ContainerConfig config;
    private Locale locale;

    public PaginationImpl(SequencedCollection<PaginationLayout> paginationLayouts) {
        if (!JDACIntrospection.accessible()) {
            throw new ReplyException("outside-event-handler");
        }
        this(
                paginationLayouts,
                JDACProperty.MESSAGE_RESOLVER.scopedGet(),
                JDACProperty.JDA_EVENT.scopedGet().getUserLocale().toLocale()
        );
    }

    public PaginationImpl(
            SequencedCollection<PaginationLayout> paginationLayouts,
            Resolver<String> resolver,
            Locale locale
    ) {
        this(
                paginationLayouts,
                1,
                null,
                new ContainerConfig(true, null, false),
                resolver,
                locale
        );
    }

    public PaginationImpl(
            SequencedCollection<PaginationLayout> paginationLayouts,
            int currentPage,
            @Nullable Integer maxPages,
            ContainerConfig config,
            Resolver<String> resolver,
            Locale locale
    ) {
        this.paginationLayouts = paginationLayouts;
        this.resolver = resolver;
        this.entries = new ArrayList<>();
        this.currentPage = currentPage;
        this.maxPages = maxPages;
        this.config = config;
        this.locale = locale;
        Runtime runtime = JDACInternalProperties.RUNTIME.scopedGet();
        PaginationComponents paginationComponents = runtime.interactionInstance(PaginationComponents.class);
        customId = String.valueOf(paginationComponents.register(this));
    }

    @Override
    public Pagination maxPages(int maxPages) {
        Checks.check(maxPages > 0, "The maximum number of pages must be at least 1");
        this.maxPages = maxPages;
        return this;
    }

    @Override
    public Pagination container(boolean container) {
        this.config = new ContainerConfig(container, null, false);
        return this;
    }

    @Override
    public Pagination color(@Nullable Integer color) {
        this.config = new ContainerConfig(true, color, config().spoiler());
        return this;
    }

    @Override
    public Pagination spoiler(boolean spoiler) {
        this.config = new ContainerConfig(true, config.color(), spoiler);
        return this;
    }

    @Override
    public Pagination forward(int amount) {
        int newPage = currentPage + amount;
        if (maxPages != null) {
            Checks.check(newPage <= maxPages, "Cannot scroll beyond the max page limit");
        }
        currentPage = newPage;
        return this;
    }

    @Override
    public Pagination backward(int amount) {
        int newPage = currentPage - amount;
        Checks.check(newPage > 0, "Cannot scroll back beyond page 1");
        currentPage = newPage;
        return this;
    }

    @Override
    public Pagination page(int page) {
        Checks.check(page > 0, "Cannot jump to negative page");
        if (maxPages != null) {
            Checks.check(page <= maxPages, "Cannot jump to page beyond max page limit");
        }
        currentPage = page;
        return this;
    }

    @Override
    public SequencedCollection<MessageTopLevelComponent> build() {
        return build(true);
    }

    public SequencedCollection<MessageTopLevelComponent> build(boolean localize) {
        List<ContainerChildComponent> result = new ArrayList<>();
        Page page = new Page(this);

        for (PaginationLayout paginationLayout : paginationLayouts) {
            entries.addAll(paginationLayout.entries());
            if (!paginationLayout.predicate().test(page)) {
                continue;
            }

            SequencedCollection<ContainerChildComponent> components = switch (paginationLayout) {
                case Content content -> content.components().apply(page);
                case ControlRow controlRow -> List.of(ActionRow.of(controlRow.controls().stream()
                        .filter(it -> it.predicate().test(page))
                        .map(this::configureControl)
                        .map(Control::component)
                        .toList()));
            };
            result.addAll(components);
        }

        if (localize) {
            var componentResolver = new ComponentResolver<>(resolver, ContainerChildComponent.class);
            result = result.stream().map(it -> componentResolver.resolve(it, locale, toMap())).toList();
        }

        if (config.active()) {
            return List.of(Container.of(result).withAccentColor(config.color()).withSpoiler(config.spoiler()));
        }
        return result.stream().map(MessageTopLevelComponent.class::cast).toList();
    }

    public SequencedCollection<PaginationLayout> paginationLayouts() {
        return paginationLayouts;
    }

    public int currentPage() {
        return currentPage;
    }

    public @Nullable Integer maxPages() {
        return maxPages;
    }

    public ContainerConfig config() {
        return config;
    }

    private Control<?> configureControl(Control<?> control) {
        return switch (control) {
            case PageButton button -> {
                int newPage = currentPage - button.amount();
                if (button.direction() == BACKWARD && newPage < 1) {
                    yield pageButton(button, true);
                }
                newPage = currentPage + button.amount();
                if (button.direction() == FORWARD && maxPages != null && newPage > maxPages) {
                    yield pageButton(button, true);
                }
                yield pageButton(button, false);
            }
            case PageSelect pageSelect -> {
                // StringSelectComponent is a JDA-Commands class and doesn't support #createCopy().
                // JDA also doesn't have a StringSelectMenu#withOptions method so this is the workaround
                StringSelectMenu component = pageSelect.component();
                if (component instanceof StringSelectComponent menu) {
                    menu.requiresRange(1, 1); // user should not be able to override this
                    menu.getOptions().clear();
                    menu.payload(customId);
                    yield pageSelect(menu.selectOptions(options(pageSelect)), pageSelect);
                }

                var copy = component.createCopy();
                copy.setRequiredRange(1, 1);
                copy.getOptions().clear();
                copy.addOptions(options(pageSelect));
                copy.setCustomId(customId);
                yield pageSelect(copy.build(), pageSelect);
            }
        };
    }

    private PageButtonImpl pageButton(PageButton button, boolean disable) {
        return new PageButtonImpl(
                button.component().withDisabled(disable).withCustomId(customId),
                button.direction(),
                button.amount(),
                button.predicate()
        );
    }

    private PageSelectImpl pageSelect(StringSelectMenu menu, PageSelect pageSelect) {
        return new PageSelectImpl(
                menu,
                pageSelect.predicate(),
                pageSelect.selectOptions(),
                pageSelect.format()
        );
    }

    private List<SelectOption> options(PageSelect pageSelect) {
        int options;
        if (maxPages == null) {
            // if max pages isn't set, set option count to user setting, else current page
            options = Objects.requireNonNullElse(pageSelect.selectOptions(), currentPage);
        } else if (pageSelect.selectOptions() != null) {
            // if max pages and user setting is present, set option count to user setting as long as it's smaller than max pages
            options = Math.min(pageSelect.selectOptions(), maxPages);
        } else {
            // else just set it to max pages
            options = maxPages;
        }
        List<SelectOption> result = new ArrayList<>();
        for (int i = 1; i <= Math.min(options, StringSelectMenu.OPTIONS_MAX_AMOUNT); i++) {
            result.add(SelectOption.of(
                    resolver.resolve(pageSelect.format(), locale, Entry.entry("page", i)),
                    String.valueOf(i)
            ));
        }
        return result;
    }

    @Override
    public Locale locale() {
        return locale;
    }

    @Override
    public Pagination locale(DiscordLocale locale) {
        return locale(locale.toLocale());
    }

    @Override
    public Pagination locale(Locale locale) {
        this.locale = locale;
        return this;
    }

    @Override
    public Pagination entries(Entry... entries) {
        return entries(Arrays.asList(entries));
    }

    @Override
    public Pagination entries(Collection<Entry> entries) {
        this.entries.addAll(entries);
        return this;
    }

    private Map<String, @Nullable Object> toMap() {
        return Entry.toMap(entries.toArray(Entry[]::new));
    }

    public record ContainerConfig(boolean active, @Nullable Integer color, boolean spoiler) { }
}
