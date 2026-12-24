package app.beverageinventory.service.staff;

import app.beverageinventory.domain.InviteCode;
import app.beverageinventory.repository.PendingInvite;
import app.beverageinventory.repository.StaffInviteRepository;
import app.beverageinventory.repository.StaffRepository;
import app.beverageinventory.repository.UsernameInUseException;
import app.beverageinventory.service.auth.IssuedTokens;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.auth.SessionService;
import app.beverageinventory.service.auth.SignedInUser;
import jakarta.enterprise.context.ApplicationScoped;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * Staff invites (#52): the manager creates one, and the code brings a new
 * staff member in or sets a new password for an existing one. Every refused
 * code gets the same exception and costs the same bcrypt work, so a refusal
 * does not tell which part of the code was wrong. Log lines name invites and
 * users by their ids, never a code, a name or a username (security.md).
 */
@ApplicationScoped
public class StaffInviteService {

    /** An invite is valid for 72 hours (decided on #52, 2026-12-24). */
    static final Duration VALIDITY = Duration.ofDays(3);

    /** The 5th wrong secret invalidates the invite; a right one uses no attempt (decided on #52, 2026-12-24). */
    static final int MAX_WRONG_CODES = 5;

    /** Codes drawn before giving up on a free lookup: with a few invites among 2^20 lookups, one draw nearly always is. */
    static final int MAX_DRAWS = 10;

    private static final Logger LOG = Logger.getLogger(StaffInviteService.class);

    private final StaffInviteRepository invites;
    private final StaffRepository staff;
    private final PasswordHashes hashes;
    private final SessionService sessions;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    StaffInviteService(StaffInviteRepository invites, StaffRepository staff, PasswordHashes hashes,
            SessionService sessions, Clock clock) {
        this.invites = invites;
        this.staff = staff;
        this.hashes = hashes;
        this.sessions = sessions;
        this.clock = clock;
    }

    /**
     * Creates an invite and returns its code, the only time it is ever shown.
     *
     * @param staffId null for a new-staff invite; the staff member for a reset
     *                invite, which replaces any pending one of the member
     * @throws StaffNotFoundException when no staff member has the id
     * @throws StaffInactiveException when the staff member is inactive
     */
    public CreatedInvite create(UUID staffId) {
        InviteKind kind = staffId == null ? InviteKind.NEW_STAFF : InviteKind.RESET;
        if (staffId != null) {
            Optional<Boolean> active = staff.activeState(staffId);
            if (active.isEmpty()) {
                LOG.infof("Reset invite refused for user %s: not a staff member", staffId);
                throw new StaffNotFoundException();
            }
            if (!active.get()) {
                LOG.infof("Reset invite refused for user %s: the account is inactive", staffId);
                throw new StaffInactiveException();
            }
        }
        Instant now = clock.instant();
        Instant expiresAt = now.plus(VALIDITY);
        for (int draw = 0; draw < MAX_DRAWS; draw++) {
            String code = InviteCode.generate(random);
            InviteCode.Parts parts = InviteCode.parse(code).orElseThrow();
            UUID id = UUID.randomUUID();
            if (invites.store(id, parts.lookup(), hashes.hash(parts.secret()), staffId, now, expiresAt)) {
                if (staffId == null) {
                    LOG.infof("Invite %s created for a new staff member", id);
                } else {
                    LOG.infof("Reset invite %s created for user %s", id, staffId);
                }
                return new CreatedInvite(code, kind, expiresAt);
            }
        }
        throw new IllegalStateException("No free invite lookup after " + MAX_DRAWS + " draws");
    }

    /**
     * Tells what the code is for. A wrong code counts as an attempt on its invite.
     *
     * @throws InviteRefusedException for any refusal, without saying why
     */
    public CheckedInvite check(String code) {
        PendingInvite invite = verified(code);
        LOG.infof("Invite %s checked", invite.id());
        return new CheckedInvite(kindOf(invite), invite.staffUsername(), invite.expiresAt());
    }

    /**
     * Uses the invite: creates the staff account of a new-staff invite, or sets
     * the new password of a reset invite and revokes every refresh token family
     * of the member; then starts a session, as a login does.
     *
     * @param newStaff the account of a new-staff invite; ignored for a reset invite
     * @throws InviteRefusedException for any refused code, without saying why
     * @throws InviteFieldsMissingException when a new-staff invite lacks the id, the name or the username
     * @throws UsernameTakenException when the username of a new staff account is taken
     */
    public IssuedTokens redeem(String code, NewStaff newStaff, String password) {
        PendingInvite invite = verified(code);
        return invite.staffId() == null ? redeemNewStaff(invite, newStaff, password) : redeemReset(invite, password);
    }

    private IssuedTokens redeemNewStaff(PendingInvite invite, NewStaff newStaff, String password) {
        List<String> missing = new ArrayList<>();
        if (newStaff.id() == null) {
            missing.add("id");
        }
        if (isBlank(newStaff.name())) {
            missing.add("name");
        }
        if (isBlank(newStaff.username())) {
            missing.add("username");
        }
        if (!missing.isEmpty()) {
            LOG.infof("Invite %s not redeemed: the new staff account lacks fields", invite.id());
            throw new InviteFieldsMissingException(missing);
        }
        boolean redeemed;
        try {
            redeemed = invites.redeemNewStaff(invite, newStaff.id(), newStaff.name(), newStaff.username(),
                    hashes.hash(password), clock.instant());
        } catch (UsernameInUseException e) {
            LOG.infof("Invite %s not redeemed: the username is taken", invite.id());
            throw new UsernameTakenException(e);
        }
        if (!redeemed) {
            LOG.infof("Invite code refused for invite %s: another redeem used it meanwhile", invite.id());
            throw new InviteRefusedException();
        }
        LOG.infof("Invite %s redeemed: staff member %s created", invite.id(), newStaff.id());
        return sessions.start(new SignedInUser(newStaff.id(), newStaff.name(), "staff"));
    }

    private IssuedTokens redeemReset(PendingInvite invite, String password) {
        if (!invites.redeemReset(invite, hashes.hash(password), clock.instant())) {
            LOG.infof("Invite code refused for invite %s: used meanwhile, or user %s deactivated", invite.id(),
                    invite.staffId());
            throw new InviteRefusedException();
        }
        LOG.infof("Invite %s redeemed: password of user %s reset, every refresh token family revoked", invite.id(),
                invite.staffId());
        return sessions.start(new SignedInUser(invite.staffId(), invite.staffName(), "staff"));
    }

    /**
     * The invite of the code, after counting an attempt on it, which is given
     * back when the secret is right.
     */
    private PendingInvite verified(String code) {
        Optional<InviteCode.Parts> parsed = InviteCode.parse(code);
        if (parsed.isEmpty()) {
            // The same bcrypt work as a wrong secret, so the response time
            // does not tell how far the code got.
            hashes.matchesNone(code);
            LOG.info("Invite code refused: not an invite code");
            throw new InviteRefusedException();
        }
        InviteCode.Parts parts = parsed.get();
        Optional<PendingInvite> counted = invites.countAttempt(parts.lookup(), MAX_WRONG_CODES, clock.instant());
        if (counted.isEmpty()) {
            hashes.matchesNone(parts.secret());
            LOG.info("Invite code refused: no usable invite has the code");
            throw new InviteRefusedException();
        }
        PendingInvite invite = counted.get();
        if (!hashes.matches(parts.secret(), invite.secretHash())) {
            LOG.infof("Invite code refused for invite %s: wrong code", invite.id());
            throw new InviteRefusedException();
        }
        invites.giveBackAttempt(invite.id());
        return invite;
    }

    private static InviteKind kindOf(PendingInvite invite) {
        return invite.staffId() == null ? InviteKind.NEW_STAFF : InviteKind.RESET;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
