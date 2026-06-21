package com.example.collaborative_whiteboard_18.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Strict meeting lifecycle state machine.
 *
 * <pre>
 *   CREATED → ACTIVE → PAUSED → INACTIVE → ENDED → ARCHIVED
 * </pre>
 *
 * Only the transitions declared in {@link #ALLOWED} are legal; every other
 * transition is rejected by the service layer. Collaboration (drawing, layer
 * edits, etc.) is only permitted while {@link #allowsCollaboration()} is true.
 */
public enum MeetingState {

    CREATED,
    ACTIVE,
    PAUSED,
    INACTIVE,
    ENDED,
    ARCHIVED;

    private static final Map<MeetingState, Set<MeetingState>> ALLOWED = Map.of(
            CREATED,  EnumSet.of(ACTIVE, ENDED, ARCHIVED),
            ACTIVE,   EnumSet.of(PAUSED, INACTIVE, ENDED),
            PAUSED,   EnumSet.of(ACTIVE, INACTIVE, ENDED),
            INACTIVE, EnumSet.of(ACTIVE, ENDED, ARCHIVED),
            ENDED,    EnumSet.of(ACTIVE, ARCHIVED),
            ARCHIVED, EnumSet.noneOf(MeetingState.class)
    );

    public boolean canTransitionTo(MeetingState target) {
        return ALLOWED.getOrDefault(this, EnumSet.noneOf(MeetingState.class)).contains(target);
    }

    /** Users may join and collaborate only in these states. */
    public boolean allowsCollaboration() {
        return this == ACTIVE || this == CREATED;
    }

    /** Terminal, read-only historical state. */
    public boolean isTerminal() {
        return this == ARCHIVED;
    }

    public static MeetingState fromString(String value) {
        if (value == null) return ACTIVE;
        try {
            return MeetingState.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return ACTIVE;
        }
    }
}
