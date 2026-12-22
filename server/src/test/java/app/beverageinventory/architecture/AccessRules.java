package app.beverageinventory.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.quarkus.security.Authenticated;
import jakarta.annotation.security.PermitAll;
import jakarta.annotation.security.RolesAllowed;
import jakarta.ws.rs.HttpMethod;
import java.lang.annotation.Annotation;
import java.util.List;

/**
 * Every endpoint declares who may call it (server-architecture.md, Auth). A
 * resource method is a method annotated with a JAX-RS HTTP method
 * ({@code @GET}, {@code @POST} and the others, all meta-annotated with
 * {@code @HttpMethod}). Its access rule is {@code @RolesAllowed},
 * {@code @PermitAll} or {@code @Authenticated}, on the method or on its class.
 */
final class AccessRules {

    private static final List<Class<? extends Annotation>> ACCESS_ANNOTATIONS =
            List.of(RolesAllowed.class, PermitAll.class, Authenticated.class);

    private AccessRules() {
    }

    static ArchRule everyResourceMethodDeclaresAnAccessRule() {
        return methods().that().areMetaAnnotatedWith(HttpMethod.class)
                .should(declareAnAccessRule())
                .because("an endpoint without an explicit access rule is open by default;"
                        + " declare @RolesAllowed, @PermitAll or @Authenticated");
    }

    private static ArchCondition<JavaMethod> declareAnAccessRule() {
        return new ArchCondition<>("declare @RolesAllowed, @PermitAll or @Authenticated on the method or its class") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                boolean declared = ACCESS_ANNOTATIONS.stream().anyMatch(annotation ->
                        method.isAnnotatedWith(annotation) || method.getOwner().isAnnotatedWith(annotation));
                if (!declared) {
                    events.add(SimpleConditionEvent.violated(method,
                            method.getFullName() + " has no access annotation, on the method or on its class"));
                }
            }
        };
    }
}
