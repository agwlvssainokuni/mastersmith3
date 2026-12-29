/*
 * Copyright 2026 agwlvssainokuni
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package cherry.mastersmith;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideOutsideOfPackages;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** 機能ごとのパッケージの依存（PLT-002）。 */
@AnalyzeClasses(packages = "cherry.mastersmith", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule 循環が無い =
            slices().matching("cherry.mastersmith.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule 共通は機能を使わない = noClasses()
            .that()
            .resideInAPackage("cherry.mastersmith.common..")
            .should()
            .dependOnClassesThat(resideInAPackage("cherry.mastersmith..")
                    .and(resideOutsideOfPackage("cherry.mastersmith.common..")));

    @ArchTest
    static final ArchRule 監査は共通だけを使う = noClasses()
            .that()
            .resideInAPackage("cherry.mastersmith.audit..")
            .should()
            .dependOnClassesThat(resideInAPackage("cherry.mastersmith..")
                    .and(resideOutsideOfPackages("cherry.mastersmith.common..", "cherry.mastersmith.audit..")));

    /** 内部DB は JPA で読み書きする（PLT-001）。JDBC を直接使うのは、対象DB を扱う部分だけ */
    @ArchTest
    static final ArchRule JDBC_を直接使うのは対象DB_だけ = noClasses()
            .that()
            .resideOutsideOfPackages("cherry.mastersmith.target..", "cherry.mastersmith.record..")
            .should()
            .dependOnClassesThat()
            .resideInAnyPackage("java.sql..", "javax.sql..", "org.springframework.jdbc..");

    @ArchTest
    static final ArchRule 対象DB_に_Spring_の_JDBC_を使わない =
            noClasses().should().dependOnClassesThat().resideInAPackage("org.springframework.jdbc..");
}
