package com.blinkut.common.test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Set;
import java.util.regex.Pattern;

/** Fails the build when production code branches on text. String switches are caught too. */
public final class CodingRules {
    private static final Set<String> BANNED = Set.of("equals", "equalsIgnoreCase", "contentEquals",
            "contains", "startsWith", "endsWith", "matches", "indexOf", "lastIndexOf", "regionMatches");

    private CodingRules() {}

    public static void assertNoStringMatching(String basePackage) {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(basePackage);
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
