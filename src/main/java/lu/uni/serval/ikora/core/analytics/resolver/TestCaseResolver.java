/*
 *
 *     Copyright © 2019 - 2022 University of Luxembourg
 *
 *     Licensed under the Apache License, Version 2.0 (the "License")
 *     you may not use this file except in compliance with the License.
 *     You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *     Unless required by applicable law or agreed to in writing, software
 *     distributed under the License is distributed on an "AS IS" BASIS,
 *     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *     See the License for the specific language governing permissions and
 *     limitations under the License.
 */
package lu.uni.serval.ikora.core.analytics.resolver;

import lu.uni.serval.ikora.core.model.Step;
import lu.uni.serval.ikora.core.model.Settings;
import lu.uni.serval.ikora.core.model.TestCase;
import lu.uni.serval.ikora.core.model.TestProcessing;
import lu.uni.serval.ikora.core.error.ErrorManager;

public class TestCaseResolver {
    private TestCaseResolver() {}

    public static void resolve(StaticScope scope, TestCase testCase, ErrorManager errors) {
        Settings settings = testCase.getSourceFile().getSettings();
        TestProcessing setup = testCase.getSetup().orElse(settings.getTestSetup());
        TestProcessing teardown = testCase.getTearDown().orElse(settings.getTestTeardown());
        TestProcessing template = testCase.getTemplate().orElse(settings.getTestTemplate());
        if(setup != null) setup.getCall().ifPresent(c -> CallResolver.resolve(scope, c, errors));

        for (Step step: testCase) {
            if(template != null) template.getCall().ifPresent(step::setTemplate);
            StepResolver.resolve(scope, step, errors);
        }

        if(teardown != null) teardown.getCall().ifPresent(c -> CallResolver.resolve(scope, c, errors));
    }
}
