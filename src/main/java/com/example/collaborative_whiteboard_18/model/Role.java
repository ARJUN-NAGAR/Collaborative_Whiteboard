package com.example.collaborative_whiteboard_18.model;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Role-based access control hierarchy.
 *
 * Roles are ordered by {@link #rank()} (higher = more authority). The static
 * permission matrix below is the single source of truth for what each role may
 * do and mirrors the product spec exactly. Legacy role strings (e.g. "EDITOR")
 * are mapped onto this hierarchy by {@link #fromString(String)}.
 */
public enum Role {

    OWNER(100),
    ADMIN(80),
    PRESENTER(60),
    PARTICIPANT(40),
    VIEWER(20);

    private final int rank;

    Role(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    /** True when this role is at least as privileged as {@code other}. */
    public boolean atLeast(Role other) {
        return this.rank >= other.rank;
    }

    public boolean outranks(Role other) {
        return this.rank > other.rank;
    }

    // ── Permission matrix ────────────────────────────────────────────────
    private static final Map<Role, Set<Permission>> MATRIX = Map.of(
            OWNER, EnumSet.allOf(Permission.class),

            ADMIN, EnumSet.of(
                    Permission.ACTIVATE_MEETING,
                    Permission.ASSIGN_PRESENTER,
                    Permission.MODERATE_USERS,
                    Permission.REMOVE_USERS,
                    Permission.LOCK_BOARD,
                    Permission.EDIT_BOARD,
                    Permission.DELETE_LAYER,
                    Permission.SCREEN_SHARE,
                    Permission.EXPORT,
                    Permission.CHAT,
                    Permission.RAISE_HAND,
                    Permission.VIEW),

            PRESENTER, EnumSet.of(
                    Permission.EDIT_BOARD,
                    Permission.DELETE_LAYER,
                    Permission.SCREEN_SHARE,
                    Permission.EXPORT,
                    Permission.CHAT,
                    Permission.RAISE_HAND,
                    Permission.VIEW),

            PARTICIPANT, EnumSet.of(
                    Permission.CHAT,
                    Permission.RAISE_HAND,
                    Permission.VIEW),

            VIEWER, EnumSet.of(
                    Permission.VIEW)
    );

    public Set<Permission> permissions() {
        return MATRIX.getOrDefault(this, EnumSet.noneOf(Permission.class));
    }

    public boolean can(Permission permission) {
        return permissions().contains(permission);
    }

    /**
     * Parse a stored/legacy role string into a {@link Role}.
     * Unknown or null values default to {@link #PARTICIPANT} (least privilege
     * above view-only). The legacy "EDITOR" role maps to {@link #PRESENTER}.
     */
    public static Role fromString(String value) {
        if (value == null) return PARTICIPANT;
        switch (value.trim().toUpperCase()) {
            case "OWNER":       return OWNER;
            case "ADMIN":       return ADMIN;
            case "PRESENTER":
            case "EDITOR":      return PRESENTER;
            case "PARTICIPANT": return PARTICIPANT;
            case "VIEWER":      return VIEWER;
            default:            return PARTICIPANT;
        }
    }
}
