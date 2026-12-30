"""Offline release-sync tests. All writes happen in throwaway Git repositories."""
from contextlib import contextmanager, ExitStack
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('household_sync', Path(__file__).with_name('sync.py'))
sync = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sync)
LOGIN = 'app/src/main/java/com/nuvio/tv/household/HouseholdSignIn.kt'
UNIT = 'app/src/test/java/com/nuvio/tv/household/HouseholdSignInTest.kt'
ROOT = Path(__file__).resolve().parents[1]
OLD = '2026-01-01T10:00:00Z'
NEW = '2026-02-01T10:00:00Z'


@contextmanager
def repo():
    previous = Path.cwd()
    with tempfile.TemporaryDirectory() as tmp:
        try:
            os.chdir(tmp)
            sync.git('init', '-q', '--initial-branch=main')
            sync.git('config', 'user.email', 'test@example.invalid')
            sync.git('config', 'user.name', 'Local test')
            sync.git('config', 'commit.gpgsign', 'false')
            yield Path.cwd().as_uri()
        finally:
            os.chdir(previous)


def revision(label, files):
    for name, value in files.items():
        p = Path(name)
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(value)
    sync.git('add', '.')
    sync.git('commit', '-qm', label)
    return sync.git('rev-parse', 'HEAD').decode().strip()


class TestSync(unittest.TestCase):
    def setUp(self):
        self.stack = ExitStack()
        self.addCleanup(self.stack.close)
        self.remote = self.stack.enter_context(repo())
        self.base = revision('base', {'player': 'old', 'home': 'original'})
        sync.git('tag', 'v1')
        self.next = revision('next', {'player': 'new', 'other': 'new',
                                      '.github/workflows/test.yml': 'ignore',
                                      'household/config': 'ignore', 'keystore/bad': 'ignore', 'libmpv-android': 'ignore', LOGIN: 'upstream replacement',
                                      UNIT: 'upstream test'})
        sync.git('tag', 'v2')
        sync.git('tag', 'wrong', self.next)
        self.stack.enter_context(repo())
        state = {'tag': 'v1', 'commit': self.base, 'published_at': OLD}
        self.start = revision('independent history', {sync.PIN: json.dumps(state),
                              'player': 'old', 'home': 'custom', 'household/config': 'local',
                              '.github/workflows/own.yml': 'local'})

    def test_merge_and_repeat(self):
        tree = sync.stage('v2', NEW, self.remote)
        self.assertEqual(tree, sync.stage('v2', NEW, self.remote))
        self.assertEqual(sync.git('status', '--porcelain'), b'')
        sync.git('read-tree', '--reset', '-u', tree)
        self.assertEqual(Path('player').read_text(), 'new')
        self.assertEqual(Path('other').read_text(), 'new')
        self.assertFalse(Path('libmpv-android').exists())
        self.assertEqual(Path('home').read_text(), 'custom')
        self.assertEqual(Path('household/config').read_text(), 'local')
        self.assertEqual(Path('.github/workflows/own.yml').read_text(), 'local')
        self.assertFalse(Path('.github/workflows/test.yml').exists())
        self.assertFalse(Path('keystore/bad').exists())
        self.assertEqual(json.loads(Path(sync.PIN).read_text())['commit'], self.next)
        sync.git('commit', '-qm', 'green candidate')
        self.assertIsNone(sync.stage('v2', NEW, self.remote))

    def test_verify_then_promote_rebuilds_identical_tree(self):
        # The staging checkout changes. The writer checkout stays pristine.
        stage = sync.stage
        out = Path('.git/output')
        with patch.object(sync, 'latest', return_value=('v2', NEW)), \
                patch.object(sync, 'stage', side_effect=lambda t, d, u: stage(t, d, self.remote)), \
                patch.dict(os.environ, GITHUB_OUTPUT=str(out), GITHUB_RUN_ID='11', GITHUB_RUN_ATTEMPT='1'):
            with patch.object(sys, 'argv', ['sync.py', 'check']):
                sync.main()
            tested = out.read_text().strip().removeprefix('tree=')
            self.assertEqual(sync.git('write-tree').decode().strip(), tested)
            sync.git('read-tree', '--reset', '-u', 'HEAD')
            with patch.dict(os.environ, TESTED_TREE=tested), patch.object(sys, 'argv', ['sync.py', 'promote']):
                sync.main()
            commit = out.read_text().splitlines()[-1].removeprefix('commit=')
            self.assertEqual(sync.git('rev-parse', commit + '^{tree}').decode().strip(), tested)
            self.assertEqual(sync.git('rev-parse', commit + '^').decode().strip(), self.start)
            self.assertEqual(Path('player').read_text(), 'old')
            self.assertEqual(sync.git('status', '--porcelain'), b'')
            repo = 'owner/downstream'
            run = {'id': 11, 'run_attempt': 1, 'head_sha': self.start, 'conclusion': 'success',
                   'head_repository': {'full_name': repo}, 'event': 'schedule', 'head_branch': 'main',
                   'path': '.github/workflows/household-sync.yml'}
            event = {'workflow_run': run, 'repository': {'default_branch': 'main'}}
            self.assertTrue(sync.release_ready(event, repo, commit))
            self.assertFalse(sync.release_ready(event, repo, self.start))
            self.assertFalse(sync.release_ready(event, 'someone/else', commit))
            for change in (dict(id=12), dict(run_attempt=2), dict(head_branch='other'),
                           dict(head_sha='b' * 40), dict(conclusion='failure'),
                           dict(event='pull_request'), dict(path='.github/workflows/other.yml')):
                with self.subTest(change=change):
                    wrong = dict(event, workflow_run=dict(run, **change))
                    self.assertFalse(sync.release_ready(wrong, repo, commit))

    def test_household_code_and_tests_survive(self):
        # The fixture uses the real sign-in implementation and a protected sample test, with a hypothetical upstream change.
        household = {LOGIN: (ROOT / LOGIN).read_text(), UNIT: 'protected test'}
        revision('household code and tests', household)
        tree = sync.stage('v2', NEW, self.remote)
        for path, contents in household.items():
            self.assertEqual(sync.git('show', tree + ':' + path).decode(), contents)
        self.assertEqual(sync.git('show', tree + ':player'), b'new')

    def test_changes_in_one_file_can_merge(self):
        rows = [f'line {n}\n' for n in range(50)]
        with repo() as upstream:
            base = revision('baseline', {'MainActivity.kt': ''.join(rows)})
            sync.git('tag', 'base')
            revision('upstream fix', {'MainActivity.kt': ''.join(rows[:-1] + ['player improvement'])})
            sync.git('tag', 'next')
            with repo():
                revision('local changes', {
                    sync.PIN: json.dumps(dict(tag='base', commit=base, published_at=OLD)),
                    'MainActivity.kt': ''.join(['household menu\n'] + rows[1:])
                })
                tree = sync.stage('next', NEW, upstream)
                merged = sync.git('show', tree + ':MainActivity.kt').decode()
                self.assertTrue(merged.startswith('household menu\n'))
                self.assertTrue(merged.endswith('player improvement'))

    def test_conflict(self):
        previous = revision('local changes', {'player': 'mine'})
        with self.assertRaises(subprocess.CalledProcessError):
            sync.stage('v2', NEW, self.remote)
        self.assertEqual(sync.git('rev-parse', 'HEAD').decode().strip(), previous)
        self.assertEqual(sync.git('status', '--porcelain'), b'')

    def test_reject_old_and_retargeted_tags(self):
        with self.assertRaises(ValueError):
            sync.stage('v2', OLD, self.remote)
        revision('incorrect pin', {sync.PIN: json.dumps(dict(tag='wrong',commit=self.base,
                                                           published_at=OLD))})
        with self.assertRaises(ValueError):
            sync.stage('v2', NEW, self.remote)

    def test_reject_wrong_tree(self):
        with patch.object(sync, 'UPSTREAM', 'fixture'), patch.object(sync, 'latest', return_value=('v2', NEW)), \
                patch.object(sync, 'stage', return_value='a' * 40), \
                patch.dict(os.environ, TESTED_TREE='b' * 40), patch.object(sys, 'argv', ['sync.py', 'promote']):
            with self.assertRaises(ValueError):
                sync.main()
        self.assertEqual(sync.git('rev-parse', 'HEAD').decode().strip(), self.start)

    def test_failed_check(self):
        tree = sync.stage('v2', NEW, self.remote)
        sync.git('read-tree', '--reset', '-u', tree)
        result = subprocess.run([sys.executable, '-c', 'raise SystemExit(1)'])
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(sync.git('rev-parse', 'HEAD').decode().strip(), self.start)
        self.assertEqual(sync.git('show', 'HEAD:player'), b'old')
        workflow = (Path(__file__).resolve().parents[1] / '.github/workflows/household-sync.yml').read_text()
        self.assertIn("needs.verify.result == 'success'", workflow)
        self.assertIn("python3 household/check.py", workflow)
        self.assertNotIn('continue-on-error', workflow)


class TestRelease(unittest.TestCase):
    def test_release_requires_matching_successful_promotion(self):
        with repo():
            previous = revision('start', {sync.PIN: json.dumps(dict(tag='v1'))})
            new = revision(f'Update Nuvio Household from {sync.UPSTREAM} v2\n\nHousehold-Sync: 97.1',
                           {sync.PIN: json.dumps(dict(tag='v2'))})
            run = dict(id=97, run_attempt=1, head_sha=previous, head_branch='main',
                       head_repository={'full_name': 'owner/app'}, event='schedule',
                       path='.github/workflows/household-sync.yml', conclusion='success')
            event = dict(workflow_run=run, repository=dict(default_branch='main'))
            self.assertTrue(sync.release_ready(event, 'owner/app', new))
            for invalid in [dict(run_attempt=2), dict(head_sha=new), dict(event='pull_request'),
                            dict(head_branch='pr'), dict(conclusion='failure'), dict(id=96),
                            dict(head_repository={'full_name':'another/app'})]:
                with self.subTest(invalid=invalid):
                    self.assertFalse(sync.release_ready(dict(event, workflow_run=dict(run, **invalid)), 'owner/app', new))

    def test_scheduled_checks_and_release_coverage(self):
        for name in ('sync', 'release'):
            yml = (ROOT / f'.github/workflows/household-{name}.yml').read_text()
            self.assertIn("--tests 'com.nuvio.tv.updater.*'", yml)
            self.assertIn("--tests 'com.nuvio.tv.household.*'", yml)
            if name == 'sync':
                self.assertIn("cron: '37 0,6,12,18 * * *'", yml)
                self.assertIn("if: steps.stage.outputs.tree != '' || github.event_name == 'workflow_dispatch'", yml)
            else:
                self.assertIn('arm64-v8a,armeabi-v7a', yml)

    def test_require_exact_manual_sha(self):
        manual = {'inputs': {'release_sha': 'f' * 40}}
        self.assertTrue(sync.release_ready(manual, 'owner/downstream', 'f' * 40))
        self.assertFalse(sync.release_ready(manual, 'owner/downstream', 'e' * 40))
        self.assertFalse(sync.release_ready({}, 'owner/downstream', 'f' * 40))

    def test_https_origin_and_monotonic_version(self):
        self.assertEqual(sync.release_settings('https://tv.example.org:443/', '3'), ('1.0.3', 1000003))
        self.assertEqual(sync.release_settings('https://tv.example.org', '4'), ('1.0.4', 1000004))
        for bad in ('http://tv.example.org', 'https://demo.invalid', 'https://tv.example.org:70000',
                    'https://user@tv.example.org', 'https://tv.example.org/path', 'https://localhost',
                    'https://tv.example.org?token', 'https://tv.example.org#user', 'https://127.0.0.1'):
            with self.subTest(server=bad), self.assertRaises(ValueError):
                sync.release_settings(bad, '3')
        for bad in (0, 2099000001):
            with self.assertRaises(ValueError):
                sync.release_settings('https://tv.example.org', bad)

    def test_downloader_alias_is_signed_before_publication(self):
        workflow = (ROOT / '.github/workflows/household-release.yml').read_text()
        steps = ['"$signer" verify --print-certs "$signed"',
                 'cp "out/NuvioOne-$VERSION-universal.apk" out/Household.apk',
                 'cmp "out/NuvioOne-$VERSION-universal.apk" out/Household.apk',
                 'gh release create "$VERSION"', 'length == 7 and any',
                 'gh release edit "$VERSION"']
        positions = [workflow.index(step) for step in steps]
        self.assertEqual(positions, sorted(positions))
        selector = (ROOT / 'app/src/full/java/com/nuvio/tv/updater/AbiSelector.kt').read_text()
        self.assertIn('if (!lower.startsWith("nuvioone-")) return false', selector)

    def test_build_and_signing_jobs_are_separate(self):
        workflow = (ROOT / '.github/workflows/household-release.yml').read_text()
        build, release = workflow.split('\n  release:\n')
        for guard in ("vars.HOUSEHOLD_RELEASE_ENABLED == 'true'",
                      'vars.HOUSEHOLD_RELEASE_REPOSITORY == github.repository',
                      'github.event.repository.private == false',
                      'household/sync.py release-ready', '-PhouseholdUnsigned=true',
                      '-PlivetvUpdateRepo=$GITHUB_REPOSITORY', ':app:assembleFullRelease'):
            self.assertIn(guard, build)
        self.assertNotIn('secrets.', build)
        self.assertNotIn('contents: write', build)
        self.assertIn('environment: household-release', release)
        self.assertIn('HOUSEHOLD_CERT_SHA256', release)
        self.assertIn('NuvioOne-$VERSION-$abi.apk', release)
        self.assertNotIn('gradlew', release)
        self.assertNotIn('continue-on-error', workflow)


if __name__ == '__main__':
    unittest.main()
