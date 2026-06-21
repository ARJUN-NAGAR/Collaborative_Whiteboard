package com.example.collaborative_whiteboard_18.service;

import com.example.collaborative_whiteboard_18.model.MeetingState;
import com.example.collaborative_whiteboard_18.model.Participant;
import com.example.collaborative_whiteboard_18.model.Permission;
import com.example.collaborative_whiteboard_18.model.Role;
import com.example.collaborative_whiteboard_18.model.WhiteboardSession;
import com.example.collaborative_whiteboard_18.repository.WhiteboardSessionRepository;
import com.example.collaborative_whiteboard_18.util.AuthorizationException;
import com.example.collaborative_whiteboard_18.util.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Centralised backend authorization layer.
 *
 * Implements the mandated validation chain for every protected action:
 * <pre>
 *   authenticated? → room exists? → room active? → role valid? → permission allowed?
 * </pre>
 *
 * Authority is derived exclusively from server-side state (the participant's
 * stored {@link Role}); nothing the client sends can grant a capability.
 */
@Service
@RequiredArgsConstructor
public class AuthorizationService {

    private final WhiteboardSessionRepository sessionRepository;

    /** Load a session or fail with 404. */
    public WhiteboardSession requireSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            throw new NotFoundException("Session id is required");
        }
        return sessionRepository.findById(sessionId)
                .orElseThrow(() -> new NotFoundException("Session not found: " + sessionId));
    }

    /** The caller's role within the session, or fail if they are not a member. */
    public Role requireRole(WhiteboardSession session, String userId) {
        if (userId == null || userId.isBlank()) {
            throw new AuthorizationException("Not authenticated");
        }
        Participant participant = session.getParticipants().stream()
                .filter(p -> userId.equals(p.getUserId()))
                .findFirst()
                .orElseThrow(() -> new AuthorizationException("Not a member of this session"));
        return Role.fromString(participant.getRole());
    }

    /**
     * Full authorization check. Returns the loaded session so callers can act
     * on it without re-querying.
     *
     * @param requireActive when true the meeting must be in a collaboration-
     *                      enabled state (CREATED/ACTIVE).
     */
    public WhiteboardSession authorize(String sessionId, String userId,
                                       Permission permission, boolean requireActive) {
        // 1. authenticated  2. room exists
        WhiteboardSession session = requireSession(sessionId);

        // 3. room active (when the action is only valid on a live meeting)
        if (requireActive && !session.lifecycleState().allowsCollaboration()) {
            throw new AuthorizationException("Meeting is not active");
        }

        // 4. role valid
        Role role = requireRole(session, userId);

        // 5. permission allowed
        if (!role.can(permission)) {
            throw new AuthorizationException(
                    "Role " + role + " is not permitted to " + permission);
        }
        return session;
    }

    public boolean hasPermission(WhiteboardSession session, String userId, Permission permission) {
        if (userId == null) return false;
        return session.getParticipants().stream()
                .filter(p -> userId.equals(p.getUserId()))
                .findFirst()
                .map(p -> Role.fromString(p.getRole()).can(permission))
                .orElse(false);
    }

    /** True when the user may mutate the canvas right now (state + lock + role aware). */
    public boolean canEditNow(WhiteboardSession session, String userId) {
        if (!session.lifecycleState().allowsCollaboration()) return false;

        Participant participant = session.getParticipants().stream()
                .filter(p -> userId != null && userId.equals(p.getUserId()))
                .findFirst()
                .orElse(null);
        if (participant == null) return false;

        Role role = Role.fromString(participant.getRole());

        // A locked board is editable only by moderators (OWNER/ADMIN).
        if (session.isLocked() && !role.atLeast(Role.ADMIN)) return false;

        if (role.can(Permission.EDIT_BOARD)) return true;

        // PARTICIPANT gets limited editing only when the owner has enabled it.
        return role == Role.PARTICIPANT && session.isParticipantEditingEnabled();
    }

    /** Guard against acting on a participant whose role meets/exceeds the caller. */
    public void requireOutranks(Role actor, Role target, String action) {
        if (!actor.outranks(target)) {
            throw new AuthorizationException("Cannot " + action + " a user with an equal or higher role");
        }
    }
}
