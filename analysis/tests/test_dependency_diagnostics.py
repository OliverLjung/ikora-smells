# SPDX-License-Identifier: Apache-2.0
import unittest

from ikora_dependencies.environment import DatedIndex, resolution_diagnostic, stamp


class DependencyDiagnosticsTest(unittest.TestCase):
    def test_conflict_names_the_transitive_requirement_from_the_details(self):
        index = DatedIndex('http://localhost:9999/simple/', stamp('2022-01-01T00:00:00Z'))
        error = RuntimeError(
            'ERROR: Cannot install -r a.txt (line 1), -r b.txt (line 21) and parent '
            'because these package versions have conflicting dependencies.\n'
            '    parent 1.0 depends on child>=2,<4\n'
            'ERROR: ResolutionImpossible'
        )

        diagnostic = resolution_diagnostic(index, error)

        self.assertEqual('child', diagnostic['package'])
        self.assertEqual('<4,>=2', diagnostic['specifier'])
