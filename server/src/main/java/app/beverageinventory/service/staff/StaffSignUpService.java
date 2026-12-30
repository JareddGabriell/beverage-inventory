package app.beverageinventory.service.staff;

import app.beverageinventory.domain.EmailCode;
import app.beverageinventory.repository.AccountFieldInUseException;
import app.beverageinventory.repository.PendingInvite;
import app.beverageinventory.repository.PendingStaffSignUp;
import app.beverageinventory.repository.StaffSignUpRepository;
import app.beverageinventory.service.auth.IssuedTokens;
import app.beverageinventory.service.auth.PasswordHashes;
import app.beverageinventory.service.auth.SessionService;
import app.beverageinventory.service.auth.SignedInUser;
import app.beverageinventory.service.email.EmailSender;
import app.beverageinventory.service.email.EmailTemplates;
import app.beverageinventory.service.signup.EmailCodeExpiredException;
import app.beverageinventory.service.signup.EmailCodeLockedException;
import app.beverageinventory.service.signup.EmailCodeRefusedException;
import jakarta.enterprise.context.ApplicationScoped;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jboss.logging.Logger;

/**
 * The sign-up of a new staff member (#137): the code of a new-staff invite
 * proves that the manager asked for the account, and a code sent by email
 * proves control of the address. The invite is used up only by the
 * confirmation, so a wrong address or a lost code can be started again. Log
 * lines name invites and users by their ids only, never the email, username,
 * password or a code (security.md).
 */
@ApplicationScoped
public class StaffSignUpService {

    /** The emails one invite may send, whatever their address. A send that fails counts too. */
    static final int MAX_EMAILS_PER_INVITE = 5;

    private static final Logger LOG = Logger.getLogger(StaffSignUpService.class);

    private final StaffInviteService invites;
    private final StaffSignUpRepository repository;
    private final PasswordHashes hashes;
    private final EmailSender email;
    private final SessionService sessions;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    StaffSignUpService(StaffInviteService invites, StaffSignUpRepository repository, PasswordHashes hashes,
            EmailSender email, SessionService sessions, Clock clock) {
        this.invites = invites;
        this.repository = repository;
        this.hashes = hashes;
        this.email = email;
        this.sessions = sessions;
        this.clock = clock;
    }

    /**
     * Checks the invite code, stores the staff member-to-be as the pending
     * sign-up of the invite in place of any other, and sends a new code to the
     * email.
     *
     * @throws InviteRefusedException for any refused invite code, without saying why
     * @throws WrongInviteKindException when the code is of a reset invite
     * @throws AccountTakenException when another user has the username or the email
     * @throws InviteEmailsUsedUpException when the invite has sent all its emails
     */
    public void start(NewStaff newStaff, String inviteCode) {
        PendingInvite invite = invites.verified(inviteCode);
        if (invite.staffId() != null) {
            LOG.infof("Staff sign-up start refused: invite %s is a reset invite", invite.id());
            throw new WrongInviteKindException();
        }
        repository.findTaken(newStaff.username(), newStaff.email()).ifPresent(field -> {
            LOG.infof("Staff sign-up start refused for invite %s: %s taken", invite.id(), field);
            throw new AccountTakenException(field, null);
        });
        String code = EmailCode.generate(random);
        Instant now = clock.instant();
        var signUp = new PendingStaffSignUp(invite.id(), newStaff.id(), newStaff.username(), newStaff.email(),
                hashes.hash(newStaff.password()), hashes.hash(code), now, now.plus(EmailCode.VALIDITY), 0);
        switch (repository.replacePending(signUp, MAX_EMAILS_PER_INVITE)) {
            case STORED -> {
                email.send(newStaff.email(), EmailTemplates.staffSignUpCode(code, EmailCode.VALIDITY));
                LOG.infof("Staff sign-up started for user %s with invite %s: email code sent", newStaff.id(),
                        invite.id());
            }
            case NO_EMAIL_LEFT -> {
                LOG.warnf("Staff sign-up start refused: invite %s sent too many emails", invite.id());
                throw new InviteEmailsUsedUpException();
            }
            case INVITE_GONE -> {
                LOG.infof("Staff sign-up start refused: invite %s was used meanwhile", invite.id());
                throw new InviteRefusedException();
            }
        }
    }

    /**
     * Checks the email code of the pending sign-up, creates the staff account,
     * uses the invite up and starts a session, as a login does.
     *
     * @throws EmailCodeRefusedException when the code is wrong
     * @throws EmailCodeLockedException when the code took too many wrong attempts
     * @throws EmailCodeExpiredException when the code expired, was used or
     *                                   replaced, or no pending sign-up has the id
     * @throws AccountTakenException when another user got the username or the
     *                               email since the start; the invite stays usable
     */
    public IssuedTokens confirm(UUID id, String code) {
        Instant now = clock.instant();
        PendingStaffSignUp signUp = repository.countAttempt(id, EmailCode.MAX_ATTEMPTS, now)
                .orElseThrow(() -> refusal(id));
        if (!hashes.matches(code, signUp.codeHash())) {
            LOG.infof("Staff sign-up confirmation refused for user %s: wrong code, attempt %d", id,
                    signUp.attempts());
            throw signUp.attempts() >= EmailCode.MAX_ATTEMPTS
                    ? new EmailCodeLockedException() : new EmailCodeRefusedException();
        }
        if (!create(signUp, now)) {
            LOG.infof("Staff sign-up confirmation refused for user %s: used or replaced meanwhile", id);
            throw new EmailCodeExpiredException();
        }
        LOG.infof("Staff sign-up confirmed: invite %s used, staff member %s created", signUp.inviteId(), id);
        return sessions.start(new SignedInUser(id, signUp.username(), "staff"));
    }

    private boolean create(PendingStaffSignUp signUp, Instant now) {
        try {
            return repository.createStaff(signUp, now);
        } catch (AccountFieldInUseException e) {
            LOG.infof("Staff sign-up confirmation refused for user %s: %s taken meanwhile", signUp.id(), e.field());
            throw new AccountTakenException(e.field(), e);
        }
    }

    /** Why no attempt could be counted: decided on the stored state. */
    private RuntimeException refusal(UUID id) {
        Optional<PendingStaffSignUp> pending = repository.find(id);
        if (pending.isPresent() && pending.get().attempts() >= EmailCode.MAX_ATTEMPTS) {
            LOG.infof("Staff sign-up confirmation refused for user %s: no attempt left", id);
            return new EmailCodeLockedException();
        }
        LOG.infof("Staff sign-up confirmation refused for user %s: expired, replaced or unknown", id);
        return new EmailCodeExpiredException();
    }
}
