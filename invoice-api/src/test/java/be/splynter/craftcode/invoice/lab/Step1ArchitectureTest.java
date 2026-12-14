package be.splynter.craftcode.invoice.lab;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;

/**
 * Step 1 · E · hidden admin endpoint -> method security on every endpoint.
 * "Every endpoint shall declare the authority it requires."
 * A new endpoint without @PreAuthorize breaks the build, also the one nobody knows about.
 */
@AnalyzeClasses(packages = "be.splynter.craftcode.invoice", importOptions = ImportOption.DoNotIncludeTests.class)
class Step1ArchitectureTest {

	@ArchTest
	static final ArchRule everyEndpointDeclaresItsAuthority = methods()
			.that().areAnnotatedWith(GetMapping.class)
			.or().areAnnotatedWith(PostMapping.class)
			.or().areAnnotatedWith(PutMapping.class)
			.or().areAnnotatedWith(PatchMapping.class)
			.or().areAnnotatedWith(DeleteMapping.class)
			.or().areAnnotatedWith(RequestMapping.class)
			.should().beAnnotatedWith(PreAuthorize.class)
			.orShould().beDeclaredInClassesThat().areAnnotatedWith(PreAuthorize.class)
			.because("every endpoint shall declare the authority it requires (step 1, E)");
}
