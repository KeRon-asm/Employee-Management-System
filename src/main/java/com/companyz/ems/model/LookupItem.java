package com.companyz.ems.model;

import java.util.Objects;

/**
 * One choice in a lookup table: a job title, division, state or city, as its key and its name.
 * The edit form shows {@link #name()} in a dropdown and saves {@link #id()}.
 */
public record LookupItem(int id, String name) {

    public LookupItem {
        Objects.requireNonNull(name, "name");
    }

    /** JComboBox shows toString(), so a dropdown of LookupItems lists the names. */
    @Override
    public String toString() {
        return name;
    }
}
