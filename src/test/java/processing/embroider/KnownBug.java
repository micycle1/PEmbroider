package processing.embroider;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.Tag;

/**
 * Marks a test that fails because of a bug that has not been fixed yet. These are
 * left out of a normal build; run them with <code>mvn test -Pknown-bugs</code>.
 * Remove the annotation once the bug is fixed, so that the test guards the fix.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Tag("known-bug")
@interface KnownBug {
}
