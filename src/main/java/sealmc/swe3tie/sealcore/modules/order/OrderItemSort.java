package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;

/**
 * Sorting modes for the Pick Item GUI.
 */
public enum OrderItemSort {
    DEFAULT("default", "Mặc định"),
    NAME_ASC("name-asc", "A → Z"),
    NAME_DESC("name-desc", "Z → A");

    private final String id;
    private final String defaultLabel;

    OrderItemSort(@NotNull String id, @NotNull String defaultLabel) {
        this.id = id;
        this.defaultLabel = defaultLabel;
    }

    @NotNull
    public String id() {
        return this.id;
    }

    @NotNull
    public String defaultLabel() {
        return this.defaultLabel;
    }

    @NotNull
    public OrderItemSort next() {
        OrderItemSort[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }

    @NotNull
    public OrderItemSort previous() {
        OrderItemSort[] vals = values();
        return vals[(this.ordinal() - 1 + vals.length) % vals.length];
    }
}
