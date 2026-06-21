package com.example.collaborative_whiteboard_18.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MeetingStateTest {

    @Test
    void happyPathTransitionsAreLegal() {
        assertTrue(MeetingState.CREATED.canTransitionTo(MeetingState.ACTIVE));
        assertTrue(MeetingState.ACTIVE.canTransitionTo(MeetingState.PAUSED));
        assertTrue(MeetingState.PAUSED.canTransitionTo(MeetingState.INACTIVE));
        assertTrue(MeetingState.INACTIVE.canTransitionTo(MeetingState.ENDED));
        assertTrue(MeetingState.ENDED.canTransitionTo(MeetingState.ARCHIVED));
    }

    @Test
    void endedCanBeReactivatedButArchivedIsTerminal() {
        assertTrue(MeetingState.ENDED.canTransitionTo(MeetingState.ACTIVE));
        assertFalse(MeetingState.ARCHIVED.canTransitionTo(MeetingState.ACTIVE));
        assertTrue(MeetingState.ARCHIVED.isTerminal());
    }

    @Test
    void illegalTransitionsAreRejected() {
        assertFalse(MeetingState.ACTIVE.canTransitionTo(MeetingState.ARCHIVED));
        assertFalse(MeetingState.ARCHIVED.canTransitionTo(MeetingState.ENDED));
        assertFalse(MeetingState.ENDED.canTransitionTo(MeetingState.PAUSED));
    }

    @Test
    void collaborationOnlyAllowedWhileLive() {
        assertTrue(MeetingState.ACTIVE.allowsCollaboration());
        assertTrue(MeetingState.CREATED.allowsCollaboration());
        assertFalse(MeetingState.PAUSED.allowsCollaboration());
        assertFalse(MeetingState.INACTIVE.allowsCollaboration());
        assertFalse(MeetingState.ENDED.allowsCollaboration());
        assertFalse(MeetingState.ARCHIVED.allowsCollaboration());
    }

    @Test
    void fromStringIsLenient() {
        assertEquals(MeetingState.ACTIVE, MeetingState.fromString("active"));
        assertEquals(MeetingState.ACTIVE, MeetingState.fromString(null));
        assertEquals(MeetingState.ACTIVE, MeetingState.fromString("garbage"));
    }
}
