package com.example.collaborative_whiteboard_18.service;

import com.example.collaborative_whiteboard_18.model.MeetingState;
import com.example.collaborative_whiteboard_18.model.Participant;
import com.example.collaborative_whiteboard_18.model.Permission;
import com.example.collaborative_whiteboard_18.model.Role;
import com.example.collaborative_whiteboard_18.model.WhiteboardSession;
import com.example.collaborative_whiteboard_18.repository.WhiteboardSessionRepository;
import com.example.collaborative_whiteboard_18.util.AuthorizationException;
import com.example.collaborative_whiteboard_18.util.NotFoundException;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class AuthorizationServiceTest {

    private WhiteboardSession session(MeetingState state, boolean locked, Participant... participants) {
        List<Participant> list = new ArrayList<>(List.of(participants));
        return WhiteboardSession.builder()
                .id("s1")
                .status(state.name())
                .locked(locked)
                .participants(list)
                .build();
    }

    private Participant p(String id, Role role) {
        return Participant.builder().userId(id).role(role.name()).isOnline(true).build();
    }

    private AuthorizationService service(WhiteboardSession stored) {
        WhiteboardSessionRepository repo = Mockito.mock(WhiteboardSessionRepository.class);
        Mockito.when(repo.findById("s1")).thenReturn(Optional.ofNullable(stored));
        return new AuthorizationService(repo);
    }

    @Test
    void authorizeAllowsPermittedRole() {
        WhiteboardSession s = session(MeetingState.ACTIVE, false, p("owner", Role.OWNER));
        AuthorizationService auth = service(s);
        assertSame(s, auth.authorize("s1", "owner", Permission.END_MEETING, false));
    }

    @Test
    void authorizeRejectsUnderprivilegedRole() {
        WhiteboardSession s = session(MeetingState.ACTIVE, false,
                p("owner", Role.OWNER), p("pres", Role.PRESENTER));
        AuthorizationService auth = service(s);
        assertThrows(AuthorizationException.class,
                () -> auth.authorize("s1", "pres", Permission.END_MEETING, false));
    }

    @Test
    void authorizeRejectsUnauthenticatedCaller() {
        WhiteboardSession s = session(MeetingState.ACTIVE, false, p("owner", Role.OWNER));
        AuthorizationService auth = service(s);
        assertThrows(AuthorizationException.class,
                () -> auth.authorize("s1", null, Permission.VIEW, false));
    }

    @Test
    void authorizeRejectsNonMember() {
        WhiteboardSession s = session(MeetingState.ACTIVE, false, p("owner", Role.OWNER));
        AuthorizationService auth = service(s);
        assertThrows(AuthorizationException.class,
                () -> auth.authorize("s1", "stranger", Permission.VIEW, false));
    }

    @Test
    void authorizeRejectsMissingSession() {
        AuthorizationService auth = service(null);
        assertThrows(NotFoundException.class,
                () -> auth.authorize("s1", "owner", Permission.VIEW, false));
    }

    @Test
    void requireActiveBlocksInactiveMeeting() {
        WhiteboardSession s = session(MeetingState.INACTIVE, false, p("owner", Role.OWNER));
        AuthorizationService auth = service(s);
        assertThrows(AuthorizationException.class,
                () -> auth.authorize("s1", "owner", Permission.EDIT_BOARD, true));
    }

    @Test
    void canEditNowHonoursStateRoleAndLock() {
        AuthorizationService auth = new AuthorizationService(null);

        WhiteboardSession active = session(MeetingState.ACTIVE, false,
                p("pres", Role.PRESENTER), p("viewer", Role.VIEWER));
        assertTrue(auth.canEditNow(active, "pres"));
        assertFalse(auth.canEditNow(active, "viewer"));

        WhiteboardSession paused = session(MeetingState.PAUSED, false, p("pres", Role.PRESENTER));
        assertFalse(auth.canEditNow(paused, "pres"));

        WhiteboardSession locked = session(MeetingState.ACTIVE, true,
                p("owner", Role.OWNER), p("pres", Role.PRESENTER));
        assertTrue(auth.canEditNow(locked, "owner"), "owner edits a locked board");
        assertFalse(auth.canEditNow(locked, "pres"), "presenter blocked on a locked board");
    }

    @Test
    void participantEditingFollowsSessionFlag() {
        AuthorizationService auth = new AuthorizationService(null);
        WhiteboardSession s = session(MeetingState.ACTIVE, false, p("part", Role.PARTICIPANT));
        assertFalse(auth.canEditNow(s, "part"));
        s.setParticipantEditingEnabled(true);
        assertTrue(auth.canEditNow(s, "part"));
    }

    @Test
    void requireOutranksGuardsModeration() {
        AuthorizationService auth = new AuthorizationService(null);
        assertThrows(AuthorizationException.class,
                () -> auth.requireOutranks(Role.ADMIN, Role.ADMIN, "remove"));
        assertDoesNotThrow(() -> auth.requireOutranks(Role.OWNER, Role.ADMIN, "remove"));
    }
}
