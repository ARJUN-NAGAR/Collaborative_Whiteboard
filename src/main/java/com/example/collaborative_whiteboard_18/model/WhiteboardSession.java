package com.example.collaborative_whiteboard_18.model;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Document(collection = "sessions")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WhiteboardSession {

    @Id
    private String id;

    private String name;        // board display name

    private String ownerName;   // display name of owner

    private String createdBy;   // userId of owner

    private String shareCode;   // short join code

    /**
     * Session lifecycle state.
     * Values: CREATED, ACTIVE, PAUSED, INACTIVE, ENDED, ARCHIVED
     *
     * NOTE: We also expose a synthetic `active` getter for backward compat
     * with any frontend code that still reads session.active.
     */
    private String status;

    private LocalDateTime createdAt;

    private List<Participant> participants;

    private List<Map<String, Object>> elements;  // persisted canvas elements

    /** When true the board is read-only for everyone except OWNER/ADMIN. */
    private Boolean locked;

    /** When true PARTICIPANT-role users are granted limited editing. */
    private Boolean participantEditingEnabled;

    /**
     * Convenience boolean for frontend and repository queries.
     * Returns true when status is ACTIVE or CREATED.
     */
    public boolean isActive() {
        return "ACTIVE".equals(status) || "CREATED".equals(status);
    }

    /** Parsed lifecycle state; never null (defaults to ACTIVE for legacy rows). */
    public MeetingState lifecycleState() {
        return MeetingState.fromString(status);
    }

    public boolean isLocked() {
        return Boolean.TRUE.equals(locked);
    }

    public boolean isParticipantEditingEnabled() {
        return Boolean.TRUE.equals(participantEditingEnabled);
    }
}