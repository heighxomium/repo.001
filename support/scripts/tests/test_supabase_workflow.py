"""Guard the merged Supabase workflow (`supabase.yml`).

Everything that touches the hosted backend lives in one file: the Edge
Function tests (the only push/PR path), the deployed-function drift check, the live access
test, the live publisher probe, and the dataset publish (`publish-inspect` / `publish` /
`publish-rollback`).

The merge must not cost the properties the four separate files had:

* other live jobs are dispatch-only; the retention job is also reachable on schedule.
  No push or pull request may start a live mutation job;
* the push/PR job uses no secrets (a pull request from a fork runs it);
* the publish job keeps its `private-dataset-publish` environment (the approval gate lives
  in repository settings, but naming the environment is what makes it possible) and the
  epoch compare-and-swap, in that order: inspect prints the epoch, publish refuses without
  it, and nothing becomes visible before activation;
* the publish's delivery sweep stays strict (a missing test account fails the job).

Text-based, standard library only: the toolchain has no YAML parser.
"""
from __future__ import annotations

import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
WORKFLOWS = ROOT / ".github/workflows"
WORKFLOW = WORKFLOWS / "supabase.yml"

RETIRED = (
    "edge-function-tests.yml",
    "supabase-access-test.yml",
    "supabase-publisher-probe.yml",
    "publish-private-dataset.yml",
)

LIVE_JOBS = {
    "function-drift": "function-drift",
    "access-test": "access-test",
    "publisher-probe": "publisher-probe",
    "test-cleanup": "cleanup-test",
}


def workflow_text() -> str:
    return WORKFLOW.read_text(encoding="utf-8")


def job_block(name: str) -> str:
    """One job's slice of the workflow, from its key to the next job key."""
    text = workflow_text()
    start = text.index(f"\n  {name}:\n")
    following = re.search(r"\n  [a-z0-9_-]+:\n", text[start + len(name) + 5:])
    end = start + len(name) + 5 + following.start() + 1 if following else len(text)
    return text[start:end]


def job_if(name: str) -> str:
    """The job-level `if` expression with its folded newlines collapsed to spaces."""
    block = job_block(name)
    folded = re.search(r"\n    if: >-\n((?:      .*\n)+)", block)
    if folded:
        return " ".join(folded.group(1).split())
    single = re.search(r"\n    if: (.+)\n", block)
    return single.group(1).strip() if single else ""


class WorkflowMergeTests(unittest.TestCase):
    def test_the_backend_lives_in_one_workflow(self):
        present = sorted(path.name for path in WORKFLOWS.glob("*.yml"))
        self.assertEqual(present, ["release.yml", "supabase.yml"])
        for retired in RETIRED:
            with self.subTest(retired=retired):
                self.assertNotIn(retired, present)

    def test_the_task_input_names_every_job(self):
        text = workflow_text()
        for choice in ("edge-tests", "function-drift", "access-test", "publisher-probe",
                       "publish-inspect", "publish", "publish-rollback", "cleanup-test", "cleanup-retention"):
            with self.subTest(choice=choice):
                self.assertIn(f"          - {choice}\n", text)
        # The publish's CAS guard keeps its own input.
        self.assertIn("expected_epoch:", text)
        self.assertIn("github.event.inputs.expected_epoch == ''", job_block("publish"))


class DispatchOnlyTests(unittest.TestCase):
    def test_every_live_job_names_its_own_task_and_only_a_dispatch_reaches_it(self):
        for job, task in LIVE_JOBS.items():
            with self.subTest(job=job):
                condition = job_if(job)
                self.assertTrue(condition.startswith("github.event_name == 'workflow_dispatch'"), condition)
                self.assertIn(f"inputs.task == '{task}'", condition)
                self.assertNotIn("github.event_name == 'push'", job_block(job))
                self.assertNotIn("github.event_name == 'pull_request'", job_block(job))

    def test_the_publish_job_is_dispatch_only_and_covers_its_three_tasks(self):
        condition = job_if("publish")
        self.assertTrue(condition.startswith("github.event_name == 'workflow_dispatch'"), condition)
        for task in ("publish-inspect", "publish", "publish-rollback"):
            with self.subTest(task=task):
                self.assertIn(f"inputs.task == '{task}'", condition)
        for event in ("'push'", "'pull_request'"):
            with self.subTest(event=event):
                self.assertNotIn(event, condition)

    def test_only_the_edge_tests_job_runs_on_push_and_pull_request(self):
        condition = job_if("edge-tests")
        self.assertIn("github.event_name == 'push'", condition)
        self.assertIn("github.event_name == 'pull_request'", condition)
        # The path filter is what makes that trigger narrow.
        text = workflow_text()
        self.assertGreaterEqual(text.count("'support/supabase/functions/**'"), 2)
        self.assertGreaterEqual(text.count("'.github/workflows/supabase.yml'"), 2)

    def test_retention_is_only_scheduled_or_explicitly_dispatched(self):
        condition = job_if("retention")
        self.assertIn("github.event_name == 'schedule'", condition)
        self.assertIn("github.event_name == 'workflow_dispatch'", condition)
        self.assertIn("inputs.task == 'cleanup-retention'", condition)
        self.assertNotIn("github.event_name == 'push'", condition)
        self.assertNotIn("github.event_name == 'pull_request'", condition)
        self.assertIn("environment: private-dataset-publish", job_block("retention"))
        self.assertIn("group: private-dataset-mutation", job_block("retention"))

    def test_the_push_path_uses_no_secrets(self):
        """A pull request from a fork runs `edge-tests`; it must never see a secret."""
        self.assertNotIn("${{ secrets.", job_block("edge-tests"))
        self.assertNotIn("environment:", job_block("edge-tests"))


class FunctionDriftTests(unittest.TestCase):
    def test_the_drift_check_fails_on_drift_and_on_could_not_check(self):
        """Exit 0 is the only pass: 1 (drift) and 2 (could not compare) both fail the job."""
        drift = job_block("function-drift")
        self.assertIn("python3 -m support.scripts.delivery.deploy_private_dataset", drift)
        self.assertIn("SUPABASE_SECRET_KEY: ${{ secrets.SUPABASE_SECRET_KEY }}", drift)
        self.assertIn('exit "$status"', drift)
        self.assertNotIn("|| true", drift)
        self.assertIn("::error", drift)
        # The rebuild has to come from the same tool the deploy uses.
        self.assertIn("npm install -g esbuild", drift)

    def test_the_drift_check_is_not_reachable_from_a_push(self):
        self.assertNotIn("github.event_name == 'push'", job_block("function-drift"))


class PublishSafetyTests(unittest.TestCase):
    def test_the_approval_gate_and_the_epoch_cas_survive(self):
        publish = job_block("publish")
        self.assertIn("environment: private-dataset-publish", publish)
        self.assertIn("python3 -m support.scripts.delivery.private_dataset_publish", publish)
        # Order matters: inspect the epoch, refuse a publish without one, then publish.
        self.assertLess(publish.index("Read the active generation epoch"),
                        publish.index("Refuse a publish without an expected epoch"))
        self.assertLess(publish.index("Refuse a publish without an expected epoch"),
                        publish.index("Publish and activate one generation"))
        self.assertIn("PUBLISH_MODE=inspect", publish)
        self.assertIn("EXPECTED_EPOCH: ${{ inputs.expected_epoch }}", publish)
        self.assertIn("PUBLISH_MODE: rollback", publish)
        self.assertIn("if: ${{ inputs.task == 'publish-rollback' }}", publish)

    def test_the_delivery_sweep_is_still_required_and_binds_the_published_generation(self):
        publish = job_block("publish")
        self.assertIn('LIVE_SWEEP_STRICT: "1"', publish)
        self.assertIn("PROBE=live python3 -m support.scripts.probes.delivery_probes", publish)
        self.assertIn("PROBE=endpoint python3 -m support.scripts.probes.delivery_probes", publish)
        self.assertIn("DATASET_GENERATION: ${{ steps.publish.outputs.generation }}", publish)
        self.assertIn("generation=$generation", publish)

    def test_the_rollback_path_is_not_gated_on_a_failed_step(self):
        publish = job_block("publish")
        start = publish.index("- name: Roll back to the retained predecessor")
        step = publish[start:]
        following = step.find("\n      - name: ", 1)
        step = step if following == -1 else step[:following]
        self.assertIn("if: ${{ inputs.task == 'publish-rollback' }}", step)

    def test_every_job_sets_timeout_minutes(self):
        for job in ("edge-tests", "function-drift", *LIVE_JOBS.keys(), "publish", "retention"):
            with self.subTest(job=job):
                self.assertIn("timeout-minutes:", job_block(job))

    def test_setup_python_uses_one_major_version(self):
        versions = set(re.findall(r"actions/setup-python@(\S+)", workflow_text()))
        self.assertEqual(len(versions), 1)
        pinned = next(iter(versions))
        self.assertRegex(pinned, r"^[0-9a-f]{40}$")

    def test_every_external_action_is_sha_pinned(self):
        for target in re.findall(r"^\s*(?:-\s*)?uses:\s*(\S+)", workflow_text(), re.M):
            if target.startswith("./"):
                continue
            with self.subTest(target=target):
                self.assertRegex(target, r"^[^@]+@[0-9a-f]{40}$")


if __name__ == "__main__":
    unittest.main()
