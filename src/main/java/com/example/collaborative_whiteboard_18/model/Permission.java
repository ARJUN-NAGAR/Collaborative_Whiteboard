package com.example.collaborative_whiteboard_18.model;

/**
 * Fine-grained, backend-enforced capabilities.
 *
 * Every sensitive action maps to one of these permissions. The authority to
 * perform an action is derived purely from the caller's {@link Role} via the
 * permission matrix declared in {@link Role}; the frontend never decides
 * authority.
 */
public enum Permission {

    // ── Meeting lifecycle ────────────────────────────────────────────────
    END_MEETING,
    ACTIVATE_MEETING,      // activate / deactivate / pause / archive transitions

    // ── Role & ownership management ──────────────────────────────────────
    PROMOTE_ADMIN,         // promote to / demote from ADMIN
    TRANSFER_OWNERSHIP,
    ASSIGN_PRESENTER,
    MANAGE_PERMISSIONS,

    // ── Moderation ───────────────────────────────────────────────────────
    MODERATE_USERS,
    REMOVE_USERS,

    // ── Workspace / board ────────────────────────────────────────────────
    DELETE_WORKSPACE,
    LOCK_BOARD,
    EDIT_BOARD,
    DELETE_LAYER,
    SCREEN_SHARE,
    EXPORT,

    // ── Baseline collaboration ───────────────────────────────────────────
    CHAT,
    RAISE_HAND,
    VIEW
}
