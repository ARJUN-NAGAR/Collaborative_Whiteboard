package com.example.collaborative_whiteboard_18.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RolePermissionTest {

    @Test
    void ownerHasEveryPermission() {
        for (Permission p : Permission.values()) {
            assertTrue(Role.OWNER.can(p), "OWNER should have " + p);
        }
    }

    @Test
    void adminCanModerateButNotManageWorkspaceOrOwnership() {
        assertTrue(Role.ADMIN.can(Permission.REMOVE_USERS));
        assertTrue(Role.ADMIN.can(Permission.ACTIVATE_MEETING));
        assertTrue(Role.ADMIN.can(Permission.ASSIGN_PRESENTER));
        assertTrue(Role.ADMIN.can(Permission.LOCK_BOARD));

        assertFalse(Role.ADMIN.can(Permission.DELETE_WORKSPACE));
        assertFalse(Role.ADMIN.can(Permission.TRANSFER_OWNERSHIP));
        assertFalse(Role.ADMIN.can(Permission.PROMOTE_ADMIN));
        assertFalse(Role.ADMIN.can(Permission.MANAGE_PERMISSIONS));
        assertFalse(Role.ADMIN.can(Permission.END_MEETING));
    }

    @Test
    void presenterCanEditButNotModerate() {
        assertTrue(Role.PRESENTER.can(Permission.EDIT_BOARD));
        assertTrue(Role.PRESENTER.can(Permission.SCREEN_SHARE));
        assertFalse(Role.PRESENTER.can(Permission.MODERATE_USERS));
        assertFalse(Role.PRESENTER.can(Permission.ASSIGN_PRESENTER));
    }

    @Test
    void participantCanChatButNotEditByDefault() {
        assertTrue(Role.PARTICIPANT.can(Permission.CHAT));
        assertTrue(Role.PARTICIPANT.can(Permission.RAISE_HAND));
        assertFalse(Role.PARTICIPANT.can(Permission.EDIT_BOARD));
    }

    @Test
    void viewerCanOnlyView() {
        assertTrue(Role.VIEWER.can(Permission.VIEW));
        assertFalse(Role.VIEWER.can(Permission.CHAT));
        assertFalse(Role.VIEWER.can(Permission.EDIT_BOARD));
    }

    @Test
    void rankingIsStrictlyOrdered() {
        assertTrue(Role.OWNER.outranks(Role.ADMIN));
        assertTrue(Role.ADMIN.outranks(Role.PRESENTER));
        assertTrue(Role.PRESENTER.outranks(Role.PARTICIPANT));
        assertTrue(Role.PARTICIPANT.outranks(Role.VIEWER));
        assertFalse(Role.ADMIN.outranks(Role.ADMIN));
        assertTrue(Role.ADMIN.atLeast(Role.ADMIN));
    }

    @Test
    void legacyAndUnknownRolesMapSafely() {
        assertEquals(Role.PRESENTER, Role.fromString("EDITOR"));
        assertEquals(Role.OWNER, Role.fromString("owner"));
        assertEquals(Role.PARTICIPANT, Role.fromString(null));
        assertEquals(Role.PARTICIPANT, Role.fromString("nonsense"));
    }
}
