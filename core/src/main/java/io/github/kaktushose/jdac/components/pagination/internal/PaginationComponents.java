package io.github.kaktushose.jdac.components.pagination.internal;

import io.github.kaktushose.jdac.annotations.interactions.Button;
import io.github.kaktushose.jdac.annotations.interactions.Interaction;
import io.github.kaktushose.jdac.components.pagination.Pagination;
import io.github.kaktushose.jdac.dispatching.events.interactions.ComponentEvent;
import org.jetbrains.annotations.ApiStatus;

import java.util.ArrayList;
import java.util.List;

@Interaction
@ApiStatus.Internal
public class PaginationComponents {

    private final List<Pagination> paginations;

    public PaginationComponents() {
        paginations = new ArrayList<>();
    }

    @Button("onBackward")
    public void onBackward(ComponentEvent event) {
        event.reply(pagination(event).backward());
    }

    @Button("onForward")
    public void onForward(ComponentEvent event) {
        event.reply(pagination(event).forward());
    }

    public int register(Pagination pagination) {
        paginations.add(pagination);
        return paginations.indexOf(pagination);
    }

    private Pagination pagination(ComponentEvent event) {
        return paginations.get(Integer.parseInt(event.payload()));
    }
}
