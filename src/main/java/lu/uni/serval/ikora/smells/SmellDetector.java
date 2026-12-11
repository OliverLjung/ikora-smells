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

import lu.uni.serval.ikora.smells.checks.*;

import lu.uni.serval.ikora.core.model.TestCase;
import lu.uni.serval.ikora.core.model.SuiteAnalysisContext;

import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class SmellDetector {
    private static final EnumMap<SmellMetric.Type, SmellCheck> smellChecks;
    private final Set<SmellMetric.Type> smellsToDetect;

    static {
        smellChecks = new EnumMap<>(SmellMetric.Type.class);

        smellChecks.put(SmellMetric.Type.ARMY_OF_CLONES, new ArmyOfClonesCheck());
        smellChecks.put(SmellMetric.Type.COMPLICATED_SETUP_SCENARIOS, new ComplicatedSetupCheck());
        smellChecks.put(SmellMetric.Type.CONDITIONAL_ASSERTION, new ConditionalAssertionCheck());
        smellChecks.put(SmellMetric.Type.HARDCODED_ENVIRONMENT_CONFIGURATIONS, new HardCodedEnvironmentConfigurationCheck());
        smellChecks.put(SmellMetric.Type.HARD_CODED_VALUES, new HardcodedValuesCheck());
        smellChecks.put(SmellMetric.Type.HIDING_TEST_DATA, new HidingTestDataCheck());
        smellChecks.put(SmellMetric.Type.LACK_OF_ENCAPSULATION, new LackOfEncapsulationCheck());
        smellChecks.put(SmellMetric.Type.LONG_TEST_STEPS, new LongTestStepsCheck());
        smellChecks.put(SmellMetric.Type.MIDDLE_MAN, new MiddleManCheck());
        smellChecks.put(SmellMetric.Type.MISSING_ASSERTION, new MissingAssertionCheck());
        smellChecks.put(SmellMetric.Type.MISSING_DOCUMENTATION, new MissingDocumentationCheck());
        smellChecks.put(SmellMetric.Type.NARCISSISTIC, new NarcissisticCheck());
        smellChecks.put(SmellMetric.Type.NOISY_LOGGING, new NoisyLoggingCheck());
        smellChecks.put(SmellMetric.Type.ON_THE_FLY, new OnTheFlyCheck());
        smellChecks.put(SmellMetric.Type.OVER_CHECKING, new OverCheckingCheck());
        smellChecks.put(SmellMetric.Type.SAME_DOCUMENTATION, new SameDocumentationCheck());
        smellChecks.put(SmellMetric.Type.SENSITIVE_LOCATOR, new SensitiveLocatorCheck());
        smellChecks.put(SmellMetric.Type.SNEAKY_CHECKING, new SneakyCheckingCheck());
        smellChecks.put(SmellMetric.Type.STINKY_SYNCHRONIZATION_SYNDROME, new StinkySynchronizationSyndromeCheck());
    }

    public SmellDetector(Set<SmellMetric.Type> smellsToDetect){
        this.smellsToDetect = smellsToDetect;
    }

    public SmellResults computeMetrics(TestCase testCase, SmellConfiguration configuration) throws InterruptedException {
        try(MetricsSession session = openSession()) {
            return session.computeMetrics(testCase, configuration);
        }
    }

    /** Reuse workers across a batch while keeping each test's invocation state separate. */
    public MetricsSession openSession() {
        return new MetricsSession();
    }

    public final class MetricsSession implements AutoCloseable {
        private final int workers = Math.max(1, Math.min(smellsToDetect.size(), Runtime.getRuntime().availableProcessors()));
        private ExecutorService executor = Executors.newFixedThreadPool(workers);

        public SmellResults computeMetrics(TestCase testCase, SmellConfiguration configuration) throws InterruptedException {
            return computeMetrics(testCase, configuration, false);
        }

        public SmellResults computeMetricsRetainingFailures(TestCase testCase, SmellConfiguration configuration) throws InterruptedException {
            return computeMetrics(testCase, configuration, true);
        }

        private SmellResults computeMetrics(TestCase testCase, SmellConfiguration configuration,
                                            boolean retainFailures) throws InterruptedException {
            var invocation = SuiteAnalysisContext.snapshotForTest(testCase);
            List<Callable<SmellResult>> tasks = new ArrayList<>(smellsToDetect.size());
            var types = List.copyOf(smellsToDetect);
            for(SmellMetric.Type type: types) {
                tasks.add(() -> {
                    try(SuiteAnalysisContext context = SuiteAnalysisContext.restore(invocation)) {
                        return smellChecks.get(type).computeMetric(testCase, configuration);
                    }
                });
            }

            var results = new SmellResults();
            try(var progress = SuiteAnalysisContext.progress(invocation, "smells")) {
                List<Future<SmellResult>> completed = executor.invokeAll(tasks);
                for(int i = 0; i < completed.size(); i++) {
                    try {
                        results.add(completed.get(i).get());
                    } catch(ExecutionException e) {
                        if(!retainFailures) throw new IllegalStateException("Smell detection failed for " + testCase.getName()
                                + " (" + e.getCause() + ")", e.getCause());
                        results.addFailure(types.get(i), e.getCause());
                    }
                }
                progress.completed();
            } catch(InterruptedException e) {
                restartWorkers();
                throw e;
            }
            return results;
        }

        private void restartWorkers() {
            executor.shutdownNow();
            executor = Executors.newFixedThreadPool(workers);
        }

        @Override public void close() {
            executor.shutdownNow();
        }
    }

    public int getNumberMetrics(){
        return this.smellsToDetect.size();
    }

    public static SmellDetector all(){
        return new SmellDetector(smellChecks.keySet());
    }
}
