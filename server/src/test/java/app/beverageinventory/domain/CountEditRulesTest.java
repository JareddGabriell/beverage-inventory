package app.beverageinventory.domain;

import static app.beverageinventory.domain.PushReason.ONLY_AUTHOR_OR_MANAGER_EDITS;
import static app.beverageinventory.domain.PushReason.SENT_BY_SOMEONE_ELSE;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.domain.CountEditRules.Person;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Who may edit a count, and who may send the edit (#133). */
class CountEditRulesTest {

    private static final Person MANAGER = new Person(new UUID(0, 1), true);
    private static final Person ANA = new Person(new UUID(0, 2), false);
    private static final Person BRUNO = new Person(new UUID(0, 3), false);

    @Test
    void theAuthorOfTheCountAndTheManagerEditIt() {
        assertThat(CountEditRules.permission(ANA, ANA, ANA.id())).isEmpty();
        assertThat(CountEditRules.permission(MANAGER, MANAGER, ANA.id())).isEmpty();
    }

    @Test
    void otherStaffDoNotEditItWhoeverSendsTheEdit() {
        assertThat(CountEditRules.permission(BRUNO, BRUNO, ANA.id())).hasValue(ONLY_AUTHOR_OR_MANAGER_EDITS);
        assertThat(CountEditRules.permission(BRUNO, MANAGER, ANA.id())).hasValue(ONLY_AUTHOR_OR_MANAGER_EDITS);
    }

    @Test
    void onlyTheManagerSendsTheEditOfSomeoneElse() {
        assertThat(CountEditRules.permission(ANA, MANAGER, ANA.id())).isEmpty();
        assertThat(CountEditRules.permission(ANA, BRUNO, ANA.id())).hasValue(SENT_BY_SOMEONE_ELSE);
        assertThat(CountEditRules.permission(MANAGER, ANA, ANA.id())).hasValue(SENT_BY_SOMEONE_ELSE);
    }
}
