# SPDX-License-Identifier: Apache-2.0
"""Bound the lifetime of a stalled commit without discarding other results."""

from concurrent.futures import Future
from contextlib import nullcontext
import os
from pathlib import Path
import tempfile
import time
import unittest
from unittest.mock import Mock, patch

import pandas as pd
import test_smell_analysis as workflow
from ikora_dependencies.cache_lifecycle import process_token


def stalled_worker(pid_path):
    Path(pid_path).write_text(str(os.getpid()), encoding='utf-8')
    time.sleep(70)


def healthy_worker(value):
    return value


def maximum_jvm_heap():
    workflow.initialize_java()
    runtime = workflow.jpype.JClass("java.lang.Runtime").getRuntime()
    return int(runtime.maxMemory())


class CommitExecutorTimeoutTest(unittest.TestCase):
    def test_recovering_the_last_failure_replaces_the_csv_with_headers(self):
        previous = pd.DataFrame([dict(Test_Name='Example', Test_Version='001', Commit='first', Error='failure')])
        successes = previous.drop(columns='Error')
        current = workflow.update_failure_rows(previous, previous.iloc[:0], successes)

        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / 'failed_tests.csv'
            workflow.save_failure_csv(previous, path)
            self.assertEqual(path, workflow.save_failure_csv(current, path))
            stored = pd.read_csv(path, index_col=0)

        pd.testing.assert_index_equal(previous.columns, stored.columns)
        self.assertTrue(stored.empty)

    def test_worker_starts_with_a_jvm_heap_limit_below_one_gib(self):
        with patch.dict(os.environ, {'IKORA_JVM_MAX_HEAP': '512m'}), workflow.create_commit_executor() as pool:
            maximum = pool.submit(maximum_jvm_heap).result(timeout=60)
        self.assertLessEqual(maximum, 512 * 1024**2)

    def test_stalled_worker_is_stopped_and_later_tasks_can_finish(self):
        with tempfile.TemporaryDirectory() as directory:
            pid_path = Path(directory) / 'worker.pid'
            with patch.dict(os.environ, {'IKORA_COMMIT_TIMEOUT_SECONDS': '45'}), \
                 patch.object(workflow, 'ANALYSIS_WORKERS', 2), workflow.create_commit_executor() as pool:
                stalled = pool.submit(stalled_worker, pid_path)
                self.assertEqual('other commit', pool.submit(healthy_worker, 'other commit').result(timeout=60))
                with self.assertRaisesRegex(TimeoutError, 'exceeded 45 seconds'):
                    stalled.result(timeout=60)
                self.assertIsNone(process_token(int(pid_path.read_text(encoding='utf-8'))))
                self.assertEqual('next commit', pool.submit(healthy_worker, 'next commit').result(timeout=60))

    def test_timed_out_commit_stays_pending_and_next_commit_is_saved(self):
        rows = pd.DataFrame([
            dict(zip(workflow.metadata_columns, [name, '001', 'suite.robot', name, 1, 2]))
            for name in ['stalled', 'healthy']
        ])
        stalled, healthy = Future(), Future()
        stalled.set_exception(workflow.CommitWorkerTimeout('Commit worker exceeded 4 seconds'))
        healthy.set_result((rows.iloc[1:], pd.DataFrame(columns=workflow.metadata_columns + ['Error'])))
        pool = Mock()
        pool.submit.side_effect = [stalled, healthy]
        with tempfile.TemporaryDirectory() as directory, \
             patch.object(workflow.logging, 'basicConfig'), \
             patch.multiple(workflow, CWD=Path(directory), ANALYSIS_WORKERS=1,
                            maintain=Mock(), free_space_guard=Mock(), validated_jar_path=Mock(),
                            validate_tooling_python=Mock(), dependency_inventory_path=Mock(return_value=None),
                            load_pending_tests=Mock(return_value=rows), Repo=Mock(),
                            create_commit_executor=Mock(return_value=nullcontext(pool)),
                            save_csv=Mock(), save_failure_csv=Mock(), persist_commit_checkpoint=Mock()):
            workflow.main()
            workflow.persist_commit_checkpoint.assert_called_once()
            successes, failures, commit = workflow.persist_commit_checkpoint.call_args.args
        self.assertEqual('healthy', commit)
        self.assertEqual(['healthy'], successes.Commit.tolist())
        self.assertEqual(['stalled'], failures.Commit.tolist())
        self.assertIn('exceeded 4 seconds', failures.Error.iloc[0])
