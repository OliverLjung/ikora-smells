package lu.uni.serval.ikora.smells;

/*-
 * #%L
 * Ikora Smells
 * %%
 * Copyright (C) 2020 - 2021 University of Luxembourg
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License")
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import lu.uni.serval.ikora.core.model.TestCase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SmellDetectorTest {
    private static final int NUMBER_METRICS = 19;
    @Test
    void testSizeAll(){
        assertEquals(NUMBER_METRICS, SmellDetector.all().getNumberMetrics());
    }

    @Test
    void testSizeComputeAllMetrics() throws InterruptedException {
        final String code =
                "*** Test Cases ***\n" +
                "Valid Login\n" +
                "    Open Browser To   Login Page\n" +
                "\n" +
                "*** Keywords ***\n" +
                "Open Browser To\n" +
                "    [Arguments]    ${Login Page}\n" +
                "    Open Browser    http://localhost/    chrome\n" +
                "    Set Selenium Speed    ${DELAY}\n" +
                "    Maximize Browser Window\n" +
                "    Title Should Be    ${Login Page}\n" +
                "\n" +
                "*** Variables ***\n" +
                "${DELAY}      0\n";

        final TestCase testCase = Helpers.getTestCase(code, "Valid Login");
        final SmellResults smellResults = SmellDetector.all().computeMetrics(testCase, new SmellConfiguration());

        assertEquals(NUMBER_METRICS, smellResults.getNumberMetrics());
    }
    @Test
    void propagatesFailedChecksInsteadOfReturningPartialResults() {
        TestCase test = Helpers.getTestCase("*** Test Cases ***\nExample\n    No Operation\n", "Example");
        SmellConfiguration configuration = new SmellConfiguration() {
            @Override public int getMaximumStepSize() {
                throw new IllegalArgumentException("broken configuration");
            }
        };
        SmellDetector detector = new SmellDetector(java.util.Set.of(SmellMetric.Type.LONG_TEST_STEPS));
        IllegalStateException failure = assertThrows(IllegalStateException.class,
                () -> detector.computeMetrics(test, configuration));
        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertEquals("broken configuration", failure.getCause().getMessage());
        assertTrue(failure.getMessage().contains("IllegalArgumentException: broken configuration"));
    }

    @Test
    void retainsCompletedMetricsAndTheFullCauseOfAFailedCheck() throws InterruptedException {
        var test = Helpers.getTestCase("*** Test Cases ***\nExample\n    Should Be True    ${TRUE}\n", "Example");
        var broken = new SmellConfiguration() {
            @Override public int getMaximumStepSize() {
                throw new IllegalStateException("outer", new IllegalArgumentException("inner"));
            }
        };
        try(var session = SmellDetector.all().openSession()) {
            var results = session.computeMetricsRetainingFailures(test, broken);
            assertEquals(0, results.getRawValue(SmellMetric.Type.MISSING_ASSERTION));
            assertTrue(Double.isNaN(results.getRawValue(SmellMetric.Type.LONG_TEST_STEPS)));
            assertTrue(results.getFailures().get(SmellMetric.Type.LONG_TEST_STEPS)
                    .contains("Caused by: java.lang.IllegalArgumentException: inner"));
        }
    }

    @Test
    void reusableSessionKeepsTestsIsolatedAndSurvivesFailedChecks() throws InterruptedException {
        var detector = SmellDetector.all();
        var assertion = Helpers.getTestCase("*** Test Cases ***\nExample\n    Should Be True    ${TRUE}\n", "Example");
        var noAssertion = Helpers.getTestCase("*** Test Cases ***\nExample\n    No Operation\n", "Example");
        var defaults = new SmellConfiguration();
        var broken = new SmellConfiguration() {
            @Override public int getMaximumStepSize() {
                throw new IllegalArgumentException("broken configuration");
            }
        };
        try(var session = detector.openSession()) {
            assertEquals(0, session.computeMetrics(assertion, defaults).getRawValue(SmellMetric.Type.MISSING_ASSERTION));
            assertThrows(IllegalStateException.class, () -> session.computeMetrics(assertion, broken));
            assertEquals(1, session.computeMetrics(noAssertion, defaults).getRawValue(SmellMetric.Type.MISSING_ASSERTION));
            var blocking = new SmellConfiguration() {
                @Override public int getMaximumStepSize() {
                    try {
                        new java.util.concurrent.CountDownLatch(1).await();
                    } catch(InterruptedException expected) {
                        Thread.currentThread().interrupt();
                    }
                    return super.getMaximumStepSize();
                }
            };
            try {
                Thread.currentThread().interrupt();
                assertThrows(InterruptedException.class, () -> session.computeMetrics(noAssertion, blocking));
            } finally {
                Thread.interrupted();
            }
            assertEquals(NUMBER_METRICS, session.computeMetrics(assertion, defaults).getNumberMetrics());
        }
    }

}
