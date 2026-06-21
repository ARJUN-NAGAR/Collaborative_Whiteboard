package com.example.collaborative_whiteboard_18.controller;

import com.example.collaborative_whiteboard_18.dto.CreateSessionRequest;
import com.example.collaborative_whiteboard_18.dto.ToggleRequest;
import com.example.collaborative_whiteboard_18.dto.UpdateElementsRequest;
import com.example.collaborative_whiteboard_18.model.MeetingState;
import com.example.collaborative_whiteboard_18.model.WhiteboardSession;
import com.example.collaborative_whiteboard_18.service.SessionService;
import com.example.collaborative_whiteboard_18.websocket.WebSocketMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * REST endpoints for session lifecycle and role management.
 *
 * Every mutating endpoint derives the caller from the authenticated JWT
 * principal ({@link Principal#getName()} == userId). Authority is validated on
 * the backend; the client cannot grant itself any capability.
 */
@RestController
@RequestMapping("/api/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;
    private final SimpMessagingTemplate messagingTemplate;

    private static String callerId(Principal principal) {
        return principal != null ? principal.getName() : null;
    }

    private void broadcast(String sessionId, String type, Map<String, Object> extra) {
        WebSocketMessage msg = WebSocketMessage.builder()
                .type(type)
                .sessionId(sessionId)
                .build();
        if (extra != null) msg.getAdditionalProperties().putAll(extra);
        messagingTemplate.convertAndSend("/topic/board/" + sessionId, msg);
    }

    // ── Create ──────────────────────────────────────────────────────────────
    @PostMapping
    public ResponseEntity<?> createSession(@RequestBody CreateSessionRequest req) {
        WhiteboardSession session = sessionService.createSession(
                req.getName(), req.getOwnerName(), req.getOwnerId());
        return ResponseEntity.ok(session);
    }

    // ── Read ─────────────────────────────────────────────────────────────────
    @GetMapping
    public ResponseEntity<?> getAllSessions() {
        return ResponseEntity.ok(sessionService.getAllSessions());
    }

    @GetMapping("/active")
    public ResponseEntity<?> getActiveSessions() {
        return ResponseEntity.ok(sessionService.getActiveSessions());
    }

    @GetMapping("/analytics")
    public ResponseEntity<?> getAnalytics() {
        return ResponseEntity.ok(sessionService.getAnalytics());
    }

    // IMPORTANT: /active and /analytics must be declared BEFORE /{id}
    @GetMapping("/{id}")
    public ResponseEntity<?> getSession(@PathVariable String id) {
        return sessionService.getSession(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // ── Elements ───────────────────────────────────────────────────────────────
    @PutMapping("/{id}/elements")
    public ResponseEntity<?> updateElements(@PathVariable String id,
                                            @RequestBody UpdateElementsRequest req) {
        return ResponseEntity.ok(sessionService.updateElements(id, req.getElements()));
    }

    // ── Lifecycle ────────────────────────────────────────────────────────────
    @PutMapping("/{id}/toggle")
    public ResponseEntity<?> toggleSession(@PathVariable String id,
                                           @RequestBody ToggleRequest req,
                                           Principal principal) {
        MeetingState target = MeetingState.fromString(req.resolvedStatus());
        WhiteboardSession s = sessionService.transitionState(id, callerId(principal), target);
        broadcast(id, "MEETING_STATE_CHANGED", Map.of("status", s.getStatus()));
        return ResponseEntity.ok(s);
    }

    @PostMapping("/{id}/end")
    public ResponseEntity<?> endMeeting(@PathVariable String id, Principal principal) {
        WhiteboardSession s = sessionService.transitionState(id, callerId(principal), MeetingState.ENDED);
        broadcast(id, "MEETING_ENDED", null);
        return ResponseEntity.ok(s);
    }

    @PostMapping("/{id}/activate")
    public ResponseEntity<?> activate(@PathVariable String id, Principal principal) {
        WhiteboardSession s = sessionService.transitionState(id, callerId(principal), MeetingState.ACTIVE);
        broadcast(id, "MEETING_RESUMED", Map.of("status", s.getStatus()));
        return ResponseEntity.ok(s);
    }

    @PostMapping("/{id}/deactivate")
    public ResponseEntity<?> deactivate(@PathVariable String id, Principal principal) {
        WhiteboardSession s = sessionService.transitionState(id, callerId(principal), MeetingState.INACTIVE);
        broadcast(id, "MEETING_INACTIVE", Map.of("status", s.getStatus()));
        return ResponseEntity.ok(s);
    }

    @PostMapping("/{id}/archive")
    public ResponseEntity<?> archive(@PathVariable String id, Principal principal) {
        WhiteboardSession s = sessionService.transitionState(id, callerId(principal), MeetingState.ARCHIVED);
        broadcast(id, "MEETING_ARCHIVED", Map.of("status", s.getStatus()));
        return ResponseEntity.ok(s);
    }

    // ── Board controls ───────────────────────────────────────────────────────
    @PostMapping("/{id}/lock")
    public ResponseEntity<?> lockSession(@PathVariable String id, Principal principal) {
        sessionService.setLock(id, callerId(principal), true);
        broadcast(id, "BOARD_LOCKED", Map.of("locked", true));
        return ResponseEntity.ok(Map.of("locked", true));
    }

    @PostMapping("/{id}/unlock")
    public ResponseEntity<?> unlockSession(@PathVariable String id, Principal principal) {
        sessionService.setLock(id, callerId(principal), false);
        broadcast(id, "BOARD_LOCKED", Map.of("locked", false));
        return ResponseEntity.ok(Map.of("locked", false));
    }

    @PutMapping("/{id}/participant-editing")
    public ResponseEntity<?> participantEditing(@PathVariable String id,
                                                @RequestParam boolean enabled,
                                                Principal principal) {
        sessionService.setParticipantEditing(id, callerId(principal), enabled);
        return ResponseEntity.ok(Map.of("participantEditingEnabled", enabled));
    }

    // ── Delete ───────────────────────────────────────────────────────────────
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteSession(@PathVariable String id, Principal principal) {
        sessionService.deleteSession(id, callerId(principal));
        broadcast(id, "WORKSPACE_DELETED", null);
        return ResponseEntity.ok("Session deleted");
    }

    // ── Users ─────────────────────────────────────────────────────────────────
    @GetMapping("/{id}/users")
    public ResponseEntity<?> getUsers(@PathVariable String id) {
        return sessionService.getSession(id)
                .map(s -> ResponseEntity.ok(Map.of(
                        "count", s.getParticipants().size(),
                        "users", s.getParticipants())))
                .orElse(ResponseEntity.notFound().build());
    }

    // ── Participation ─────────────────────────────────────────────────────────
    @PostMapping("/join")
    public ResponseEntity<?> joinSession(@RequestParam String shareCode,
                                         @RequestParam String userId) {
        Optional<WhiteboardSession> session = sessionService.joinSession(shareCode, userId);
        return session.map(ResponseEntity::ok)
                .orElse(ResponseEntity.badRequest().build());
    }

    @PostMapping("/{id}/leave")
    public ResponseEntity<?> leaveSession(@PathVariable String id,
                                          @RequestParam String userId) {
        sessionService.leaveSession(id, userId);
        return ResponseEntity.ok("Left session");
    }

    @PostMapping("/{id}/remove-user")
    public ResponseEntity<?> removeUser(@PathVariable String id,
                                        @RequestParam String userId,
                                        Principal principal) {
        sessionService.removeUser(id, callerId(principal), userId);
        broadcast(id, "USER_REMOVED", Map.of("targetUserId", userId));
        return ResponseEntity.ok("User removed");
    }

    // ── Role / ownership management ──────────────────────────────────────────────
    @PutMapping("/{id}/role")
    public ResponseEntity<?> updateRole(@PathVariable String id,
                                        @RequestParam String userId,
                                        @RequestParam String role,
                                        Principal principal) {
        sessionService.updateRole(id, callerId(principal), userId, role);
        broadcast(id, "ROLE_UPDATED", roleEvent(userId, role));
        return ResponseEntity.ok("Role updated");
    }

    @PostMapping("/{id}/promote")
    public ResponseEntity<?> promote(@PathVariable String id,
                                     @RequestParam String userId,
                                     Principal principal) {
        sessionService.promoteToAdmin(id, callerId(principal), userId);
        broadcast(id, "USER_PROMOTED", roleEvent(userId, "ADMIN"));
        return ResponseEntity.ok("User promoted to ADMIN");
    }

    @PostMapping("/{id}/demote")
    public ResponseEntity<?> demote(@PathVariable String id,
                                    @RequestParam String userId,
                                    Principal principal) {
        sessionService.demoteFromAdmin(id, callerId(principal), userId);
        broadcast(id, "ROLE_UPDATED", roleEvent(userId, "PARTICIPANT"));
        return ResponseEntity.ok("Admin demoted");
    }

    @PostMapping("/{id}/assign-presenter")
    public ResponseEntity<?> assignPresenter(@PathVariable String id,
                                             @RequestParam String userId,
                                             Principal principal) {
        sessionService.assignPresenter(id, callerId(principal), userId);
        broadcast(id, "ROLE_UPDATED", roleEvent(userId, "PRESENTER"));
        return ResponseEntity.ok("Presenter assigned");
    }

    @PostMapping("/{id}/transfer-ownership")
    public ResponseEntity<?> transferOwnership(@PathVariable String id,
                                               @RequestParam String userId,
                                               Principal principal) {
        sessionService.transferOwnership(id, callerId(principal), userId);
        Map<String, Object> extra = new HashMap<>();
        extra.put("newOwnerId", userId);
        extra.put("previousOwnerId", callerId(principal));
        broadcast(id, "OWNERSHIP_TRANSFERRED", extra);
        return ResponseEntity.ok("Ownership transferred");
    }

    private static Map<String, Object> roleEvent(String userId, String role) {
        Map<String, Object> extra = new HashMap<>();
        extra.put("targetUserId", userId);
        extra.put("role", role);
        return extra;
    }
}
