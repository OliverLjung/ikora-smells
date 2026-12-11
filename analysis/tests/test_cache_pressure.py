# SPDX-License-Identifier: Apache-2.0
"""Verify cache reclamation without filling the machine's disk."""

import hashlib
import io
import os
from pathlib import Path
import tarfile
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from ikora_dependencies import archive_manifests, cache_lifecycle as life, environment
from ikora_dependencies.analysis_checkpoints import atomic_json


class CachePressureTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name).resolve()
        self.cache = self.root / 'cache'
        self.cache.mkdir()
        settings = patch.dict(os.environ, {'IKORA_DEPENDENCY_CACHE': str(self.cache),
                                          'IKORA_DEPENDENCY_CACHE_MAX_SIZE': '100B',
                                          'IKORA_MIN_FREE_GB': '1'})
        settings.start()
        self.addCleanup(settings.stop)

    def expanded(self, kind, key, age):
        entry = self.cache / kind / (key * 64)
        (entry / 'files').mkdir(parents=True)
        (entry / 'files' / 'library.resource').write_bytes(b'x' * 40)
        marker = entry / 'complete.json'
        atomic_json(marker, {'schema': 2, 'files': {'library.resource': 'digest'}})
        os.utime(marker, (age, age))
        return entry

    def test_expanded_caches_share_the_cap_and_evict_oldest_first(self):
        old = self.expanded('archive-trees', 'a', 1)
        middle = self.expanded('installer-outputs', 'b', 2)
        newest = self.expanded('library-directories', 'c', 3)
        life.maintain(self.cache)
        self.assertFalse(old.exists())
        self.assertTrue(middle.exists())
        self.assertTrue(newest.exists())

    def test_pressure_evicts_unused_expansions_and_retains_original_artifacts(self):
        active = self.expanded('library-directories', 'a', 1)
        old = self.expanded('archive-trees', 'b', 2)
        newest = self.expanded('installer-outputs', 'c', 3)
        for folder, name in [('archives', 'b' * 64 + '.tar.gz'), ('wheels', 'wheel.whl')]:
            (self.cache / folder).mkdir()
            (self.cache / folder / name).write_bytes(b'original')
        with patch.dict(os.environ, {'IKORA_DEPENDENCY_CACHE_MAX_SIZE': '8GiB'}), life.analysis_lease(self.cache):
            life.claim(self.cache, 'library-directories/' + active.name)
            with (patch.object(life, 'backing_host_path', return_value=None),
                  patch.object(life.shutil, 'disk_usage',
                               side_effect=lambda _: SimpleNamespace(free=0 if old.exists() else 2**31))):
                life.free_space_guard(self.cache)
            self.assertTrue(active.exists())
            self.assertFalse(old.exists())
            self.assertTrue(newest.exists())
        self.assertTrue((self.cache / 'archives' / ('b' * 64 + '.tar.gz')).is_file())
        self.assertTrue((self.cache / 'wheels' / 'wheel.whl').is_file())

    def test_dead_checkout_is_reclaimed_before_completed_entries(self):
        old = self.expanded('archive-trees', 'b', 2)
        checkout = self.cache / 'checkouts' / 'abandoned'
        checkout.mkdir(parents=True)
        life.mark_owned(checkout)
        with (patch.dict(os.environ, {'IKORA_DEPENDENCY_CACHE_MAX_SIZE': '8GiB'}),
              patch.object(life, 'live', return_value=False),
              patch.object(life, 'backing_host_path', return_value=None),
              patch.object(life.shutil, 'disk_usage',
                           side_effect=lambda _: SimpleNamespace(free=0 if checkout.exists() else 2**31))):
            life.free_space_guard(self.cache)
        self.assertFalse(checkout.exists())
        self.assertTrue(old.exists())

    def test_used_expansion_can_be_rebuilt_from_retained_archive_without_network(self):
        compressed = io.BytesIO()
        with tarfile.open(fileobj=compressed, mode='w:gz') as archive:
            data = b'*** Keywords ***\nExample\n    No Operation\n'
            member = tarfile.TarInfo('library.resource')
            member.size = len(data)
            archive.addfile(member, io.BytesIO(data))
        payload = compressed.getvalue()
        item = {'source': 'https://test.invalid/library.tar.gz', 'sha256': hashlib.sha256(payload).hexdigest()}
        transport = SimpleNamespace(open=lambda _: io.BytesIO(payload))
        with patch.dict(os.environ, {'IKORA_DEPENDENCY_CACHE_MAX_SIZE': '0'}):
            with life.analysis_lease(self.cache):
                tree, _, downloaded, extracted = archive_manifests.cached_tree(item, transport, self.cache, environment)
                self.assertTrue(downloaded and extracted)
                life.maintain(self.cache)
                self.assertEqual(data, (tree / member.name).read_bytes())
            self.assertFalse(tree.exists())
            with life.analysis_lease(self.cache):
                with patch.object(transport, 'open', side_effect=AssertionError('unexpected network request')):
                    tree, _, downloaded, extracted = archive_manifests.cached_tree(item, transport, self.cache, environment)
                self.assertFalse(downloaded)
                self.assertTrue(extracted)
                self.assertEqual(data, (tree / member.name).read_bytes())

    def test_other_volume_has_its_own_reserve(self):
        host = self.root / 'host'
        host.mkdir()
        original_stat = Path.stat

        def stat(path, *args, **kwargs):
            return SimpleNamespace(st_dev=-1) if path == host else original_stat(path, *args, **kwargs)

        with (patch.object(life, 'backing_host_path', return_value=host),
              patch.object(Path, 'stat', stat),
              patch.object(life.shutil, 'disk_usage',
                           side_effect=lambda path: SimpleNamespace(free=0 if path == host else 2**31)),
              patch.object(life, 'maintain') as maintain):
            with self.assertRaisesRegex(life.InsufficientDiskSpace, 'cannot reclaim space directly on this volume'):
                life.free_space_guard(self.cache)
        maintain.assert_not_called()
