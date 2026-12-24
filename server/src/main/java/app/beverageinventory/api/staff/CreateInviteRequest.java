package app.beverageinventory.api.staff;

import java.util.UUID;

/**
 * The invite the manager asks for (#52): no staff id for a new-staff invite,
 * the id of an active staff member for a reset invite.
 */
public record CreateInviteRequest(UUID staffId) {
}
