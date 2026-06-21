package com.example.collaborative_whiteboard_18.service;

import com.example.collaborative_whiteboard_18.model.MeetingState;
import com.example.collaborative_whiteboard_18.model.Participant;
import com.example.collaborative_whiteboard_18.model.Permission;
import com.example.collaborative_whiteboard_18.model.Role;
import com.example.collaborative_whiteboard_18.model.WhiteboardSession;
import com.example.collaborative_whiteboard_18.repository.WhiteboardSessionRepository;
import com.example.collaborative_whiteboard_18.util.AuthorizationException;
import com.example.collaborative_whiteboard_18.util.NotFoundException;
import com.mongodb.BasicDBObject;
import lombok.RequiredArgsConstructor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import com.mongodb.client.result.UpdateResult;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
public class SessionService {

    private final WhiteboardSessionRepository sessionRepository;
    private final MongoTemplate mongoTemplate;
    private final AuthorizationService authorizationService;

    // ── Create ───────────────────────────────────────────────────────────────
    public WhiteboardSession createSession(String name, String ownerName, String ownerId) {
        WhiteboardSession session = WhiteboardSession.builder()
                .name(name)
                .ownerName(ownerName)
                .createdBy(ownerId)
                .createdAt(LocalDateTime.now())
                .status("ACTIVE")
                .shareCode(UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .participants(new ArrayList<>())
                .elements(new ArrayList<>())
                .build();

        session.getParticipants().add(
                Participant.builder()
                        .userId(ownerId)
                        .role("OWNER")
                        .isOnline(true)
                        .build()
        );
        return sessionRepository.save(session);
    }

    // ── Read ─────────────────────────────────────────────────────────────────
    public List<WhiteboardSession> getAllSessions() {
        return sessionRepository.findAll();
    }

    public List<WhiteboardSession> getActiveSessions() {
        return sessionRepository.findByStatus("ACTIVE");
    }

    public Optional<WhiteboardSession> getSession(String sessionId) {
        return sessionRepository.findById(sessionId);
    }

    // ── Element persistence ───────────────────────────────────────────────────
    public WhiteboardSession updateElements(String sessionId, List<Map<String, Object>> elements) {
        WhiteboardSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new RuntimeException("Session not found: " + sessionId));
        session.setElements(elements);
        return sessionRepository.save(session);
    }

    /** Atomic upsert of a single element (delta sync) */
    public void upsertElement(String sessionId, Map<String, Object> element) {
        String elementId = (String) element.get("id");
        if (elementId == null) return;

        Query matchExisting = new Query(
                Criteria.where("id").is(sessionId).and("elements.id").is(elementId));
        Update setInPlace = new Update().set("elements.$", element);
        UpdateResult result = mongoTemplate.updateFirst(matchExisting, setInPlace, WhiteboardSession.class);

        if (result.getModifiedCount() == 0) {
            Query matchSession = new Query(Criteria.where("id").is(sessionId));
            Update pushNew = new Update().push("elements", element);
            mongoTemplate.updateFirst(matchSession, pushNew, WhiteboardSession.class);
        }
    }

    /** Remove one or more elements by id without replacing the full board state. */
    public void deleteElements(String sessionId, List<String> elementIds) {
        if (elementIds == null || elementIds.isEmpty()) return;

        Query matchSession = new Query(Criteria.where("id").is(sessionId));
        Update pullDeleted = new Update().pull("elements",
                new BasicDBObject("id", new BasicDBObject("$in", elementIds)));
        mongoTemplate.updateFirst(matchSession, pullDeleted, WhiteboardSession.class);
    }

    // ── Delete ───────────────────────────────────────────────────────────────
    /** Authorized workspace deletion (OWNER only). */
    public void deleteSession(String sessionId, String callerId) {
        authorizationService.authorize(sessionId, callerId, Permission.DELETE_WORKSPACE, false);
        sessionRepository.deleteById(sessionId);
    }

    // ── Lifecycle state machine ────────────────────────────────────────────────
    /**
     * System-level state change (no caller authorization) that still enforces
     * the lifecycle state machine. Used by reconnection/grace-timer logic.
     */
    public WhiteboardSession setState(String sessionId, MeetingState target) {
        WhiteboardSession session = findOrThrow(sessionId);
        MeetingState current = session.lifecycleState();
        if (current == target) return session;
        if (!current.canTransitionTo(target)) {
            throw new IllegalStateException("Illegal meeting transition " + current + " → " + target);
        }
        session.setStatus(target.name());
        return sessionRepository.save(session);
    }

    /**
     * Caller-authorized lifecycle transition. The required permission depends on
     * the target state; the transition itself must be legal per the state machine.
     */
    public WhiteboardSession transitionState(String sessionId, String callerId, MeetingState target) {
        Permission needed = switch (target) {
            case ENDED, ARCHIVED -> Permission.END_MEETING;
            case ACTIVE, INACTIVE, PAUSED, CREATED -> Permission.ACTIVATE_MEETING;
        };
        authorizationService.authorize(sessionId, callerId, needed, false);
        return setState(sessionId, target);
    }

    public WhiteboardSession setLock(String sessionId, String callerId, boolean locked) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.LOCK_BOARD, false);
        session.setLocked(locked);
        return sessionRepository.save(session);
    }

    public WhiteboardSession setParticipantEditing(String sessionId, String callerId, boolean enabled) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.MANAGE_PERMISSIONS, false);
        session.setParticipantEditingEnabled(enabled);
        return sessionRepository.save(session);
    }

    // ── Analytics ────────────────────────────────────────────────────────────
    public Map<String, Object> getAnalytics() {
        Map<String, Object> data = new HashMap<>();
        data.put("totalSessions",   sessionRepository.count());
        data.put("activeSessions",  sessionRepository.countByStatus("ACTIVE"));

        long onlineUsers = sessionRepository.findByStatus("ACTIVE").stream()
                .flatMap(s -> s.getParticipants().stream())
                .filter(p -> Boolean.TRUE.equals(p.getIsOnline()))
                .map(Participant::getUserId)
                .distinct()
                .count();
        data.put("totalActiveUsers", onlineUsers);
        return data;
    }

    // ── Participation ─────────────────────────────────────────────────────────
    public Optional<WhiteboardSession> joinSession(String shareCode, String userId) {
        Optional<WhiteboardSession> opt = sessionRepository.findByShareCode(shareCode);
        if (opt.isEmpty()) return Optional.empty();

        WhiteboardSession session = opt.get();

        // Joins are blocked once a meeting has ended/archived until reactivated.
        MeetingState state = session.lifecycleState();
        if (state == MeetingState.ENDED || state.isTerminal()) {
            throw new AuthorizationException("Meeting is " + state + "; new joins are blocked");
        }

        boolean alreadyIn = session.getParticipants().stream()
                .anyMatch(p -> p.getUserId().equals(userId));

        if (!alreadyIn) {
            session.getParticipants().add(
                    Participant.builder()
                            .userId(userId)
                            // Default join role can draw/present; owner may demote.
                            .role(Role.PRESENTER.name())
                            .isOnline(true)
                            .build()
            );
        }
        return Optional.of(sessionRepository.save(session));
    }

    /** A user removing themselves. No special permission required. */
    public void leaveSession(String sessionId, String userId) {
        WhiteboardSession session = findOrThrow(sessionId);
        session.getParticipants().removeIf(p -> p.getUserId().equals(userId));
        sessionRepository.save(session);
    }

    // ── Moderation / RBAC mutations ─────────────────────────────────────────────
    /** Forcibly remove another user (OWNER/ADMIN). Cannot remove a peer/owner. */
    public WhiteboardSession removeUser(String sessionId, String callerId, String targetUserId) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.REMOVE_USERS, false);
        Role callerRole = authorizationService.requireRole(session, callerId);
        Role targetRole = roleOf(session, targetUserId);
        if (targetRole == Role.OWNER) {
            throw new AuthorizationException("Cannot remove the owner");
        }
        authorizationService.requireOutranks(callerRole, targetRole, "remove");
        session.getParticipants().removeIf(p -> p.getUserId().equals(targetUserId));
        return sessionRepository.save(session);
    }

    /** OWNER-only: promote a member to ADMIN. */
    public WhiteboardSession promoteToAdmin(String sessionId, String callerId, String targetUserId) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.PROMOTE_ADMIN, false);
        applyRole(session, callerId, targetUserId, Role.ADMIN);
        return sessionRepository.save(session);
    }

    /** OWNER-only: demote an ADMIN back to PARTICIPANT. */
    public WhiteboardSession demoteFromAdmin(String sessionId, String callerId, String targetUserId) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.PROMOTE_ADMIN, false);
        applyRole(session, callerId, targetUserId, Role.PARTICIPANT);
        return sessionRepository.save(session);
    }

    /** OWNER/ADMIN: assign the PRESENTER role. */
    public WhiteboardSession assignPresenter(String sessionId, String callerId, String targetUserId) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.ASSIGN_PRESENTER, false);
        applyRole(session, callerId, targetUserId, Role.PRESENTER);
        return sessionRepository.save(session);
    }

    /**
     * OWNER-only: transfer ownership. The previous owner is demoted to ADMIN so
     * there is never more than one OWNER.
     */
    public WhiteboardSession transferOwnership(String sessionId, String callerId, String targetUserId) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.TRANSFER_OWNERSHIP, false);
        Participant target = participant(session, targetUserId);
        if (callerId.equals(targetUserId)) {
            throw new IllegalArgumentException("Cannot transfer ownership to yourself");
        }
        session.getParticipants().forEach(p -> {
            if (p.getUserId().equals(callerId)) p.setRole(Role.ADMIN.name());
        });
        target.setRole(Role.OWNER.name());
        session.setCreatedBy(targetUserId);
        return sessionRepository.save(session);
    }

    /**
     * OWNER-only generic role assignment (cannot set OWNER — use transfer). Blocks
     * self-escalation and changing the owner's role.
     */
    public WhiteboardSession updateRole(String sessionId, String callerId, String targetUserId, String roleStr) {
        WhiteboardSession session =
                authorizationService.authorize(sessionId, callerId, Permission.MANAGE_PERMISSIONS, false);
        Role newRole = Role.fromString(roleStr);
        if (newRole == Role.OWNER) {
            throw new IllegalArgumentException("Use transfer-ownership to assign OWNER");
        }
        applyRole(session, callerId, targetUserId, newRole);
        return sessionRepository.save(session);
    }

    public boolean canEdit(String sessionId, String userId) {
        WhiteboardSession session = findOrThrow(sessionId);
        return authorizationService.canEditNow(session, userId);
    }

    // ── Internal helpers ────────────────────────────────────────────────────────
    private WhiteboardSession findOrThrow(String sessionId) {
        return sessionRepository.findById(sessionId)
                .orElseThrow(() -> new NotFoundException("Session not found: " + sessionId));
    }

    private Participant participant(WhiteboardSession session, String userId) {
        return session.getParticipants().stream()
                .filter(p -> p.getUserId().equals(userId))
                .findFirst()
                .orElseThrow(() -> new NotFoundException("User is not a member of this session"));
    }

    private Role roleOf(WhiteboardSession session, String userId) {
        return Role.fromString(participant(session, userId).getRole());
    }

    /** Apply a role to a target with self-escalation and owner-protection guards. */
    private void applyRole(WhiteboardSession session, String callerId, String targetUserId, Role newRole) {
        Participant target = participant(session, targetUserId);
        Role currentTargetRole = Role.fromString(target.getRole());

        if (currentTargetRole == Role.OWNER) {
            throw new AuthorizationException("Cannot change the owner's role");
        }
        // No self-escalation to a more privileged role.
        if (callerId.equals(targetUserId)) {
            Role callerRole = roleOf(session, callerId);
            if (newRole.outranks(callerRole)) {
                throw new AuthorizationException("Cannot promote yourself");
            }
        }
        target.setRole(newRole.name());
    }
}
