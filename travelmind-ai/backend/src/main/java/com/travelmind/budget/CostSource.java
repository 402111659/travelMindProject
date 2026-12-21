package com.travelmind.budget;

/** Where a cost came from, so the app never shows a guess as a confirmed price. */
public enum CostSource {
    /** OpenStreetMap says the place has no fee. */
    FREE,
    /** A price listed in OpenStreetMap's charge tag. */
    LISTED,
    /** A typical price for this kind of place, not a confirmed price. */
    ESTIMATE,
    /** Typed in by the traveller. */
    USER
}
