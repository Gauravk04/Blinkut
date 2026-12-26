package com.blinkut.common.test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.blinkut.common.web.PublicEndpoint;
import com.blinkut.common.web.RequiresPermission;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Build checks every service runs on its own code. */
public final class CodingRules {
    private static final Set<String> BANNED = Set.of("equals", "equalsIgnoreCase", "contentEquals",
            "contains", "startsWith", "endsWith", "matches", "indexOf", "lastIndexOf", "regionMatches");

    private CodingRules() {}

    /** Fails when an API method declares neither a permission nor that it is public. */
    public static void assertEveryEndpointDeclaresAccess(String basePackage) {
        methods().that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
                .and().areMetaAnnotatedWith(RequestMapping.class)
                .should().beAnnotatedWith(RequiresPermission.class)
                .orShould().beAnnotatedWith(PublicEndpoint.class)
                .check(productionClasses(basePackage));
    }

    private static JavaClasses productionClasses(String basePackage) {
        return new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(basePackage);
    }

    public static void assertNoStringMatching(String basePackage) {
        var classes = productionClasses(basePackage);
        var matching = new DescribedPredicate<JavaCall<?>>("string matching") {
            @Override
            public boolean test(JavaCall<?> call) {
                var owner = call.getTargetOwner();
                return owner.isEquivalentTo(Pattern.class)
                        || (owner.isEquivalentTo(String.class) && BANNED.contains(call.getName()));
            }
        };
        noClasses().should().callCodeUnitWhere(matching)
                .because("use enums, types and exception classes instead")
                .check(classes);
    }
}
